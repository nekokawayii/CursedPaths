package character.shinjuku;

import cn.blockforge.generated.nnnnr1201forge2.GojoEntity;
import cn.blockforge.generated.nnnnr1201forge2.GojoFx;
import cn.blockforge.generated.nnnnr1201forge2.MahoragaEntity;
import cn.blockforge.generated.nnnnr1201forge2.SkillSounds;
import cn.blockforge.generated.nnnnr1201forge2.SukunaNpcEntity;
import cn.blockforge.generated.nnnnr1201forge2.VoidContent;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Vector3f;
import org.slf4j.Logger;

/**
 * 新宿决战（宿傩 vs 五条悟，第 223–236 话）服务端 8 阶段高机动 + 全 3D 特效总控。
 * - 机动层由 ShinjukuMotionAndVfx 驱动：切向残影环绕、重击轰飞追击、挑空下劈、后跃拉开射程、升空悬浮施法。
 * - 特效层完整驱动 GojoFourSkillsClient 3D GLSL 着色器（苍/赫/绕背赫/200%茈/高空融合无限制茈）、无下限 3D 球壳、
 *   宿傩 3D 斩击（解/八方罗网/蜘蛛网/捌连斩/真实网格腰斩）与伏魔御厨子双通道（3D 神龛破土 + 炼狱穹顶）。
 * - 旁白严格与动作起始帧、弹体碰撞帧、爆炸与领域破灭帧同步触发。
 */
public final class ShinjukuBattleController {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DustParticleOptions RED_BLOOD = new DustParticleOptions(new Vector3f(0.78f, 0.04f, 0.06f), 1.1f);
    private static final DustParticleOptions FBE_AURA = new DustParticleOptions(new Vector3f(0.70f, 0.92f, 1.0f), 1.25f);
    private static final DustParticleOptions SHADOW_INK = new DustParticleOptions(new Vector3f(0.05f, 0.04f, 0.08f), 1.8f);

    private record CandidatePair(SukunaNpcEntity sukuna, GojoEntity gojo, double distSq) {}

    private ShinjukuBattleController() {}

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
        // 1. 每刻驱动所有活跃 3D GLSL 弹体（苍/赫/绕后赫/200%茈/高空融合无限制茈）
        ShinjukuMotionAndVfx.tickOrbs(level);

        ShinjukuState state = ShinjukuState.get(level);

        // 2. 每 10 刻扫描配对
        if (level.getGameTime() % 10 == 0) {
            scanAndStartBattles(level, state);
        }

        // 3. 驱动所有进行中的决战
        for (ShinjukuState.Battle b : new ArrayList<>(state.battles())) {
            if (b.finished) continue;
            tickBattle(level, state, b);
        }
        state.removeFinished();
    }

    private static void scanAndStartBattles(ServerLevel level, ShinjukuState state) {
        List<SukunaNpcEntity> sukunas = new ArrayList<>();
        List<GojoEntity> gojos = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (!entity.isAlive()) continue;
            if (entity instanceof SukunaNpcEntity s
                && !s.getPersistentData().getBoolean(ShinjukuConfig.TAG_BATTLE_ACTIVE)
                && !state.isInActiveBattle(s.getUUID())) {
                sukunas.add(s);
            } else if (entity instanceof GojoEntity g
                && !g.getPersistentData().getBoolean(ShinjukuConfig.TAG_BATTLE_ACTIVE)
                && !state.isInActiveBattle(g.getUUID())) {
                gojos.add(g);
            }
        }
        if (sukunas.isEmpty() || gojos.isEmpty()) return;

        List<CandidatePair> candidates = new ArrayList<>();
        for (SukunaNpcEntity s : sukunas) {
            for (GojoEntity g : gojos) {
                if (state.hasTriggered(s.getUUID(), g.getUUID())) continue;
                candidates.add(new CandidatePair(s, g, s.distanceToSqr(g)));
            }
        }
        candidates.sort(Comparator.comparingDouble(CandidatePair::distSq));

        Set<UUID> used = new HashSet<>();
        for (CandidatePair pair : candidates) {
            UUID sid = pair.sukuna.getUUID();
            UUID gid = pair.gojo.getUUID();
            if (used.contains(sid) || used.contains(gid)) continue;
            if (pair.distSq > 48.0 * 48.0 && (pair.sukuna.tickCount < 80 || pair.gojo.tickCount < 80)) {
                continue;
            }
            used.add(sid);
            used.add(gid);
            beginBattle(level, state, pair.sukuna, pair.gojo);
        }
    }

    private static void beginBattle(ServerLevel level, ShinjukuState state, SukunaNpcEntity sukuna, GojoEntity gojo) {
        sukuna.getPersistentData().remove("ExpeditionDespawnAt");
        gojo.getPersistentData().remove("ExpeditionDespawnAt");
        sukuna.setPersistenceRequired();
        gojo.setPersistenceRequired();

        if (sukuna.distanceToSqr(gojo) > 20.0 * 20.0) {
            ServerPlayer nearestPlayer = findNearestPlayer(level, sukuna.position(), gojo.position());
            boolean keepGojoAnchor = nearestPlayer != null
                && gojo.distanceToSqr(nearestPlayer) < sukuna.distanceToSqr(nearestPlayer);
            if (keepGojoAnchor) {
                Vec3 spot = ShinjukuMotionAndVfx.safeGroundPos(level, gojo.getX() + 10.0, gojo.getY(), gojo.getZ());
                sukuna.teleportTo(spot.x, spot.y, spot.z);
            } else {
                Vec3 spot = ShinjukuMotionAndVfx.safeGroundPos(level, sukuna.getX() + 10.0, sukuna.getY(), sukuna.getZ());
                gojo.teleportTo(spot.x, spot.y, spot.z);
            }
        }

        Vec3 center = sukuna.position().add(gojo.position()).scale(0.5);
        ShinjukuState.Battle b = state.startBattle(sukuna.getUUID(), gojo.getUUID(), center);

        sukuna.getPersistentData().putBoolean(ShinjukuConfig.TAG_BATTLE_ACTIVE, true);
        gojo.getPersistentData().putBoolean(ShinjukuConfig.TAG_BATTLE_ACTIVE, true);
        sukuna.setTarget(gojo);
        gojo.setTarget(sukuna);

        // 开启五条悟常驻 3D GLSL 无下限扭曲球壳！
        ShinjukuMotionAndVfx.setGojoInfinity(level, gojo, true);

        LOGGER.info("[ShinjukuBattle] 启动新宿决战 battleId={} sukuna={} gojo={} center={}",
            b.battleId, sukuna.getUUID(), gojo.getUUID(), center);
        enterStep(level, state, b, sukuna, gojo, 1, 0);
    }

    private static ServerPlayer findNearestPlayer(ServerLevel level, Vec3 a, Vec3 b) {
        ServerPlayer best = null;
        double bestDist = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) {
            double d = Math.min(p.position().distanceToSqr(a), p.position().distanceToSqr(b));
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
    }

    private static void tickBattle(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b) {
        Entity sEnt = level.getEntity(b.sukunaId);
        Entity gEnt = level.getEntity(b.gojoId);
        SukunaNpcEntity sukuna = sEnt instanceof SukunaNpcEntity s && s.isAlive() ? s : null;
        GojoEntity gojo = gEnt instanceof GojoEntity g && g.isAlive() ? g : null;

        if (sukuna == null || (gojo == null && !(b.phase == 8 && b.subStep >= 1))) {
            return;
        }

        b.totalTicks++;
        b.stepTicks++;

        sukuna.getNavigation().stop();
        if (gojo != null) {
            gojo.getNavigation().stop();
            sukuna.setTarget(gojo);
            gojo.setTarget(sukuna);
            faceEachOther(sukuna, gojo);
            // 动态更新中心点（平滑跟随交战核心，防止镜头脱节）
            Vec3 mid = new Vec3((sukuna.getX() + gojo.getX()) * 0.5,
                Math.min(sukuna.getY(), gojo.getY()),
                (sukuna.getZ() + gojo.getZ()) * 0.5);
            b.arenaCenter = b.arenaCenter.lerp(mid, 0.15);
        }

        if (b.totalTicks % 10 == 0) {
            syncArena(level, state, b);
            syncWheel(level, state, b, sukuna, 0);
            if (gojo != null && !(b.phase == 2 && b.subStep == 2)) {
                // 保持无下限球壳同步给新靠近的客户端（阶段 2 熔断期除外）
                ShinjukuMotionAndVfx.setGojoInfinity(level, gojo, true);
            }
        }

        switch (b.phase) {
            case 1 -> tickPhase1(level, state, b, sukuna, gojo);
            case 2 -> tickPhase2(level, state, b, sukuna, gojo);
            case 3 -> tickPhase3(level, state, b, sukuna, gojo);
            case 4 -> tickPhase4(level, state, b, sukuna, gojo);
            case 5 -> tickPhase5(level, state, b, sukuna, gojo);
            case 6 -> tickPhase6(level, state, b, sukuna, gojo);
            case 7 -> tickPhase7(level, state, b, sukuna, gojo);
            case 8 -> tickPhase8(level, state, b, sukuna, gojo);
            default -> finishBattle(level, state, b, sukuna);
        }
    }

    private static void enterStep(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b,
                                  SukunaNpcEntity sukuna, GojoEntity gojo, int phase, int subStep) {
        b.phase = phase;
        b.subStep = subStep;
        b.stepTicks = 0;
        state.setDirty();
        LOGGER.info("[ShinjukuBattle] 进入 Phase {} Step {} (wheelTurns={}, gojoSealed={}, sukunaSealed={})",
            phase, subStep, b.wheelTurns, b.gojoDomainSealed, b.sukunaDomainSealed);
        syncArena(level, state, b);
    }

    // ==================== 阶段 1：开局突袭与都市近身战（第223–224话） ====================
    private static void tickPhase1(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b,
                                   SukunaNpcEntity sukuna, GojoEntity gojo) {
        switch (b.subStep) {
            case 0 -> { // 五条悟瞬移升空拉开 14 格悬浮，完整四重法阵螺旋蓄力 200% 虚式「茈」！
                Vec3 away = ShinjukuMotionAndVfx.horizDir(gojo.position().subtract(sukuna.position()));
                Vec3 sniperAirPos = sukuna.position().add(away.scale(14.0)).add(0, 4.2, 0);
                if (b.stepTicks == 1) {
                    ShinjukuMotionAndVfx.blinkWithShockwave(level, gojo, sniperAirPos);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p1.support_buff", 95, 2, 1);
                    SkillSounds.play(gojo, "gojo_chant_1", 2.2f);
                }
                ShinjukuMotionAndVfx.hoverAt(level, gojo, sniperAirPos);
                // 每刻持续发送 PURPLE_GATHER_SPIN（seed=0..98），激活 3D 四重法阵与螺旋苍赫聚能！
                Vec3 gatherPos = gojo.getEyePosition().add(gojo.getLookAngle().scale(2.4));
                int pct = Math.min(98, b.stepTicks * 98 / 95);
                ShinjukuMotionAndVfx.sendFx(level, GojoFx.PURPLE_GATHER_SPIN, gojo.getId(), gatherPos, Vec3.ZERO, 3.2f, 100, pct);
                if (b.stepTicks >= 96) enterStep(level, state, b, sukuna, gojo, 1, 1);
            }
            case 1 -> { // 发射 200% 虚式「茈」真实飞行轰击宿傩 → 爆炸击退 → 宿傩反转术式修复双臂
                if (b.stepTicks == 1) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.gojo",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p1.purple_200", 55, 1, 0);
                    gojo.swing(InteractionHand.MAIN_HAND);
                    Vec3 gatherPos = gojo.getEyePosition().add(gojo.getLookAngle().scale(2.4));
                    ShinjukuMotionAndVfx.launchPurple200(level, b.battleId, gojo, sukuna, gatherPos);
                    ShinjukuMotionAndVfx.releaseHover(gojo);
                }
                if (b.stepTicks == 45) {
                    // 卡在 200% 茈命中宇宙大爆炸之后，宿傩爆发反转白光修复双臂！
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p1.sukuna_rct", 50, 0, 0);
                    level.sendParticles(ParticleTypes.END_ROD, sukuna.getX(), sukuna.getY() + 1.2, sukuna.getZ(), 36, 0.7, 0.9, 0.7, 0.08);
                    sukuna.heal(80f);
                }
                if (b.stepTicks >= 95) enterStep(level, state, b, sukuna, gojo, 1, 2);
            }
            case 2 -> { // 五条悟空间波纹瞬移落地至宿傩面前 4 格：「你才是挑战者」 vs 「砧板上的鱼」
                if (b.stepTicks == 1) {
                    Vec3 front = sukuna.position().add(ShinjukuMotionAndVfx.horizDir(gojo.position().subtract(sukuna.position())).scale(4.2));
                    ShinjukuMotionAndVfx.blinkWithShockwave(level, gojo, front);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.gojo",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p1.challenger", 50, 1, 0);
                }
                if (b.stepTicks == 52) {
                    sukuna.swing(InteractionHand.MAIN_HAND);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.sukuna",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p1.fish", 50, 1, 0);
                }
                if (b.stepTicks == 92) {
                    // 话音刚落，两人同时化作残影对冲开打！
                    ShinjukuMotionAndVfx.dashToward(level, gojo, sukuna.position(), 1.6, true);
                    ShinjukuMotionAndVfx.dashToward(level, sukuna, gojo.position(), 1.6, true);
                }
                if (b.stepTicks >= 105) enterStep(level, state, b, sukuna, gojo, 1, 3);
            }
            case 3 -> { // 高机动立体近身战 + 五条悟后跃施放顺转「苍」引力球牵引建筑砸击！
                ShinjukuMotionAndVfx.runDynamicBout(level, b.battleId, gojo, sukuna, b.arenaCenter, b.stepTicks, false, 15.0);
                if (b.stepTicks == 20) {
                    ShinjukuMotionAndVfx.retreatFrom(level, gojo, sukuna, 8.5);
                }
                if (b.stepTicks == 28) {
                    gojo.swing(InteractionHand.MAIN_HAND);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p1.blue_debris", 80, 0, 0);
                    ShinjukuMotionAndVfx.spawnBlueOrb(level, b.battleId, gojo, sukuna,
                        sukuna.position().add(0, 2.4, 0), 2.5f, 45, 0, 0, 0);
                }
                if (b.stepTicks == 85) {
                    ShinjukuMotionAndVfx.spawnBlueOrb(level, b.battleId, gojo, sukuna,
                        sukuna.position().add(1.5, 2.0, -1.5), 2.2f, 35, 0, 0, 0);
                }
                if (b.stepTicks >= 130) enterStep(level, state, b, sukuna, gojo, 1, 4);
            }
            case 4 -> { // 宿傩开启领域展延中和无下限 + 后跃指枪连射「解」光刃群与八方罗网斩塌大楼！
                if (b.stepTicks == 1) {
                    setAmplification(sukuna, true);
                    ShinjukuMotionAndVfx.retreatFrom(level, sukuna, gojo, 10.0);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p1.amp_dismantle", 85, 0, 0);
                }
                if (b.stepTicks == 15) {
                    Vec3 behindGojo = gojo.position().add(ShinjukuMotionAndVfx.horizDir(gojo.position().subtract(sukuna.position())).scale(5.0)).add(0, 2.8, 0);
                    ShinjukuMotionAndVfx.fireDismantleVolley(level, sukuna, behindGojo, 5, true);
                    ShinjukuCombatHooks.destroyLine(level, sukuna, sukuna.getEyePosition(), behindGojo, 2.4, 95);
                }
                if (b.stepTicks == 45) {
                    ShinjukuMotionAndVfx.fireDismantleNet(level, sukuna, gojo.getBoundingBox().getCenter());
                }
                if (b.stepTicks > 50) {
                    ShinjukuMotionAndVfx.runDynamicBout(level, b.battleId, gojo, sukuna, b.arenaCenter, b.stepTicks, true, 15.0);
                }
                if (b.stepTicks >= 110) {
                    setAmplification(sukuna, false);
                    enterStep(level, state, b, sukuna, gojo, 1, 5);
                }
            }
            case 5 -> { // 破空光轨全力对拳震碎大厦 + 冥冥全球直播 + 「现代最强对阵史上最强」
                if (b.stepTicks == 1) {
                    ShinjukuMotionAndVfx.retreatFrom(level, gojo, sukuna, 9.0);
                }
                if (b.stepTicks == 12) {
                    ShinjukuMotionAndVfx.dashToward(level, gojo, sukuna.position(), 1.8, true);
                    ShinjukuMotionAndVfx.dashToward(level, sukuna, gojo.position(), 1.8, true);
                }
                if (b.stepTicks == 20) {
                    gojo.swing(InteractionHand.MAIN_HAND);
                    sukuna.swing(InteractionHand.MAIN_HAND);
                    Vec3 mid = gojo.position().add(sukuna.position()).scale(0.5).add(0, 1.2, 0);
                    ShinjukuMotionAndVfx.sendFx(level, ShinjukuMotionAndVfx.FX_HEAVY_SHOCKWAVE, gojo.getId(), mid, new Vec3(1, 0, 0), 3.2f, 16, 0L);
                    ShinjukuMotionAndVfx.sendFx(level, GojoFx.BIG_BANG, gojo.getId(), mid, Vec3.ZERO, 5.5f, 24, 0L);
                    ShinjukuCombatHooks.destroySphere(level, sukuna, mid, 3.8, 110);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.meimei",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p1.meimei_live", 50, 2, 2);
                }
                if (b.stepTicks > 28 && b.stepTicks < 95) {
                    ShinjukuMotionAndVfx.runDynamicBout(level, b.battleId, gojo, sukuna, b.arenaCenter, b.stepTicks, true, 14.0);
                }
                if (b.stepTicks == 72) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p1.strongest_vs_strongest", 55, 1, 0);
                }
                if (b.stepTicks >= 125) enterStep(level, state, b, sukuna, gojo, 2, 0);
            }
        }
    }

    // ==================== 阶段 2：第一次领域战（第225–226话） ====================
    private static void tickPhase2(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b,
                                   SukunaNpcEntity sukuna, GojoEntity gojo) {
        switch (b.subStep) {
            case 0 -> { // 双方拉开对峙结印，3D 伏魔御厨子神龛破土升起 + 炼狱穹顶 vs 无量空处结界环！
                if (b.stepTicks == 1) {
                    ShinjukuMotionAndVfx.retreatFrom(level, gojo, sukuna, 6.5);
                }
                if (b.stepTicks == 12) {
                    b.domainActive = true;
                    b.domainVisualMode = 1;
                    b.shrineOpenTick = level.getGameTime();
                    syncArena(level, state, b);
                    ShinjukuMotionAndVfx.openMalevolentShrine(level, sukuna, b.arenaCenter, 42.0f, b.shrineOpenTick);
                    SkillSounds.play(gojo, "gojo_domain_start", 2.0f);
                    SkillSounds.play(sukuna, "shrine", 2.0f);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p2.dual_domain", 75, 1, 0);
                }
                if (b.stepTicks > 25) {
                    ShinjukuMotionAndVfx.runDynamicBout(level, b.battleId, gojo, sukuna, b.arenaCenter, b.stepTicks, true, 12.0);
                }
                if (b.stepTicks >= 95) enterStep(level, state, b, sukuna, gojo, 2, 1);
            }
            case 1 -> { // 宿傩开放领域从外部狂斩击碎无量空处 → 五条悟无下限熔断关闭！
                if (b.stepTicks == 1) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p2.open_break", 75, 0, 0);
                }
                if (b.stepTicks % 10 == 0) {
                    ShinjukuMotionAndVfx.fireDismantleNet(level, sukuna, b.arenaCenter.add(0, 6.0, 0));
                }
                ShinjukuMotionAndVfx.runDynamicBout(level, b.battleId, gojo, sukuna, b.arenaCenter, b.stepTicks, true, 12.0);
                if (b.stepTicks == 65) {
                    // 无量空处破碎，五条悟进入术式熔断（关闭 3D 无下限球壳）！
                    ShinjukuMotionAndVfx.setGojoInfinity(level, gojo, false);
                    SkillSounds.play(gojo, "domainshatter", 2.8f);
                    sendCue(level, state, b, "", "", 18, 4, 4);
                }
                if (b.stepTicks >= 90) enterStep(level, state, b, sukuna, gojo, 2, 2);
            }
            case 2 -> { // 五条悟熔断中硬吃御厨子聚焦立体乱刃（863+11），高速机动 + 全开反转 + 连续新阴流·简易领域！
                if (b.stepTicks == 1) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p2.simple_domain", 110, 0, 0);
                }
                ShinjukuMotionAndVfx.pulseShrineBarrage(level, sukuna, gojo, b.arenaCenter, 42.0f, b.shrineOpenTick, b.stepTicks);
                ShinjukuMotionAndVfx.runDynamicBout(level, b.battleId, gojo, sukuna, b.arenaCenter, b.stepTicks, true, 12.0);
                if (b.stepTicks % 6 == 0) {
                    level.sendParticles(RED_BLOOD, gojo.getX(), gojo.getY() + 1.2, gojo.getZ(), 8, 0.4, 0.6, 0.4, 0.04);
                    level.sendParticles(ParticleTypes.END_ROD, gojo.getX(), gojo.getY() + 1.1, gojo.getZ(), 6, 0.4, 0.6, 0.4, 0.04);
                    gojo.heal(12f);
                }
                if (b.stepTicks == 35 || b.stepTicks == 85) {
                    // 展开简易领域护盾冲击波
                    ShinjukuMotionAndVfx.sendFx(level, GojoFx.BLOCK, gojo.getId(), gojo.position().add(0, 1.0, 0), Vec3.ZERO, 2.8f, 14, 0L);
                    spawnRing(level, gojo.position().add(0, 0.2, 0), 3.6, ParticleTypes.END_ROD, 32);
                    level.playSound(null, gojo.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.9f, 1.45f);
                }
                if (b.stepTicks >= 125) enterStep(level, state, b, sukuna, gojo, 2, 3);
            }
            case 3 -> { // 反转治脑重开 3D 无下限 → 贴身残影突进轰出 3D「赫」将宿傩炸向神龛 → 名台词 → 神龛沉入地底！
                if (b.stepTicks == 1) {
                    b.gojoBrainDamageCount++;
                    ShinjukuMotionAndVfx.setGojoInfinity(level, gojo, true);
                    ShinjukuMotionAndVfx.blinkWithShockwave(level, gojo, sukuna.position().add(1.8, 0, 0));
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p2.brain_heal_red", 55, 0, 0);
                }
                if (b.stepTicks == 16) {
                    gojo.swing(InteractionHand.MAIN_HAND);
                    ShinjukuMotionAndVfx.launchStraightRed(level, b.battleId, gojo, sukuna, 1.5f);
                }
                if (b.stepTicks == 56) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.gojo",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p2.stronger_ct", 75, 1, 0);
                }
                if (b.stepTicks == 110) {
                    ShinjukuMotionAndVfx.closeMalevolentShrine(level, sukuna, b.arenaCenter, 42.0f);
                    b.domainActive = false;
                    b.domainVisualMode = 0;
                    syncArena(level, state, b);
                }
                if (b.stepTicks >= 138) enterStep(level, state, b, sukuna, gojo, 3, 0);
            }
        }
    }

    // ==================== 阶段 3：第二、三次领域战（第227–228话） ====================
    private static void tickPhase3(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b,
                                   SukunaNpcEntity sukuna, GojoEntity gojo) {
        switch (b.subStep) {
            case 0 -> { // 第二次领域战：外强内弱 + 宿傩再次升起神龛、紧贴五条悟高速连斩并外破结界
                if (b.stepTicks == 1) {
                    b.domainActive = true;
                    b.domainVisualMode = 2;
                    b.shrineOpenTick = level.getGameTime();
                    syncArena(level, state, b);
                    ShinjukuMotionAndVfx.openMalevolentShrine(level, sukuna, b.arenaCenter, 38.0f, b.shrineOpenTick);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p3.domain2_invert", 60, 0, 0);
                    SkillSounds.play(gojo, "gojo_domain_start", 1.8f);
                }
                ShinjukuMotionAndVfx.runDynamicBout(level, b.battleId, gojo, sukuna, b.arenaCenter, b.stepTicks, true, 10.0);
                if (b.stepTicks == 55) {
                    ShinjukuMotionAndVfx.dashToward(level, sukuna, gojo.position(), 1.6, true);
                    ShinjukuMotionAndVfx.performCleaveCombo(level, sukuna, gojo);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p3.domain2_touch_break", 60, 0, 0);
                }
                if (b.stepTicks == 102) {
                    SkillSounds.play(gojo, "domainshatter", 2.5f);
                    sendCue(level, state, b, "", "", 18, 4, 4);
                }
                if (b.stepTicks >= 118) enterStep(level, state, b, sukuna, gojo, 3, 1);
            }
            case 1 -> { // 五条悟发动「落花之情」正面迎击弹碎飞刃群！
                if (b.stepTicks == 1) {
                    ShinjukuMotionAndVfx.retreatFrom(level, gojo, sukuna, 7.5);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.gojo",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p3.falling_blossom", 70, 0, 0);
                }
                if (b.stepTicks == 15 || b.stepTicks == 40) {
                    ShinjukuMotionAndVfx.fireDismantleVolley(level, sukuna, gojo.getBoundingBox().getCenter(), 5, true);
                }
                if (b.stepTicks % 5 == 0) {
                    gojo.swing(InteractionHand.MAIN_HAND);
                    level.sendParticles(FBE_AURA, gojo.getX(), gojo.getY() + 1.1, gojo.getZ(), 12, 0.8, 0.8, 0.8, 0.06);
                    ShinjukuMotionAndVfx.sendFx(level, GojoFx.BLOCK, gojo.getId(), gojo.getBoundingBox().getCenter(), Vec3.ZERO, 2.0f, 10, 0L);
                    ShinjukuMotionAndVfx.sendFx(level, ShinjukuMotionAndVfx.FX_FIST_WAVE, gojo.getId(), gojo.getEyePosition(),
                        ShinjukuMotionAndVfx.horizDir(sukuna.position().subtract(gojo.position())), 1.2f, 8, 0L);
                }
                if (b.stepTicks >= 75) enterStep(level, state, b, sukuna, gojo, 3, 2);
            }
            case 2 -> { // 第三次领域战：先极大扩张罩住御厨子，再极限压缩至篮球大小 + 观战席惊叹
                if (b.stepTicks == 1) {
                    b.domainVisualMode = 3;
                    syncArena(level, state, b);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p3.domain3_expand_shrink", 70, 0, 0);
                }
                if (b.stepTicks == 52) {
                    b.domainVisualMode = 4;
                    b.tinyDomainTicksLeft = ShinjukuConfig.TINY_DOMAIN_PLAY_TICKS;
                    syncArena(level, state, b);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.spectators",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p3.spectators_clay", 75, 2, 3);
                }
                if (b.stepTicks >= 95) enterStep(level, state, b, sukuna, gojo, 3, 3);
            }
            case 3 -> { // 极小领域 1 分钟超高速立体激战（苍、赫、点按茈、解飞刃网、捌连斩、挑空砸地全开！）
                b.tinyDomainTicksLeft = Math.max(0, ShinjukuConfig.TINY_DOMAIN_PLAY_TICKS - b.stepTicks);
                runIntenseTinyDomainBattle(level, b, sukuna, gojo, b.stepTicks);
                if (b.stepTicks >= ShinjukuConfig.TINY_DOMAIN_PLAY_TICKS) {
                    // 五条悟重轰宿傩胸口，御厨子神龛与浓缩结界双双同步崩塌！
                    ShinjukuMotionAndVfx.closeMalevolentShrine(level, sukuna, b.arenaCenter, 38.0f);
                    b.domainActive = false;
                    b.domainVisualMode = 0;
                    b.tinyDomainTicksLeft = 0;
                    ShinjukuMotionAndVfx.sendFx(level, ShinjukuMotionAndVfx.FX_HEAVY_SHOCKWAVE, gojo.getId(),
                        sukuna.getBoundingBox().getCenter(), new Vec3(1, 0, 0), 3.0f, 16, 0L);
                    ShinjukuMotionAndVfx.hurtVisual(level, sukuna, 48f);
                    SkillSounds.play(gojo, "domainshatter", 2.8f);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p3.both_collapse", 65, 0, 0);
                    enterStep(level, state, b, sukuna, gojo, 3, 4);
                }
            }
            case 4 -> { // 228话末尾：阴影中魔虚罗法轮转动特写
                if (b.stepTicks == 1) {
                    b.wheelVisible = true;
                    b.wheelTurns = 1;
                    syncWheel(level, state, b, sukuna, 24);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p3.wheel_shadow", 80, 2, 4);
                    level.playSound(null, sukuna.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 2.2f, 0.7f);
                }
                if (b.stepTicks == 75) {
                    b.wheelVisible = false;
                    syncWheel(level, state, b, sukuna, 0);
                }
                if (b.stepTicks >= 85) enterStep(level, state, b, sukuna, gojo, 4, 0);
            }
        }
    }

    // ==================== 阶段 4：第四、五次领域战（第229–230话） ====================
    private static void tickPhase4(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b,
                                   SukunaNpcEntity sukuna, GojoEntity gojo) {
        switch (b.subStep) {
            case 0 -> { // 第四次极小结界 1 分钟超高速立体激战
                if (b.stepTicks == 1) {
                    b.domainActive = true;
                    b.domainVisualMode = 4;
                    b.shrineOpenTick = level.getGameTime();
                    b.tinyDomainTicksLeft = ShinjukuConfig.TINY_DOMAIN_PLAY_TICKS;
                    ShinjukuMotionAndVfx.openMalevolentShrine(level, sukuna, b.arenaCenter, 36.0f, b.shrineOpenTick);
                    syncArena(level, state, b);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p4.domain4_start", 70, 0, 0);
                }
                b.tinyDomainTicksLeft = Math.max(0, ShinjukuConfig.TINY_DOMAIN_PLAY_TICKS - b.stepTicks);
                runIntenseTinyDomainBattle(level, b, sukuna, gojo, b.stepTicks);
                if (b.stepTicks >= ShinjukuConfig.TINY_DOMAIN_PLAY_TICKS) {
                    ShinjukuMotionAndVfx.closeMalevolentShrine(level, sukuna, b.arenaCenter, 36.0f);
                    b.domainActive = false;
                    b.domainVisualMode = 0;
                    b.tinyDomainTicksLeft = 0;
                    SkillSounds.play(gojo, "domainshatter", 2.6f);
                    enterStep(level, state, b, sukuna, gojo, 4, 1);
                }
            }
            case 1 -> { // 第五次展开：0.01 秒之差！宿傩吃下无量空处定身，五条悟残影突进轰穿胸口！
                if (b.stepTicks == 1) {
                    b.domainActive = true;
                    b.domainVisualMode = 1;
                    b.sukunaBrainDamaged = true;
                    syncArena(level, state, b);
                    SkillSounds.play(gojo, "gojo_domain_start", 2.2f);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p4.delay_001", 75, 1, 0);
                }
                ShinjukuMotionAndVfx.applyVelocity(level, sukuna, Vec3.ZERO);
                if (b.stepTicks == 42) {
                    ShinjukuMotionAndVfx.dashToward(level, gojo, sukuna.position(), 1.8, true);
                }
                if (b.stepTicks == 50) {
                    gojo.swing(InteractionHand.MAIN_HAND);
                    Vec3 dir = ShinjukuMotionAndVfx.horizDir(sukuna.position().subtract(gojo.position()));
                    ShinjukuMotionAndVfx.sendFx(level, ShinjukuMotionAndVfx.FX_HEAVY_SHOCKWAVE, gojo.getId(),
                        sukuna.getBoundingBox().getCenter(), dir, 2.8f, 16, 0L);
                    ShinjukuMotionAndVfx.sendFx(level, 261, sukuna.getId(), sukuna.position(), dir, 0.0f, 14, gojo.getId());
                    ShinjukuMotionAndVfx.hurtVisual(level, sukuna, 55f);
                }
                if (b.stepTicks >= 95) enterStep(level, state, b, sukuna, gojo, 4, 2);
            }
            case 2 -> { // 魔虚罗破影降临，挥退魔之剑一刀劈出巨型红黑刃光斩碎无量空处！
                if (b.stepTicks == 1) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p4.mahoraga_emerge", 85, 1, 0);
                    Vec3 spot = ShinjukuMotionAndVfx.safeGroundPos(level, sukuna.getX() + 2.2, sukuna.getY(), sukuna.getZ());
                    MahoragaEntity maho = spawnMahoraga(level, b, spot, gojo);
                    if (maho != null) {
                        level.sendParticles(SHADOW_INK, maho.getX(), maho.getY() + 1.5, maho.getZ(), 40, 1.1, 1.5, 1.1, 0.05);
                    }
                }
                if (b.stepTicks == 42) {
                    Entity m = b.mahoragaId == null ? null : level.getEntity(b.mahoragaId);
                    if (m instanceof LivingEntity ml) {
                        ml.swing(InteractionHand.MAIN_HAND);
                        ShinjukuMotionAndVfx.sendFx(level, 72, ml.getId(), b.arenaCenter.add(0, 3.0, 0),
                            new Vec3(0, 1, 0.4).normalize(), 22.0f, 14, 720L + 45L);
                    }
                    b.domainActive = false;
                    b.domainVisualMode = 0;
                    syncArena(level, state, b);
                    SkillSounds.play(gojo, "domainshatter", 3.0f);
                    sendCue(level, state, b, "", "", 18, 4, 4);
                }
                if (b.stepTicks == 92) {
                    Entity m = b.mahoragaId == null ? null : level.getEntity(b.mahoragaId);
                    if (m != null) {
                        level.sendParticles(SHADOW_INK, m.getX(), m.getY() + 1.2, m.getZ(), 28, 0.8, 1.0, 0.8, 0.05);
                        m.discard();
                    }
                    b.mahoragaId = null;
                    enterStep(level, state, b, sukuna, gojo, 4, 3);
                }
            }
            case 3 -> { // 双双封域：「生在没有我的时代的凡夫」→ 宿傩同样口鼻飙血无法开领域！
                if (b.stepTicks == 1) {
                    b.gojoBrainDamageCount++;
                    b.gojoDomainSealed = true;
                    gojo.getPersistentData().putBoolean(ShinjukuConfig.TAG_DOMAIN_SEALED, true);
                    ShinjukuMotionAndVfx.retreatFrom(level, gojo, sukuna, 7.0);
                    level.sendParticles(RED_BLOOD, gojo.getX(), gojo.getEyeY() - 0.1, gojo.getZ(), 16, 0.2, 0.2, 0.2, 0.02);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.sukuna",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p4.ordinary", 78, 1, 0);
                }
                if (b.stepTicks == 82) {
                    b.sukunaDomainSealed = true;
                    sukuna.getPersistentData().putBoolean(ShinjukuConfig.TAG_DOMAIN_SEALED, true);
                    ShinjukuMotionAndVfx.sendFx(level, 261, sukuna.getId(), sukuna.getEyePosition(), new Vec3(0, 1, 0), 0.0f, 10, sukuna.getId());
                    level.sendParticles(RED_BLOOD, sukuna.getX(), sukuna.getEyeY() - 0.1, sukuna.getZ(), 20, 0.25, 0.25, 0.25, 0.03);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p4.both_sealed", 78, 0, 0);
                }
                if (b.stepTicks >= 162) enterStep(level, state, b, sukuna, gojo, 5, 0);
            }
        }
    }

    // ==================== 阶段 5：四转倒计时与绕后「赫」接黑闪（第231–232话） ====================
    private static void tickPhase5(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b,
                                   SukunaNpcEntity sukuna, GojoEntity gojo) {
        switch (b.subStep) {
            case 0 -> { // 231话：两人后跃拉开 14 格对峙，红绿灯跳绿瞬间双双拉出破空光轨暴起相撞！
                if (b.stepTicks == 1) {
                    b.wheelVisible = true;
                    b.wheelTurns = 1;
                    b.wheelBlack = false;
                    syncWheel(level, state, b, sukuna, 20);
                    ShinjukuMotionAndVfx.retreatFrom(level, gojo, sukuna, 12.0);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p5.traffic_light", 70, 2, 5);
                }
                if (b.stepTicks == 50) {
                    // 跳绿灯瞬间双双残影光轨暴起对撞！
                    ShinjukuMotionAndVfx.dashToward(level, gojo, sukuna.position(), 1.9, true);
                    ShinjukuMotionAndVfx.dashToward(level, sukuna, gojo.position(), 1.9, true);
                }
                if (b.stepTicks == 58) {
                    Vec3 mid = gojo.position().add(sukuna.position()).scale(0.5).add(0, 1.2, 0);
                    ShinjukuMotionAndVfx.sendFx(level, ShinjukuMotionAndVfx.FX_HEAVY_SHOCKWAVE, gojo.getId(), mid, new Vec3(1, 0, 0), 2.8f, 14, 0L);
                    level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 1.6f, 1.35f);
                }
                if (b.stepTicks >= 75) enterStep(level, state, b, sukuna, gojo, 5, 1);
            }
            case 1 -> { // 四转倒计时高机动博弈：纯「苍」引力球推进适应 + 宿傩开启展延法轮变黑暂停适应！
                if (b.stepTicks == 1) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p5.wheel_countdown", 85, 0, 0);
                }
                ShinjukuMotionAndVfx.runDynamicBout(level, b.battleId, gojo, sukuna, b.arenaCenter, b.stepTicks, b.wheelBlack, 15.0);

                if (b.stepTicks == 45) {
                    setAmplification(sukuna, true);
                    b.wheelBlack = true;
                    syncWheel(level, state, b, sukuna, 0);
                    ShinjukuMotionAndVfx.castSpiderweb(level, sukuna, gojo.position(), 5.0);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p5.wheel_black_pause", 50, 0, 0);
                }
                if (b.stepTicks == 98) {
                    setAmplification(sukuna, false);
                    b.wheelBlack = false;
                    syncWheel(level, state, b, sukuna, 0);
                }

                if (b.stepTicks == 24 || b.stepTicks == 68 || b.stepTicks == 120 || b.stepTicks == 162) {
                    ShinjukuMotionAndVfx.spawnBlueOrb(level, b.battleId, gojo, sukuna,
                        sukuna.position().add(0, 1.8, 0), 1.8f, 22, 0, 0, 0);
                    if (!b.wheelBlack && b.wheelTurns < ShinjukuConfig.WHEEL_TOTAL_TURNS - 1) {
                        b.wheelAdaptProgress++;
                        b.wheelTurns++;
                        syncWheel(level, state, b, sukuna, 24);
                        level.playSound(null, sukuna.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 2.2f, 1.0f + b.wheelTurns * 0.1f);
                        LOGGER.info("[ShinjukuBattle] 法轮推进至 {}/{} 转", b.wheelTurns, ShinjukuConfig.WHEEL_TOTAL_TURNS);
                    }
                }
                if (b.stepTicks >= 188) enterStep(level, state, b, sukuna, gojo, 5, 2);
            }
            case 2 -> { // 232话：五条悟升空释放「八颗苍」3D 旋转封锁阵！
                if (b.stepTicks == 1) {
                    Vec3 air = b.arenaCenter.add(-6.0, 3.5, 0);
                    ShinjukuMotionAndVfx.hoverAt(level, gojo, air);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p5.eight_blues", 70, 0, 0);
                    for (int i = 0; i < ShinjukuConfig.BLUE_ORB_COUNT; i++) {
                        double initAngle = i * Math.PI * 2.0 / ShinjukuConfig.BLUE_ORB_COUNT;
                        ShinjukuMotionAndVfx.spawnBlueOrb(level, b.battleId, gojo, sukuna,
                            sukuna.position().add(0, 1.8, 0), 1.35f, 68, 4.8, initAngle, 0.14);
                    }
                }
                if (b.stepTicks < 55) {
                    ShinjukuMotionAndVfx.hoverAt(level, gojo, gojo.position());
                } else if (b.stepTicks == 55) {
                    ShinjukuMotionAndVfx.releaseHover(gojo);
                }
                if (b.stepTicks >= 68) enterStep(level, state, b, sukuna, gojo, 5, 3);
            }
            case 3 -> { // 「赫还没炸」真实 3D 弧线绕背引爆 → 把宿傩炸向五条悟 → 五条悟正面黑闪雷暴一拳休克！
                if (b.stepTicks == 1) {
                    setAmplification(sukuna, true);
                    b.wheelBlack = true;
                    syncWheel(level, state, b, sukuna, 0);
                    gojo.swing(InteractionHand.MAIN_HAND);
                    ShinjukuMotionAndVfx.launchLoopingRed(level, b.battleId, gojo, sukuna, null);
                }
                if (b.stepTicks == 16) {
                    // 红球刚擦过宿傩飞向后方大回旋，卡点揭晓「赫还没炸」！
                    setAmplification(sukuna, false);
                    b.wheelBlack = false;
                    syncWheel(level, state, b, sukuna, 0);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.gojo",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p5.red_behind_bf", 78, 1, 0);
                }
                if (b.stepTicks == 50) {
                    // 赫刚好从背后炸中宿傩把宿傩推向前方，五条悟残影迎面冲刺轰出黑闪一拳！
                    ShinjukuMotionAndVfx.dashToward(level, gojo, sukuna.position(), 1.85, true);
                }
                if (b.stepTicks == 56) {
                    ShinjukuMotionAndVfx.triggerBlackFlashImpact(level, gojo, sukuna, 1.45);
                }
                if (b.stepTicks >= 105) enterStep(level, state, b, sukuna, gojo, 5, 4);
            }
            case 4 -> { // 法轮坠地完成第 4 转，魔虚罗正式现身突袭挥退魔之剑斩伤五条悟肩部！
                if (b.stepTicks == 1) {
                    b.wheelTurns = ShinjukuConfig.WHEEL_TOTAL_TURNS;
                    b.wheelDropped = true;
                    b.wheelBlack = false;
                    syncWheel(level, state, b, sukuna, 35);
                    level.playSound(null, sukuna.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 2.8f, 0.65f);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p5.wheel_turn4_maho", 85, 1, 0);
                }
                if (b.stepTicks == 35) {
                    Vec3 spot = ShinjukuMotionAndVfx.safeGroundPos(level, gojo.getX() + 2.4, gojo.getY(), gojo.getZ());
                    MahoragaEntity maho = spawnMahoraga(level, b, spot, gojo);
                    if (maho != null) {
                        level.sendParticles(SHADOW_INK, spot.x, spot.y + 1.2, spot.z, 38, 0.9, 1.2, 0.9, 0.05);
                        maho.swing(InteractionHand.MAIN_HAND);
                        ShinjukuMotionAndVfx.sendFx(level, 72, maho.getId(), gojo.getBoundingBox().getCenter(),
                            ShinjukuMotionAndVfx.horizDir(gojo.position().subtract(spot)), 10.0f, 12, 720L + 30L);
                    }
                    ShinjukuMotionAndVfx.sendFx(level, 261, gojo.getId(), gojo.position(), new Vec3(0.5, 0.8, 0.2), 0.0f, 12, sukuna.getId());
                    ShinjukuMotionAndVfx.retreatFrom(level, gojo, sukuna, 7.5);
                    ShinjukuMotionAndVfx.hurtVisual(level, gojo, 30f);
                    b.wheelVisible = false;
                    syncWheel(level, state, b, sukuna, 0);
                }
                if (b.stepTicks >= 95) enterStep(level, state, b, sukuna, gojo, 6, 0);
            }
        }
    }

    // ==================== 阶段 6：3v1 混战：颚吐与「世界斩」雏形（第233–234话） ====================
    private static void tickPhase6(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b,
                                   SukunaNpcEntity sukuna, GojoEntity gojo) {
        Entity mahoEnt = b.mahoragaId == null ? null : level.getEntity(b.mahoragaId);
        LivingEntity maho = mahoEnt instanceof LivingEntity ml && ml.isAlive() ? ml : null;
        Entity agitoEnt = b.agitoId == null ? null : level.getEntity(b.agitoId);
        AgitoEntity agito = agitoEnt instanceof AgitoEntity al && al.isAlive() ? al : null;

        switch (b.subStep) {
            case 0 -> { // 宿傩召唤嵌合兽·颚吐，3v1 高速围攻拆招！
                if (b.stepTicks == 1) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p6.summon_agito", 80, 1, 0);
                    AgitoEntity created = ShinjukuEntities.AGITO.get().create(level);
                    if (created != null) {
                        Vec3 pos = ShinjukuMotionAndVfx.safeGroundPos(level, sukuna.getX() - 3.0, sukuna.getY(), sukuna.getZ() + 2.5);
                        created.moveTo(pos.x, pos.y, pos.z, sukuna.getYRot(), 0);
                        created.setTarget(gojo);
                        level.addFreshEntity(created);
                        b.agitoId = created.getUUID();
                        level.sendParticles(SHADOW_INK, pos.x, pos.y + 1.2, pos.z, 40, 1.1, 1.3, 1.1, 0.05);
                        level.playSound(null, created.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 2.0f, 1.1f);
                    }
                }
                ShinjukuMotionAndVfx.runDynamicBout(level, b.battleId, gojo, sukuna, b.arenaCenter, b.stepTicks, false, 15.0);
                if (maho != null && b.stepTicks % 18 == 0) {
                    ShinjukuMotionAndVfx.dashToward(level, maho, gojo.position(), 1.4, true);
                    maho.swing(InteractionHand.MAIN_HAND);
                }
                if (b.stepTicks >= 90) enterStep(level, state, b, sukuna, gojo, 6, 1);
            }
            case 1 -> { // 宿傩瞬移潜影拉开距离，连续发射满象「穿血」高速光束狙击高速闪避的五条悟！
                if (b.stepTicks == 1) {
                    ShinjukuMotionAndVfx.retreatFrom(level, sukuna, gojo, 12.0);
                    level.sendParticles(SHADOW_INK, sukuna.getX(), sukuna.getY() + 1.0, sukuna.getZ(), 32, 0.8, 0.9, 0.8, 0.04);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p6.shadow_piercing", 85, 0, 0);
                }
                if (agito != null) {
                    ShinjukuMotionAndVfx.runDynamicBout(level, b.battleId, gojo, agito, b.arenaCenter, b.stepTicks, false, 15.0);
                }
                if (b.stepTicks == 30 || b.stepTicks == 65) {
                    ShinjukuMotionAndVfx.firePiercingWaterBeam(level, sukuna, sukuna.getEyePosition(), gojo.getBoundingBox().getCenter());
                }
                if (b.stepTicks >= 95) enterStep(level, state, b, sukuna, gojo, 6, 2);
            }
            case 2 -> { // 234话：五条悟残影突进对颚吐轰出黑闪雷暴并扯断大蛇尾！
                if (b.stepTicks == 1) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p6.agito_bf_tail", 80, 0, 0);
                }
                if (b.stepTicks == 20 && agito != null) {
                    ShinjukuMotionAndVfx.blinkWithShockwave(level, gojo, agito.position().add(1.8, 0, 0));
                }
                if (b.stepTicks == 28 && agito != null) {
                    ShinjukuMotionAndVfx.triggerBlackFlashImpact(level, gojo, agito, 1.7);
                    agito.setTailSevered(true);
                }
                if (b.stepTicks > 40) {
                    ShinjukuMotionAndVfx.runDynamicBout(level, b.battleId, gojo, sukuna, b.arenaCenter, b.stepTicks, false, 15.0);
                }
                if (b.stepTicks >= 90) enterStep(level, state, b, sukuna, gojo, 6, 3);
            }
            case 3 -> { // 魔虚罗第二次适应无下限，挥出 16 格巨型红黑远程飞翔斩击斩断五条悟右臂！
                if (b.stepTicks == 1) {
                    b.mahoragaSecondAdapt = true;
                    if (maho != null) ShinjukuMotionAndVfx.retreatFrom(level, maho, gojo, 11.0);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.sukuna",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p6.maho_second_adapt", 55, 0, 0);
                    level.playSound(null, b.arenaCenter.x, b.arenaCenter.y, b.arenaCenter.z, SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 2.5f, 0.55f);
                }
                if (b.stepTicks == 38) {
                    LivingEntity slasher = maho != null ? maho : sukuna;
                    ShinjukuMotionAndVfx.fireMahoragaWorldPrototypeSlash(level, slasher, gojo);
                    b.gojoRightArmLost = true;
                    syncArena(level, state, b);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.spectators",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p6.flying_slash_shock", 80, 2, 3);
                }
                if (b.stepTicks >= 120) enterStep(level, state, b, sukuna, gojo, 6, 4);
            }
            case 4 -> { // 五条悟升空独臂宣告「你跟不上这场战斗」，最大输出 3D「苍」将颚吐彻底坍缩碾碎！
                if (b.stepTicks == 1) {
                    ShinjukuMotionAndVfx.retreatFrom(level, gojo, sukuna, 8.0);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.gojo",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p6.cant_keep_up", 65, 1, 0);
                }
                if (b.stepTicks == 32) {
                    Vec3 crushPos = agito != null ? agito.position().add(0, 2.2, 0) : b.arenaCenter.add(3, 2.2, 0);
                    gojo.swing(InteractionHand.MAIN_HAND);
                    ShinjukuMotionAndVfx.spawnBlueOrb(level, b.battleId, gojo, agito, crushPos, 4.2f, 42, 0, 0, 0);
                }
                if (b.stepTicks == 74) {
                    if (agito != null) {
                        Vec3 ap = agito.getBoundingBox().getCenter();
                        ShinjukuMotionAndVfx.sendFx(level, ShinjukuMotionAndVfx.FX_HEAVY_SHOCKWAVE, gojo.getId(), ap, new Vec3(0, 1, 0), 3.0f, 16, 0L);
                        ShinjukuMotionAndVfx.sendFx(level, 261, agito.getId(), agito.position(), new Vec3(0, 1, 0), 0.0f, 16, gojo.getId());
                        agito.discard();
                    }
                    b.agitoId = null;
                }
                if (b.stepTicks >= 105) enterStep(level, state, b, sukuna, gojo, 7, 0);
            }
        }
    }

    // ==================== 阶段 7：黑闪连发与无限制虚式「茈」（第235话） ====================
    private static void tickPhase7(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b,
                                   SukunaNpcEntity sukuna, GojoEntity gojo) {
        Entity mahoEnt = b.mahoragaId == null ? null : level.getEntity(b.mahoragaId);
        LivingEntity maho = mahoEnt instanceof LivingEntity ml && ml.isAlive() ? ml : null;
        Vec3 skyFusionCenter = b.arenaCenter.add(0, 13.5, 0);

        switch (b.subStep) {
            case 0 -> { // 五条悟残影瞬移接连对魔虚罗与宿傩轰出黑闪雷暴，反转白光瞬间再生右臂！
                if (b.stepTicks == 1) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p7.bf_chain_regen", 85, 0, 0);
                }
                if (b.stepTicks == 18 && maho != null) {
                    ShinjukuMotionAndVfx.blinkWithShockwave(level, gojo, maho.position().add(1.8, 0, 0));
                    ShinjukuMotionAndVfx.triggerBlackFlashImpact(level, gojo, maho, 1.8);
                }
                if (b.stepTicks == 48) {
                    ShinjukuMotionAndVfx.blinkWithShockwave(level, gojo, sukuna.position().add(1.8, 0, 0));
                    ShinjukuMotionAndVfx.triggerBlackFlashImpact(level, gojo, sukuna, 1.8);
                    b.gojoRightArmLost = false;
                    syncArena(level, state, b);
                    level.sendParticles(ParticleTypes.END_ROD, gojo.getX(), gojo.getY() + 1.3, gojo.getZ(), 36, 0.6, 0.7, 0.6, 0.06);
                }
                if (b.stepTicks >= 92) enterStep(level, state, b, sukuna, gojo, 7, 1);
            }
            case 1 -> { // 五条悟在高空 +13.5 格留下巨型 3D「苍」球悬停，随后跃升至 +5 格空中准备射「赫」！
                if (b.stepTicks == 1) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p7.sky_blue_red", 80, 0, 0);
                    b.skyBlueOrbId = ShinjukuMotionAndVfx.spawnBlueOrb(level, b.battleId, gojo, null,
                        skyFusionCenter, 3.8f, 220, 0, 0, 0);
                    b.fusionTriggered = false;
                }
                Vec3 gojoAirSpot = b.arenaCenter.add(-5.0, 5.2, 0);
                if (b.stepTicks >= 25) {
                    ShinjukuMotionAndVfx.hoverAt(level, gojo, gojoAirSpot);
                    // 手心蓄力赫（CHARGE = 189）
                    if (b.stepTicks % 2 == 0) {
                        ShinjukuMotionAndVfx.sendFx(level, GojoFx.CHARGE, gojo.getId(),
                            gojo.getEyePosition().add(0, 0.4, 0), Vec3.ZERO, 0.6f, 30, 0L);
                    }
                }
                if (b.stepTicks >= 75) enterStep(level, state, b, sukuna, gojo, 7, 2);
            }
            case 2 -> { // 宿傩射出满象「穿血」企图拦截 → 五条悟高速咏唱强化苍吸偏水束、发射 3D「赫」直奔高空苍球！
                Vec3 gojoAirSpot = b.arenaCenter.add(-5.0, 5.2, 0);
                ShinjukuMotionAndVfx.hoverAt(level, gojo, gojoAirSpot);
                if (b.stepTicks == 1) {
                    ShinjukuMotionAndVfx.firePiercingWaterBeam(level, sukuna, sukuna.getEyePosition(), skyFusionCenter);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.gojo",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p7.fast_chant", 60, 1, 0);
                    SkillSounds.play(gojo, "gojo_chant_1", 2.2f);
                }
                if (b.stepTicks == 35) {
                    // 发射真实飞向高空苍球的 3D 赫球！
                    gojo.swing(InteractionHand.MAIN_HAND);
                    ShinjukuMotionAndVfx.launchSkyFusionRed(level, b.battleId, gojo, skyFusionCenter, b.skyBlueOrbId,
                        () -> b.fusionTriggered = true);
                }
                if (b.stepTicks == 52) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p7.sukuna_nervous", 45, 2, 6);
                }
                if (b.fusionTriggered || b.stepTicks >= 95) {
                    ShinjukuMotionAndVfx.releaseHover(gojo);
                    enterStep(level, state, b, sukuna, gojo, 7, 3);
                }
            }
            case 3 -> { // 苍与赫在高空相撞引爆 30 格全域无限制虚式「茈」：巨型紫白闪光、地形轰塌、魔虚罗化灰、宿傩断臂失反转 → 「五条胜」
                if (b.stepTicks == 1) {
                    if (!b.fusionTriggered) {
                        ShinjukuMotionAndVfx.sendFx(level, GojoFx.UNLIMITED, gojo.getId(), skyFusionCenter, Vec3.ZERO, 30.0f, 70, 0L);
                        ShinjukuMotionAndVfx.sendFx(level, GojoFx.BIG_BANG, gojo.getId(), skyFusionCenter, Vec3.ZERO, 13.0f, 50, 0L);
                    }
                    sendCue(level, state, b, "", "", 22, 4, 2);
                    ShinjukuCombatHooks.destroySphere(level, gojo, b.arenaCenter.add(0, 2.5, 0), 8.5, 480);
                    level.playSound(null, b.arenaCenter.x, b.arenaCenter.y, b.arenaCenter.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 4.0f, 0.5f);

                    if (maho != null) {
                        level.sendParticles(ParticleTypes.LARGE_SMOKE, maho.getX(), maho.getY() + 1.5, maho.getZ(), 55, 1.2, 1.6, 1.2, 0.06);
                        maho.discard();
                    }
                    b.mahoragaId = null;

                    b.sukunaArmLost = true;
                    b.sukunaRctLost = true;
                    b.sukunaDomainSealed = true;
                    ShinjukuMotionAndVfx.applyVelocity(level, sukuna,
                        ShinjukuMotionAndVfx.horizDir(sukuna.position().subtract(b.arenaCenter)).scale(1.6).add(0, 0.4, 0));
                    ShinjukuMotionAndVfx.hurtVisual(level, sukuna, 85f);
                    syncArena(level, state, b);
                }
                if (b.stepTicks == 68) {
                    // 待全域核爆紫光渐散、两人落地对视时，醒目弹出「五条胜」！
                    Vec3 stand = ShinjukuMotionAndVfx.safeGroundPos(level, sukuna.getX() + 5.5, sukuna.getY(), sukuna.getZ());
                    ShinjukuMotionAndVfx.blinkWithShockwave(level, gojo, stand);
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.narrator",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p7.gojo_wins", 75, 1, 0);
                }
                if (b.stepTicks >= 145) enterStep(level, state, b, sukuna, gojo, 8, 0);
            }
        }
    }

    // ==================== 阶段 8：机场走马灯与「斩断世界的斩击」（第236话） ====================
    private static void tickPhase8(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b,
                                   SukunaNpcEntity sukuna, GojoEntity gojo) {
        switch (b.subStep) {
            case 0 -> { // 无过渡冷切入晴空全屏机场走马灯字幕
                if (gojo != null) ShinjukuMotionAndVfx.applyVelocity(level, gojo, Vec3.ZERO);
                ShinjukuMotionAndVfx.applyVelocity(level, sukuna, Vec3.ZERO);
                if (b.stepTicks == 1) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.gojo",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p8.south_or_north", 65, 3, 1);
                }
                if (b.stepTicks == 68) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.geto",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p8.airport_geto", 70, 3, 2);
                }
                if (b.stepTicks == 140) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.gojo",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p8.airport_gojo_ack", 75, 3, 3);
                }
                if (b.stepTicks == 218) {
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.nanami_haibara",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p8.airport_nanami_haibara", 65, 3, 4);
                }
                if (b.stepTicks >= 285) enterStep(level, state, b, sukuna, gojo, 8, 1);
            }
            case 1 -> { // 冷切回现实：真实模型网格水平腰斩 + 永久留存五条悟分离倒地遗体 + 「我这辈子都不会忘记你」
                if (b.stepTicks == 1) {
                    sendCue(level, state, b, "", "", 12, 4, 1);
                    ShinjukuMotionAndVfx.clearBattleOrbs(level, b.battleId);
                    if (gojo != null) {
                        ShinjukuMotionAndVfx.setGojoInfinity(level, gojo, false);
                        ShinjukuMotionAndVfx.executeWorldBisectSlash(level, sukuna, gojo);
                        Vec3 corpsePos = ShinjukuMotionAndVfx.safeGroundPos(level, gojo.getX(), gojo.getY(), gojo.getZ());
                        float yaw = gojo.getYRot();
                        GojoBisectedCorpseEntity corpse = ShinjukuEntities.GOJO_CORPSE.get().create(level);
                        if (corpse != null) {
                            corpse.moveTo(corpsePos.x, corpsePos.y, corpsePos.z, yaw, 0);
                            level.addFreshEntity(corpse);
                        }
                        level.sendParticles(RED_BLOOD, corpsePos.x, corpsePos.y + 0.4, corpsePos.z, 45, 0.8, 0.3, 0.8, 0.05);
                        gojo.getPersistentData().remove(ShinjukuConfig.TAG_BATTLE_ACTIVE);
                        gojo.discard();
                    }
                    sendCue(level, state, b, "msg.jujutsu_kaisen_cursed_paths.shinjuku.speaker.sukuna",
                        "msg.jujutsu_kaisen_cursed_paths.shinjuku.p8.never_forget", 110, 1, 0);
                }
                if (b.stepTicks >= 120) {
                    finishBattle(level, state, b, sukuna);
                }
            }
        }
    }

    private static void finishBattle(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b, SukunaNpcEntity sukuna) {
        b.finished = true;
        b.domainActive = false;
        b.domainVisualMode = 0;
        b.wheelVisible = false;
        ShinjukuMotionAndVfx.clearBattleOrbs(level, b.battleId);
        if (sukuna != null) {
            ShinjukuMotionAndVfx.closeMalevolentShrine(level, sukuna, b.arenaCenter, 40.0f);
            ShinjukuMotionAndVfx.releaseHover(sukuna);
            sukuna.getPersistentData().remove(ShinjukuConfig.TAG_BATTLE_ACTIVE);
            sukuna.getPersistentData().remove(ShinjukuConfig.TAG_AMPLIFICATION);
            sukuna.getPersistentData().putBoolean(ShinjukuConfig.TAG_BATTLE_DONE, true);
            syncWheel(level, state, b, sukuna, 0);
        }
        syncArena(level, state, b);
        state.setDirty();
        LOGGER.info("[ShinjukuBattle] 新宿决战完结 battleId={}", b.battleId);
    }

    // ==================== 1 分钟极小领域超高速立体打斗（苍+赫+解+捌+残影连段全开） ====================
    private static void runIntenseTinyDomainBattle(ServerLevel level, ShinjukuState.Battle b,
                                                   SukunaNpcEntity sukuna, GojoEntity gojo, int tick) {
        // 基础层：持续运行立体环绕滑步、挑空下劈、轰飞追击、远程对射
        ShinjukuMotionAndVfx.runDynamicBout(level, b.battleId, gojo, sukuna, b.arenaCenter, tick, true, 12.0);
        // 御厨子外部持续对浓缩结界轰击刀光
        if (tick % 35 == 0) {
            ShinjukuMotionAndVfx.pulseShrineBarrage(level, sukuna, null, b.arenaCenter, 36.0f, b.shrineOpenTick, tick);
        }
        // 每 80 刻穿插一次重磅术式特写（顺转苍吸扯 / 反转赫近爆 / 八方罗网井字斩 / 蜘蛛网裂地）
        if (tick % 80 == 20) {
            int special = (tick / 80) % 4;
            switch (special) {
                case 0 -> ShinjukuMotionAndVfx.spawnBlueOrb(level, b.battleId, gojo, sukuna,
                    sukuna.position().add(0, 2.0, 0), 2.0f, 30, 0, 0, 0);
                case 1 -> ShinjukuMotionAndVfx.launchStraightRed(level, b.battleId, gojo, sukuna, 1.25f);
                case 2 -> ShinjukuMotionAndVfx.fireDismantleNet(level, sukuna, gojo.getBoundingBox().getCenter());
                case 3 -> ShinjukuMotionAndVfx.castSpiderweb(level, sukuna, gojo.position(), 4.5);
            }
        }
    }

    // ==================== 通用辅助 ====================
    private static MahoragaEntity spawnMahoraga(ServerLevel level, ShinjukuState.Battle b, Vec3 pos, LivingEntity target) {
        MahoragaEntity maho = VoidContent.MAHORAGA.get().create(level);
        if (maho == null) return null;
        maho.moveTo(pos.x, pos.y, pos.z, target.getYRot(), 0);
        maho.setTarget(target);
        level.addFreshEntity(maho);
        b.mahoragaId = maho.getUUID();
        return maho;
    }

    private static void setAmplification(SukunaNpcEntity sukuna, boolean on) {
        if (on) sukuna.getPersistentData().putBoolean(ShinjukuConfig.TAG_AMPLIFICATION, true);
        else sukuna.getPersistentData().remove(ShinjukuConfig.TAG_AMPLIFICATION);
    }

    private static void faceEachOther(LivingEntity a, LivingEntity b) {
        face(a, b.getEyePosition());
        face(b, a.getEyePosition());
    }

    private static void face(LivingEntity e, Vec3 target) {
        Vec3 d = target.subtract(e.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.max(0.01, d.horizontalDistance())));
        e.setYRot(yaw);
        e.setXRot(pitch);
        e.yBodyRot = yaw;
        e.yHeadRot = yaw;
    }

    private static void spawnRing(ServerLevel level, Vec3 center, double r, net.minecraft.core.particles.ParticleOptions p, int count) {
        for (int i = 0; i < count; i++) {
            double a = i * Math.PI * 2.0 / count;
            level.sendParticles(p, center.x + Math.cos(a) * r, center.y, center.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    private static void sendCue(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b,
                                String speakerKey, String textKey, int duration, int style, int arg) {
        ShinjukuPackets.sendToNearestFocusedPlayers(level, b.battleId, b.arenaCenter, state.battles(),
            new ShinjukuPackets.Cue(speakerKey, textKey, duration, style, arg));
    }

    private static void syncWheel(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b,
                                  SukunaNpcEntity sukuna, int flashTicks) {
        ShinjukuPackets.sendToNearestFocusedPlayers(level, b.battleId, b.arenaCenter, state.battles(),
            new ShinjukuPackets.WheelSync(sukuna.getId(), b.wheelVisible, b.wheelTurns, b.wheelBlack, b.wheelDropped, flashTicks));
    }

    private static void syncArena(ServerLevel level, ShinjukuState state, ShinjukuState.Battle b) {
        int canonSec = 0;
        if (b.tinyDomainTicksLeft > 0) {
            double ratio = ShinjukuConfig.TINY_DOMAIN_CANON_TICKS / (double) ShinjukuConfig.TINY_DOMAIN_PLAY_TICKS;
            canonSec = (int) Math.ceil(b.tinyDomainTicksLeft * ratio / 20.0);
        }
        float radius = b.domainVisualMode == 4 ? ShinjukuConfig.BASKETBALL_RADIUS
            : (b.domainVisualMode == 3 ? 18.0f : 12.0f);
        ShinjukuPackets.sendToNearestFocusedPlayers(level, b.battleId, b.arenaCenter, state.battles(),
            new ShinjukuPackets.ArenaSync(!b.finished, b.phase, b.domainVisualMode,
                b.arenaCenter.x, b.arenaCenter.y, b.arenaCenter.z,
                radius, canonSec, b.gojoRightArmLost, b.sukunaArmLost));
    }
}
