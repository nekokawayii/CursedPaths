package character.shinjuku;

import character.CharacterPackets;
import character.sukuna.SukunaDomainFx;
import cn.blockforge.generated.nnnnr1201forge2.GojoFx;
import cn.blockforge.generated.nnnnr1201forge2.Network;
import cn.blockforge.generated.nnnnr1201forge2.SkillSounds;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

/**
 * 新宿决战专用：立体高机动物理引擎 + 全套真·3D 特效协议驱动器。
 *
 * 1) 严格遵循 GojoFourSkillsClient 心跳续命协议（每刻更新同一个 orbId 的 position 与前瞻点 pos.add(vel)）。
 * 2) 接入宿傩真·3D 斩击（kind=0/72/154/8/9/7/11/260/261）与伏魔御厨子双通道（kind=1 神龛破土 + kind=862 血穹顶）。
 * 3) 借鉴立体战斗机动思路，用真实速度向量 + ClientboundSetEntityMotionPacket + 立体人形残影链（531）与破空光轨（523）
 *    实现环绕滑步、重击轰飞追击、挑空下劈、后跃拉开施法与高空悬浮。
 */
public final class ShinjukuMotionAndVfx {
    private static final AtomicLong ORB_SEQ = new AtomicLong(90000L);
    private static final List<LiveOrb> ACTIVE_ORBS = new ArrayList<>();

    // 复用模组内现成支持任意 Mob 的特效编号
    public static final int FX_AFTERIMAGE_SINGLE = 521; // NaoyaFx.GHOST：半透明立体人形残影
    public static final int FX_AFTERIMAGE_CHAIN = 531;  // NaoyaFx.SHADOW：连续残影串 + 蓝紫火花
    public static final int FX_DASH_TRAIL = 523;        // NaoyaFx.TRAIL：双层破空光轨带
    public static final int FX_HEAVY_SHOCKWAVE = 763;   // GojoBranches.FX_HEAVY：大型猩红重击冲击波
    public static final int FX_DASH_DUST = 788;         // YujiFx.DASH：8 段突进烟尘
    public static final int FX_FIST_WAVE = 792;         // YujiFx.WAVE：5 段破空拳风白线
    public static final int FX_BLACK_FLASH_CLOUD = 797; // YujiFx.BLACK_FLASH：黑闪爆云+震屏

    private enum OrbMode {
        BLUE_HOLD,        // 悬停/环绕的苍球
        RED_STRAIGHT,     // 直线轰击的赫球
        RED_LOOP_BEHIND,  // 阶段 5：正面擦过宿傩 → 绕大圈 → 从背后命中宿傩
        PURPLE_200,       // 阶段 1：200% 虚式「茈」巨球推进
        PURPLE_TAP,       // 高机动游斗中的快速小茈
        RED_TO_SKY_BLUE   // 阶段 7：地面射向高空苍球融合引爆无限制茈
    }

    private static final class LiveOrb {
        final ServerLevel level;
        final UUID battleId;
        final int ownerId;
        final UUID ownerUuid;
        final UUID targetUuid;
        final long orbId;
        final OrbMode mode;
        Vec3 pos;
        Vec3 vel;
        Vec3 anchor;
        float size;
        int age;
        int maxAge;
        double orbitRadius;
        double orbitAngle;
        double angularSpeed;
        long pairedBlueOrbId;
        Runnable onComplete;

        LiveOrb(ServerLevel level, UUID battleId, LivingEntity owner, UUID targetUuid,
                OrbMode mode, Vec3 pos, Vec3 vel, float size, int maxAge) {
            this.level = level;
            this.battleId = battleId;
            this.ownerId = owner.getId();
            this.ownerUuid = owner.getUUID();
            this.targetUuid = targetUuid;
            this.orbId = ORB_SEQ.incrementAndGet();
            this.mode = mode;
            this.pos = pos;
            this.vel = vel;
            this.anchor = pos;
            this.size = size;
            this.maxAge = maxAge;
        }
    }

    private ShinjukuMotionAndVfx() {}

    public static long nextOrbId() {
        return ORB_SEQ.incrementAndGet();
    }

    // ==================== 1. 弹体每刻驱动（解决 3D GLSL 球体消失与无拖尾问题） ====================

    public static void tickOrbs(ServerLevel level) {
        if (ACTIVE_ORBS.isEmpty()) return;
        List<LiveOrb> snapshot = new ArrayList<>(ACTIVE_ORBS);
        for (LiveOrb orb : snapshot) {
            if (!ACTIVE_ORBS.contains(orb) || orb.level != level) continue;
            orb.age++;
            Entity ownerEnt = level.getEntity(orb.ownerUuid);
            LivingEntity owner = ownerEnt instanceof LivingEntity le ? le : null;
            Entity targetEnt = orb.targetUuid == null ? null : level.getEntity(orb.targetUuid);
            LivingEntity target = targetEnt instanceof LivingEntity le && le.isAlive() ? le : null;

            boolean remove = switch (orb.mode) {
                case BLUE_HOLD -> tickBlueHold(orb, owner, target);
                case RED_STRAIGHT -> tickRedStraight(orb, owner, target);
                case RED_LOOP_BEHIND -> tickRedLoopBehind(orb, owner, target);
                case PURPLE_200 -> tickPurple200(orb, owner, target);
                case PURPLE_TAP -> tickPurpleTap(orb, owner, target);
                case RED_TO_SKY_BLUE -> tickRedToSkyBlue(orb, owner);
            };

            if (remove) {
                ACTIVE_ORBS.remove(orb);
                if (orb.onComplete != null) orb.onComplete.run();
            }
        }
    }

    public static void clearBattleOrbs(ServerLevel level, UUID battleId) {
        Iterator<LiveOrb> it = ACTIVE_ORBS.iterator();
        while (it.hasNext()) {
            LiveOrb o = it.next();
            if (battleId.equals(o.battleId)) {
                if (o.mode == OrbMode.BLUE_HOLD) {
                    sendFx(level, GojoFx.BLUE_END, o.ownerId, o.pos, Vec3.ZERO, 0f, 4, o.orbId);
                } else if (o.mode == OrbMode.RED_STRAIGHT || o.mode == OrbMode.RED_LOOP_BEHIND || o.mode == OrbMode.RED_TO_SKY_BLUE) {
                    sendFx(level, GojoFx.RED_END, o.ownerId, o.pos, Vec3.ZERO, 0f, 4, o.orbId);
                } else if (o.mode == OrbMode.PURPLE_200) {
                    sendFx(level, GojoFx.PURPLE_BURST, o.ownerId, o.pos, Vec3.ZERO, 0f, 4, o.orbId);
                }
                it.remove();
            }
        }
    }

    private static boolean tickBlueHold(LiveOrb orb, LivingEntity owner, LivingEntity pullTarget) {
        if (orb.orbitRadius > 0.05) {
            if (pullTarget != null && orb.age < orb.maxAge - 8) {
                orb.anchor = pullTarget.position().add(0, 1.8, 0);
            }
            orb.orbitAngle += orb.angularSpeed;
            orb.pos = orb.anchor.add(
                Math.cos(orb.orbitAngle) * orb.orbitRadius,
                Math.sin(orb.orbitAngle * 2.0) * 0.65,
                Math.sin(orb.orbitAngle) * orb.orbitRadius
            );
        }
        sendFx(orb.level, GojoFx.BLUE, orb.ownerId, orb.pos, orb.pos, orb.size, 6, orb.orbId);

        // 真实引力拉扯效果：将对手拉向苍球并削碎周围方块
        if (pullTarget != null && orb.orbitRadius <= 0.05 && orb.age % 4 == 0) {
            Vec3 pull = orb.pos.subtract(pullTarget.position());
            double d = pull.length();
            if (d > 1.2 && d < 14.0) {
                applyVelocity(orb.level, pullTarget, pull.normalize().scale(0.52).add(0, 0.08, 0));
            }
            if (owner != null && orb.age % 12 == 0) {
                ShinjukuCombatHooks.destroySphere(orb.level, owner, orb.pos, Math.min(3.5, orb.size * 1.1), 24);
            }
        }

        if (orb.age >= orb.maxAge) {
            sendFx(orb.level, GojoFx.BLUE_END, orb.ownerId, orb.pos, Vec3.ZERO, orb.size * 1.6f, 16, orb.orbId);
            return true;
        }
        return false;
    }

    private static boolean tickRedStraight(LiveOrb orb, LivingEntity owner, LivingEntity target) {
        if (target != null) {
            Vec3 desired = target.getBoundingBox().getCenter().subtract(orb.pos);
            if (desired.lengthSqr() > 0.04) {
                orb.vel = orb.vel.scale(0.75).add(desired.normalize().scale(0.45)).normalize().scale(1.55);
            }
        }
        orb.pos = orb.pos.add(orb.vel);
        sendFx(orb.level, GojoFx.RED, orb.ownerId, orb.pos, orb.pos.add(orb.vel), orb.size, 6, orb.orbId);

        boolean hit = target != null && orb.pos.distanceToSqr(target.getBoundingBox().getCenter()) <= 3.6;
        if (hit || orb.age >= orb.maxAge) {
            Vec3 blastAt = hit && target != null ? target.getBoundingBox().getCenter() : orb.pos;
            sendFx(orb.level, GojoFx.RED_END, orb.ownerId, blastAt, Vec3.ZERO, 6.0f, 26, orb.orbId);
            sendFx(orb.level, FX_HEAVY_SHOCKWAVE, orb.ownerId, blastAt, orb.vel.normalize(), 2.4f, 14, 0L);
            orb.level.playSound(null, blastAt.x, blastAt.y, blastAt.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.5f, 0.85f);
            if (owner != null) {
                ShinjukuCombatHooks.destroySphere(orb.level, owner, blastAt, 3.4, 70);
            }
            if (target != null) {
                Vec3 kb = horizDir(orb.vel).scale(1.85).add(0, 0.42, 0);
                applyVelocity(orb.level, target, kb);
                hurtVisual(orb.level, target, 32f);
            }
            return true;
        }
        return false;
    }

    private static boolean tickRedLoopBehind(LiveOrb orb, LivingEntity owner, LivingEntity sukuna) {
        if (sukuna == null) {
            sendFx(orb.level, GojoFx.RED_END, orb.ownerId, orb.pos, Vec3.ZERO, 0f, 4, orb.orbId);
            return true;
        }
        Vec3 sCenter = sukuna.position().add(0, 1.25, 0);
        Vec3 forward = owner != null ? horizDir(sukuna.position().subtract(owner.position())) : new Vec3(1, 0, 0);
        Vec3 right = new Vec3(-forward.z, 0, forward.x);

        Vec3 nextPos;
        if (orb.age <= 14) {
            // 第一段：从五条悟正面疾驰擦过宿傩身侧（触发宿傩展延格挡火花，但赫不爆炸！）
            double t = orb.age / 14.0;
            Vec3 start = owner != null ? owner.getEyePosition() : sCenter.subtract(forward.scale(8.0));
            Vec3 passPoint = sCenter.add(right.scale(1.6)).add(forward.scale(2.0));
            nextPos = start.lerp(passPoint, t);
            if (orb.age == 12) {
                sendFx(orb.level, GojoFx.HIT, sukuna.getId(), sCenter, Vec3.ZERO, 1.6f, 10, 0L);
                orb.level.playSound(null, sukuna.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.8f, 0.75f);
            }
        } else if (orb.age <= 44) {
            // 第二段：「赫还没炸」—— 在宿傩后方拉出一道半径 7.5 格的高速大回旋弧线！
            double u = (orb.age - 14) / 30.0;
            double ang = u * Math.PI * 1.25; // 从右前方绕到正后方
            double rad = 7.2 * Math.sin(u * Math.PI * 0.85) + 2.2;
            nextPos = sCenter
                .add(forward.scale(2.0 + Math.sin(ang * 0.7) * rad))
                .add(right.scale(Math.cos(ang) * rad))
                .add(0, 1.4 * Math.sin(u * Math.PI), 0);
        } else {
            // 第三段：从宿傩正后方猛然加速扎向宿傩后背！
            Vec3 toBack = sCenter.subtract(orb.pos);
            nextPos = orb.pos.add(toBack.length() <= 1.8 ? toBack : toBack.normalize().scale(1.9));
        }

        Vec3 stepVel = nextPos.subtract(orb.pos);
        if (stepVel.lengthSqr() < 1e-4) stepVel = forward;
        orb.pos = nextPos;
        orb.vel = stepVel;
        sendFx(orb.level, GojoFx.RED, orb.ownerId, orb.pos, orb.pos.add(stepVel), orb.size, 6, orb.orbId);

        if (orb.age >= 46 && orb.pos.distanceToSqr(sCenter) <= 3.2 || orb.age >= orb.maxAge) {
            sendFx(orb.level, GojoFx.RED_END, orb.ownerId, sCenter, Vec3.ZERO, 6.8f, 26, orb.orbId);
            sendFx(orb.level, FX_HEAVY_SHOCKWAVE, orb.ownerId, sCenter, forward.scale(-1), 2.6f, 14, 0L);
            orb.level.playSound(null, sCenter.x, sCenter.y, sCenter.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.8f, 0.8f);
            if (owner != null) {
                ShinjukuCombatHooks.destroySphere(orb.level, owner, sCenter, 3.2, 65);
                // 把宿傩直接从背后炸飞推向五条悟面前，完美衔接正面黑闪！
                Vec3 pushToGojo = horizDir(owner.position().subtract(sukuna.position())).scale(1.55).add(0, 0.25, 0);
                applyVelocity(orb.level, sukuna, pushToGojo);
            }
            hurtVisual(orb.level, sukuna, 35f);
            return true;
        }
        return false;
    }

    private static boolean tickPurple200(LiveOrb orb, LivingEntity owner, LivingEntity sukuna) {
        if (sukuna != null) {
            Vec3 desired = sukuna.getBoundingBox().getCenter().subtract(orb.pos);
            if (desired.lengthSqr() > 0.25) {
                orb.vel = orb.vel.scale(0.8).add(desired.normalize().scale(0.4)).normalize().scale(1.75);
            }
        }
        orb.pos = orb.pos.add(orb.vel);
        // size = 6.0f (>= 4.5f) 触发 GojoFourSkillsClient 专属 200% 咏唱茈着色器与 30 段长拖尾！
        sendFx(orb.level, GojoFx.PURPLE, orb.ownerId, orb.pos, orb.pos.add(orb.vel), 6.0f, 6, orb.orbId);
        if (owner != null && orb.age % 2 == 0) {
            ShinjukuCombatHooks.destroySphere(orb.level, owner, orb.pos, 3.0, 45);
        }

        boolean hit = sukuna != null && orb.pos.distanceToSqr(sukuna.getBoundingBox().getCenter()) <= 6.2;
        if (hit || orb.age >= orb.maxAge) {
            Vec3 impact = hit && sukuna != null ? sukuna.getBoundingBox().getCenter() : orb.pos;
            sendFx(orb.level, GojoFx.PURPLE_BURST, orb.ownerId, impact, Vec3.ZERO, 12.0f, 30, orb.orbId);
            sendFx(orb.level, GojoFx.BIG_BANG, orb.ownerId, impact, Vec3.ZERO, 11.0f, 40, orb.orbId);
            orb.level.playSound(null, impact.x, impact.y, impact.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3.6f, 0.6f);
            if (owner != null) {
                ShinjukuCombatHooks.destroySphere(orb.level, owner, impact, 4.5, 140);
            }
            if (sukuna != null) {
                applyVelocity(orb.level, sukuna, horizDir(orb.vel).scale(1.9).add(0, 0.45, 0));
                hurtVisual(orb.level, sukuna, 55f);
            }
            return true;
        }
        return false;
    }

    private static boolean tickPurpleTap(LiveOrb orb, LivingEntity owner, LivingEntity target) {
        orb.pos = orb.pos.add(orb.vel);
        sendFx(orb.level, GojoFx.PURPLE_TAP, orb.ownerId, orb.pos, orb.pos.add(orb.vel), 1.0f, 6, orb.orbId);
        boolean hit = target != null && orb.pos.distanceToSqr(target.getBoundingBox().getCenter()) <= 3.0;
        if (hit || orb.age >= orb.maxAge) {
            Vec3 at = hit && target != null ? target.getBoundingBox().getCenter() : orb.pos;
            sendFx(orb.level, GojoFx.PURPLE_TAP_BURST, orb.ownerId, at, Vec3.ZERO, 2.5f, 14, orb.orbId);
            if (hit && target != null) {
                applyVelocity(orb.level, target, horizDir(orb.vel).scale(1.1).add(0, 0.25, 0));
                hurtVisual(orb.level, target, 18f);
            }
            return true;
        }
        return false;
    }

    private static boolean tickRedToSkyBlue(LiveOrb orb, LivingEntity owner) {
        Vec3 toSky = orb.anchor.subtract(orb.pos);
        double dist = toSky.length();
        Vec3 step = dist <= 1.5 ? toSky : toSky.normalize().scale(1.25);
        orb.pos = orb.pos.add(step);
        sendFx(orb.level, GojoFx.RED, orb.ownerId, orb.pos, orb.pos.add(step), 1.6f, 6, orb.orbId);

        if (dist <= 1.6 || orb.age >= orb.maxAge) {
            // 苍与赫在高空正式相撞！同时静默销毁两颗球体并引爆全域无限制茈！
            sendFx(orb.level, GojoFx.RED_END, orb.ownerId, orb.anchor, Vec3.ZERO, 0f, 4, orb.orbId);
            if (orb.pairedBlueOrbId > 0) {
                ACTIVE_ORBS.removeIf(b -> b.orbId == orb.pairedBlueOrbId);
                sendFx(orb.level, GojoFx.BLUE_END, orb.ownerId, orb.anchor, Vec3.ZERO, 0f, 4, orb.pairedBlueOrbId);
            }
            sendFx(orb.level, GojoFx.PURPLE_FORM, orb.ownerId, orb.anchor, Vec3.ZERO, 6.0f, 30, 0L);
            sendFx(orb.level, GojoFx.UNLIMITED, orb.ownerId, orb.anchor, Vec3.ZERO, 30.0f, 70, 0L);
            sendFx(orb.level, GojoFx.BIG_BANG, orb.ownerId, orb.anchor, Vec3.ZERO, 13.0f, 50, 0L);
            return true;
        }
        return false;
    }

    // ==================== 2. 弹体发射公开 API ====================

    public static long spawnBlueOrb(ServerLevel level, UUID battleId, LivingEntity gojo, LivingEntity pullTarget,
                                    Vec3 pos, float size, int durationTicks, double orbitRadius, double initialAngle, double angularSpeed) {
        LiveOrb orb = new LiveOrb(level, battleId, gojo, pullTarget == null ? null : pullTarget.getUUID(),
            OrbMode.BLUE_HOLD, pos, Vec3.ZERO, size, durationTicks);
        orb.orbitRadius = orbitRadius;
        orb.orbitAngle = initialAngle;
        orb.angularSpeed = angularSpeed;
        ACTIVE_ORBS.add(orb);
        return orb.orbId;
    }

    public static void launchPurple200(ServerLevel level, UUID battleId, LivingEntity gojo, LivingEntity sukuna, Vec3 gatherPos) {
        sendFx(level, GojoFx.PURPLE_FORM, gojo.getId(), gatherPos, Vec3.ZERO, 6.0f, 30, 0L);
        Vec3 dir = sukuna.getBoundingBox().getCenter().subtract(gatherPos).normalize();
        LiveOrb orb = new LiveOrb(level, battleId, gojo, sukuna.getUUID(),
            OrbMode.PURPLE_200, gatherPos, dir.scale(1.75), 6.0f, 45);
        ACTIVE_ORBS.add(orb);
    }

    public static void launchStraightRed(ServerLevel level, UUID battleId, LivingEntity gojo, LivingEntity target, float size) {
        Vec3 start = gojo.getEyePosition().add(gojo.getLookAngle().scale(0.8));
        Vec3 dir = target.getBoundingBox().getCenter().subtract(start).normalize();
        LiveOrb orb = new LiveOrb(level, battleId, gojo, target.getUUID(),
            OrbMode.RED_STRAIGHT, start, dir.scale(1.55), size, 35);
        ACTIVE_ORBS.add(orb);
    }

    public static void launchLoopingRed(ServerLevel level, UUID battleId, LivingEntity gojo, LivingEntity sukuna, Runnable onBackHit) {
        Vec3 start = gojo.getEyePosition().add(gojo.getLookAngle().scale(0.8));
        Vec3 dir = sukuna.getBoundingBox().getCenter().subtract(start).normalize();
        LiveOrb orb = new LiveOrb(level, battleId, gojo, sukuna.getUUID(),
            OrbMode.RED_LOOP_BEHIND, start, dir.scale(1.4), 1.35f, 65);
        orb.onComplete = onBackHit;
        ACTIVE_ORBS.add(orb);
    }

    public static void launchPurpleTap(ServerLevel level, UUID battleId, LivingEntity gojo, LivingEntity target) {
        Vec3 start = gojo.getEyePosition().add(gojo.getLookAngle().scale(0.7));
        Vec3 dir = target.getBoundingBox().getCenter().subtract(start).normalize();
        sendFx(level, GojoFx.PURPLE_TAP_BURST, gojo.getId(), start, Vec3.ZERO, 1.4f, 10, 0L);
        LiveOrb orb = new LiveOrb(level, battleId, gojo, target.getUUID(),
            OrbMode.PURPLE_TAP, start, dir.scale(1.8), 1.0f, 24);
        ACTIVE_ORBS.add(orb);
    }

    public static void launchSkyFusionRed(ServerLevel level, UUID battleId, LivingEntity gojo, Vec3 skyBluePos,
                                          long pairedBlueOrbId, Runnable onFusionDetonate) {
        Vec3 start = gojo.getEyePosition().add(0, 0.4, 0);
        Vec3 dir = skyBluePos.subtract(start).normalize();
        LiveOrb orb = new LiveOrb(level, battleId, gojo, null,
            OrbMode.RED_TO_SKY_BLUE, start, dir.scale(1.25), 1.6f, 45);
        orb.anchor = skyBluePos;
        orb.pairedBlueOrbId = pairedBlueOrbId;
        orb.onComplete = onFusionDetonate;
        ACTIVE_ORBS.add(orb);
    }

    // ==================== 3. 五条悟无下限 3D 球壳 & 宿傩真·3D 斩击与御厨子 ====================

    public static void setGojoInfinity(ServerLevel level, LivingEntity gojo, boolean active) {
        Network.CHANNEL.send(
            PacketDistributor.DIMENSION.with(level::dimension),
            new CharacterPackets.InfinityState(gojo.getId(), active ? 1 : 0, 3.2f, 0.6f)
        );
    }

    /** 宿傩发射飞行「解」光刃群（kind=0）+ 挥砍刀光（kind=72）。 */
    public static void fireDismantleVolley(ServerLevel level, LivingEntity sukuna, Vec3 targetPos, int blades, boolean redAwakened) {
        sukuna.swing(InteractionHand.MAIN_HAND);
        Vec3 origin = sukuna.getEyePosition();
        Vec3 baseDir = targetPos.subtract(origin);
        baseDir = baseDir.lengthSqr() < 0.01 ? sukuna.getLookAngle() : baseDir.normalize();
        Vec3 side = new Vec3(-baseDir.z, 0, baseDir.x).normalize();

        for (int i = 0; i < blades; i++) {
            double spread = (i - (blades - 1) * 0.5) * 0.14;
            Vec3 dir = baseDir.add(side.scale(spread)).normalize();
            int angle = (i * 37 + 25) % 180;
            long seed = (redAwakened ? 720L : 0L) + angle;
            sendFx(level, 0, sukuna.getId(), origin.add(side.scale(spread * 2.0)), dir.scale(1.25), 11.0f, 22, seed);
        }
        sendFx(level, 72, sukuna.getId(), origin.add(baseDir.scale(2.0)), baseDir, 9.0f, 10, (redAwakened ? 720L : 0L) + 35L);
        level.playSound(null, sukuna.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 2.0f, 0.65f);
    }

    /** 宿傩平推 3 横 + 3 竖「八方罗网」井字斩网（kind=0）。 */
    public static void fireDismantleNet(ServerLevel level, LivingEntity sukuna, Vec3 targetPos) {
        sukuna.swing(InteractionHand.MAIN_HAND);
        Vec3 origin = sukuna.position().add(0, 0.4, 0);
        Vec3 d = targetPos.subtract(sukuna.position());
        d = d.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : d.normalize();
        Vec3 s = new Vec3(-d.z, 0, d.x).normalize();
        for (int j = -1; j <= 1; j++) {
            sendFx(level, 0, sukuna.getId(), origin.add(0, 1.4 + j * 1.4, 0), d.scale(1.15), 9.5f, 24, 720L);
            sendFx(level, 0, sukuna.getId(), origin.add(0, 1.4, 0).add(s.scale(j * 1.4)), d.scale(1.15), 9.5f, 24, 720L + 90L);
        }
        level.playSound(null, sukuna.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 2.2f, 0.55f);
    }

    /** 宿傩贴身「捌」多重连斩（kind=154 切线 + kind=11 贴体交叉红痕 + kind=261 飙血）。 */
    public static void performCleaveCombo(ServerLevel level, LivingEntity sukuna, LivingEntity target) {
        sukuna.swing(InteractionHand.MAIN_HAND);
        Vec3 center = target.getBoundingBox().getCenter();
        for (int i = 0; i < 5; i++) {
            double a = level.random.nextDouble() * Math.PI * 2.0;
            double tilt = (level.random.nextDouble() - 0.5) * 1.2;
            Vec3 axis = new Vec3(Math.cos(a), tilt, Math.sin(a)).normalize();
            sendFx(level, 154, sukuna.getId(), center.subtract(axis.scale(2.4)), axis.scale(4.8), 1.0f, 10, 1L);
        }
        sendFx(level, 11, target.getId(), center, center.subtract(target.position()), Math.max(4.0f, target.getBbHeight() * 2.8f), 10, level.random.nextLong());
        sendFx(level, 261, target.getId(), target.position(), new Vec3(0.4, 0.9, 0.2).normalize(), 0.0f, 12, sukuna.getId());
        hurtVisual(level, target, 18f);
    }

    /** 宿傩「蜘蛛网」地面裂解斩（kind=154 蓄丝切裂 + kind=173 扬尘）。 */
    public static void castSpiderweb(ServerLevel level, LivingEntity sukuna, Vec3 center, double radius) {
        int spokes = 8;
        for (int i = 0; i < spokes; i++) {
            double a0 = i * Math.PI * 2.0 / spokes;
            double a1 = (i + 1) * Math.PI * 2.0 / spokes;
            Vec3 outer0 = center.add(Math.cos(a0) * radius, 0.15, Math.sin(a0) * radius);
            Vec3 outer1 = center.add(Math.cos(a1) * radius, 0.15, Math.sin(a1) * radius);
            Vec3 mid0 = center.add(Math.cos(a0) * radius * 0.5, 0.15, Math.sin(a0) * radius * 0.5);
            Vec3 mid1 = center.add(Math.cos(a1) * radius * 0.5, 0.15, Math.sin(a1) * radius * 0.5);
            sendFx(level, 154, sukuna.getId(), center.add(0, 0.15, 0), outer0.subtract(center.add(0, 0.15, 0)), 0.12f, 23, 0L);
            sendFx(level, 154, sukuna.getId(), outer0, outer1.subtract(outer0), 0.12f, 23, 0L);
            sendFx(level, 154, sukuna.getId(), mid0, mid1.subtract(mid0), 0.12f, 23, 0L);
        }
        sendFx(level, 173, sukuna.getId(), center, Vec3.ZERO, 2.6f, 14, 0L);
    }

    /** 开启伏魔御厨子双通道 3D 神龛破土 + 血色炼狱穹顶！ */
    public static void openMalevolentShrine(ServerLevel level, LivingEntity sukuna, Vec3 center, float radius, long openTick) {
        Vec3 shrineOffset = shrineOffsetFor(sukuna);
        // 通道 1：life 必须传 >= 1200 以完整播放 18 刻神龛从地底破土升起动画 + 远景万刀风暴！
        sendFx(level, 1, sukuna.getId(), center, shrineOffset, radius, 1200, openTick);
        // 通道 2：862 生成 GLSL 炼狱血穹顶 + 冲击波 + 近身立体弯刃风暴
        sendFx(level, SukunaDomainFx.DOMAIN_BURST, sukuna.getId(), center, shrineOffset, radius, 1200, SukunaDomainFx.FLAG_BURNING);
    }

    /** 伏魔御厨子维持与对目标聚焦乱刃狂斩（863 + 11）。 */
    public static void pulseShrineBarrage(ServerLevel level, LivingEntity sukuna, LivingEntity victim, Vec3 center, float radius, long openTick, int tick) {
        if (tick % 35 == 0) {
            sendFx(level, 1, sukuna.getId(), center, shrineOffsetFor(sukuna), radius, 1100, openTick);
        }
        if (victim != null && tick % 6 == 0) {
            long packed = (victim.getId() & 0xFFFFFFFFL) | (1L << 32);
            Vec3 vc = victim.getBoundingBox().getCenter();
            sendFx(level, SukunaDomainFx.DOMAIN_HIT_FOCUS, sukuna.getId(), vc, new Vec3(1, 0, 0), Math.max(1.6f, victim.getBbHeight()), 10, packed);
            sendFx(level, 11, victim.getId(), vc, vc.subtract(victim.position()), 3.2f, 6, level.random.nextLong());
        }
    }

    /** 关闭伏魔御厨子（864 神龛沉入大地 + 5 移除常驻刀海）。 */
    public static void closeMalevolentShrine(ServerLevel level, LivingEntity sukuna, Vec3 center, float radius) {
        Vec3 shrineOffset = shrineOffsetFor(sukuna);
        sendFx(level, SukunaDomainFx.DOMAIN_CLOSE, sukuna.getId(), center, shrineOffset, radius, 26, SukunaDomainFx.FLAG_BURNING);
        sendFx(level, 5, sukuna.getId(), center, Vec3.ZERO, 0f, 0, 0L);
    }

    private static Vec3 shrineOffsetFor(LivingEntity sukuna) {
        double yawRad = Math.toRadians(sukuna.getYRot());
        return new Vec3(Math.sin(yawRad) * 10.0, 0.0, -Math.cos(yawRad) * 10.0);
    }

    /** 满象高压「穿血」水束狙击（复用 GojoFx.BEAM 高速光轴 + 水花爆点）。 */
    public static void firePiercingWaterBeam(ServerLevel level, LivingEntity sukuna, Vec3 from, Vec3 to) {
        sukuna.swing(InteractionHand.MAIN_HAND);
        // GojoFx.BEAM 的 direction 传终点世界坐标！
        sendFx(level, GojoFx.BEAM, sukuna.getId(), from, to, 0.36f, 14, 0L);
        int steps = Math.max(4, (int) (from.distanceTo(to) * 2.0));
        for (int i = 0; i <= steps; i++) {
            Vec3 p = from.lerp(to, i / (double) steps);
            level.sendParticles(ParticleTypes.SPLASH, p.x, p.y, p.z, 3, 0.08, 0.08, 0.08, 0.02);
        }
        ShinjukuCombatHooks.destroyLine(level, sukuna, from, to, 1.3, 35);
        level.playSound(null, from.x, from.y, from.z, SoundEvents.TRIDENT_THUNDER, SoundSource.HOSTILE, 2.0f, 1.65f);
    }

    /** 魔虚罗第二次适应：远程飞翔斩击（巨型红黑飞刃 + 横贯刀光 + 飙血断臂）。 */
    public static void fireMahoragaWorldPrototypeSlash(ServerLevel level, LivingEntity mahoOrSukuna, LivingEntity gojo) {
        mahoOrSukuna.swing(InteractionHand.MAIN_HAND);
        Vec3 from = mahoOrSukuna.getEyePosition();
        Vec3 to = gojo.getBoundingBox().getCenter();
        Vec3 dir = to.subtract(from).normalize();
        sendFx(level, 0, mahoOrSukuna.getId(), from, dir.scale(1.8), 16.0f, 24, 720L + 22L);
        sendFx(level, 72, mahoOrSukuna.getId(), to, dir, 16.0f, 12, 720L + 22L);
        sendFx(level, 261, gojo.getId(), gojo.position(), new Vec3(0.7, 0.6, 0.2).normalize(), 0.0f, 16, mahoOrSukuna.getId());
        sendFx(level, FX_HEAVY_SHOCKWAVE, mahoOrSukuna.getId(), to, dir, 2.5f, 14, 0L);
        ShinjukuCombatHooks.destroyLine(level, mahoOrSukuna, from, to.add(dir.scale(6.0)), 2.2, 95);
        applyVelocity(level, gojo, horizDir(dir).scale(1.4).add(0, 0.35, 0));
        hurtVisual(level, gojo, 48f);
        level.playSound(null, gojo.blockPosition(), SoundEvents.WITHER_BREAK_BLOCK, SoundSource.HOSTILE, 2.2f, 0.75f);
    }

    /** 阶段 8：「斩断世界的斩击」真实模型网格水平腰斩 + 横贯天际空间裂刃。 */
    public static void executeWorldBisectSlash(ServerLevel level, LivingEntity sukuna, LivingEntity gojo) {
        Vec3 gc = gojo.getBoundingBox().getCenter();
        Vec3 dir = horizDir(gc.subtract(sukuna.position()));
        // 空间斩巨型水平白刃
        sendFx(level, 72, sukuna.getId(), gc, dir, 28.0f, 18, 0L);
        // SlashImpactClient 真实模型水平网格切分抛飞 + 38 颗飙血！
        sendFx(level, 261, gojo.getId(), gojo.position(), new Vec3(0.0, 1.0, 0.0), 1.0f, 100, sukuna.getId());
        SkillSounds.play(gojo, "domainshatter", 2.6f);
    }

    /** 双通道黑闪雷暴（85 空间黑红巨雷 + 797 黑红爆云与近距震屏 + 重击飞退）。 */
    public static void triggerBlackFlashImpact(ServerLevel level, LivingEntity attacker, LivingEntity target, double launchPower) {
        attacker.swing(InteractionHand.MAIN_HAND);
        Vec3 pos = target.getBoundingBox().getCenter();
        Vec3 dir = horizDir(target.position().subtract(attacker.position()));
        sendFx(level, 85, attacker.getId(), pos, dir, 2.0f, 20, attacker.getId());
        sendFx(level, FX_BLACK_FLASH_CLOUD, attacker.getId(), pos, dir, 2.2f, 18, 0L);
        sendFx(level, FX_HEAVY_SHOCKWAVE, attacker.getId(), pos, dir, 2.8f, 14, 0L);
        SkillSounds.play(target, "black_flash", 3.5f);
        if (launchPower > 0.05) {
            applyVelocity(level, target, dir.scale(launchPower).add(0, 0.42, 0));
        }
        hurtVisual(level, target, 55f);
    }

    // ==================== 4. 立体高机动物理与连续游斗编排 ====================

    /** 设置实体真实速度向量并立即同步给所有追踪客户端，呈现丝滑冲刺/击飞插值！ */
    public static void applyVelocity(ServerLevel level, LivingEntity entity, Vec3 vel) {
        entity.setDeltaMovement(vel);
        entity.hasImpulse = true;
        entity.hurtMarked = true;
        entity.fallDistance = 0;
        level.getChunkSource().broadcast(entity, new ClientboundSetEntityMotionPacket(entity));
    }

    /** 空中悬浮定位（用于高空咏唱 200% 茈、高空射赫等立体镜头）。 */
    public static void hoverAt(ServerLevel level, LivingEntity entity, Vec3 targetAirPos) {
        entity.setNoGravity(true);
        entity.fallDistance = 0;
        Vec3 delta = targetAirPos.subtract(entity.position());
        if (delta.lengthSqr() > 9.0) {
            blinkWithShockwave(level, entity, targetAirPos);
        } else if (delta.lengthSqr() > 0.08) {
            applyVelocity(level, entity, delta.scale(0.35));
        } else {
            applyVelocity(level, entity, Vec3.ZERO);
        }
    }

    public static void releaseHover(LivingEntity entity) {
        if (entity != null && entity.isNoGravity()) {
            entity.setNoGravity(false);
            entity.fallDistance = 0;
        }
    }

    /** 带立体人形残影链（531）与破空光轨（523）的高速物理突进！ */
    public static void dashToward(ServerLevel level, LivingEntity mover, Vec3 dest, double speed, boolean afterimages) {
        Vec3 delta = dest.subtract(mover.position());
        double dist = delta.length();
        if (dist < 0.6) return;
        Vec3 dir = delta.scale(1.0 / dist);
        Vec3 horiz = horizDir(dir);
        if (afterimages) {
            // NaoyaVisuals 会沿 horiz 偏移 1.2 格画残影，减去 1.2*horiz 让残影精准留在起跳原地
            sendFx(level, FX_AFTERIMAGE_CHAIN, mover.getId(), mover.position().subtract(horiz.scale(1.2)), horiz, 1.0f, 20, 0L);
            sendFx(level, FX_DASH_TRAIL, mover.getId(), mover.position().add(0, 0.9, 0), dir.scale(Math.min(dist, 5.5)), 1.0f, 10, 0L);
        }
        Vec3 vel = dir.scale(Math.min(speed, dist * 0.65));
        if (mover.onGround() && vel.y < 0.22) vel = new Vec3(vel.x, 0.24, vel.z);
        applyVelocity(level, mover, vel);
    }

    /** 后空翻/疾退拉开理想施法射程（借鉴 jujutsu-vfx CatTactics.forCast）。 */
    public static void retreatFrom(ServerLevel level, LivingEntity mover, LivingEntity opponent, double desiredDist) {
        Vec3 away = horizDir(mover.position().subtract(opponent.position()));
        double cur = mover.distanceTo(opponent);
        if (cur >= desiredDist - 1.0) return;
        Vec3 target = safeGroundPos(level, opponent.getX() + away.x * desiredDist, opponent.getY(), opponent.getZ() + away.z * desiredDist);
        sendFx(level, FX_AFTERIMAGE_SINGLE, mover.getId(), mover.position().subtract(away.scale(1.2)), away.scale(-1), 1.0f, 14, 0L);
        sendFx(level, FX_DASH_DUST, mover.getId(), mover.position(), away, 1.0f, 10, 0L);
        Vec3 hop = target.subtract(mover.position()).scale(0.38).add(0, 0.42, 0);
        applyVelocity(level, mover, hop);
    }

    /** 双端空间波纹瞬移（GojoFx.TELEPORT 正确协议：position=起点，direction=终点世界坐标！）。 */
    public static void blinkWithShockwave(ServerLevel level, LivingEntity mover, Vec3 dest) {
        Vec3 from = mover.position();
        Vec3 safe = mover.isNoGravity() ? dest : safeGroundPos(level, dest.x, dest.y, dest.z);
        Vec3 horiz = horizDir(safe.subtract(from));
        sendFx(level, FX_AFTERIMAGE_SINGLE, mover.getId(), from.subtract(horiz.scale(1.2)), horiz, 1.0f, 14, 0L);
        sendFx(level, GojoFx.TELEPORT, mover.getId(), from.add(0, 1.0, 0), safe.add(0, 1.0, 0), 1.8f, 14, 0L);
        mover.setDeltaMovement(Vec3.ZERO);
        mover.fallDistance = 0;
        mover.teleportTo(safe.x, safe.y, safe.z);
        level.playSound(null, safe.x, safe.y, safe.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.2f, 1.35f);
    }

    /**
     * 核心高机动立体拆招循环（彻底替代站桩肉搏！）：
     * 以 40 刻为一个战术小节，自动交替执行：
     * - 切向残影高速环绕拼拳（音爆环 188 + 无下限护盾波纹 187）
     * - 重拳轰飞 → 破空光轨追击截停
     * - 上勾拳挑空 → 瞬移升空下劈砸地（763 大冲击波）
     * - 后跃拉开 → 宿傩「解」飞刃群对轰五条悟快速小「茈」/「苍」
     */
    public static void runDynamicBout(ServerLevel level, UUID battleId, LivingEntity gojo, LivingEntity sukuna,
                                      Vec3 arenaAnchor, int tick, boolean sukunaAmplified, double maxRadius) {
        int cycle = (tick / 40) % 4;
        int sub = tick % 40;

        // 防止跑出主战场太远：超出 maxRadius 时向场地中心回折冲刺
        if (gojo.position().distanceToSqr(arenaAnchor) > maxRadius * maxRadius) {
            dashToward(level, gojo, arenaAnchor, 1.35, true);
        }
        if (sukuna.position().distanceToSqr(arenaAnchor) > maxRadius * maxRadius) {
            dashToward(level, sukuna, arenaAnchor, 1.35, true);
        }

        switch (cycle) {
            case 0 -> { // 小节 A：高速切向环绕滑步 + 残影贴身连打
                if (sub % 5 == 0) {
                    Vec3 diff = sukuna.position().subtract(gojo.position());
                    double dist = diff.horizontalDistance();
                    Vec3 dir = horizDir(diff);
                    Vec3 tangent = new Vec3(-dir.z, 0, dir.x);
                    // 双方沿切向高速错位滑步并逼近
                    Vec3 gVel = tangent.scale(0.68).add(dir.scale(dist > 3.2 ? 0.55 : -0.18)).add(0, gojo.onGround() ? 0.22 : 0, 0);
                    Vec3 sVel = tangent.scale(-0.68).add(dir.scale(dist > 3.2 ? -0.55 : 0.18)).add(0, sukuna.onGround() ? 0.22 : 0, 0);
                    applyVelocity(level, gojo, gVel);
                    applyVelocity(level, sukuna, sVel);
                    if (sub % 10 == 0) {
                        sendFx(level, FX_AFTERIMAGE_CHAIN, gojo.getId(), gojo.position().subtract(tangent.scale(1.2)), tangent, 1.0f, 16, 0L);
                        sendFx(level, FX_AFTERIMAGE_CHAIN, sukuna.getId(), sukuna.position().subtract(tangent.scale(-1.2)), tangent.scale(-1), 1.0f, 16, 0L);
                    }
                }
                if (sub % 8 == 4) {
                    gojo.swing(InteractionHand.MAIN_HAND);
                    sukuna.swing(InteractionHand.MAIN_HAND);
                    Vec3 mid = gojo.getBoundingBox().getCenter().add(sukuna.getBoundingBox().getCenter()).scale(0.5);
                    sendFx(level, GojoFx.HIT, gojo.getId(), mid, Vec3.ZERO, 1.5f, 9, 0L);
                    sendFx(level, FX_FIST_WAVE, gojo.getId(), gojo.getEyePosition(), horizDir(sukuna.position().subtract(gojo.position())), 1.0f, 8, 0L);
                    if (!sukunaAmplified) {
                        sendFx(level, GojoFx.BLOCK, gojo.getId(), gojo.getBoundingBox().getCenter(), Vec3.ZERO, 1.6f, 10, 0L);
                    } else {
                        sendFx(level, 11, gojo.getId(), gojo.getBoundingBox().getCenter(), new Vec3(0, 0.9, 0), 3.0f, 8, level.random.nextLong());
                    }
                    level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 1.4f, 0.95f + (sub % 3) * 0.1f);
                }
            }
            case 1 -> { // 小节 B：重拳横向轰飞 + 破空光轨残影追击！
                if (sub == 2) {
                    dashToward(level, gojo, sukuna.position(), 1.5, true);
                } else if (sub == 8) {
                    gojo.swing(InteractionHand.MAIN_HAND);
                    Vec3 launchDir = horizDir(sukuna.position().subtract(gojo.position()));
                    Vec3 hitPos = sukuna.getBoundingBox().getCenter();
                    sendFx(level, FX_HEAVY_SHOCKWAVE, gojo.getId(), hitPos, launchDir, 2.2f, 12, 0L);
                    applyVelocity(level, sukuna, launchDir.scale(1.85).add(0, 0.42, 0));
                    hurtVisual(level, sukuna, 14f);
                    level.playSound(null, hitPos.x, hitPos.y, hitPos.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.6f, 1.15f);
                } else if (sub == 18) {
                    // 五条悟瞬移/光轨高速追上被击飞的宿傩！
                    Vec3 flank = sukuna.position().add(horizDir(gojo.position().subtract(sukuna.position())).scale(2.2));
                    blinkWithShockwave(level, gojo, flank);
                } else if (sub == 24) {
                    // 宿傩空中反手「捌」与「解」反击逼退五条悟！
                    performCleaveCombo(level, sukuna, gojo);
                    Vec3 pushBack = horizDir(gojo.position().subtract(sukuna.position()));
                    applyVelocity(level, gojo, pushBack.scale(1.45).add(0, 0.35, 0));
                }
            }
            case 2 -> { // 小节 C：挑空滞空追击 + 空中重锤下劈砸碎地面！
                if (sub == 2) {
                    dashToward(level, sukuna, gojo.position(), 1.55, true);
                } else if (sub == 7) {
                    // 宿傩重踢挑空五条悟，两人双双跃入半空交锋！
                    sukuna.swing(InteractionHand.MAIN_HAND);
                    Vec3 upKick = horizDir(gojo.position().subtract(sukuna.position())).scale(0.55).add(0, 0.92, 0);
                    applyVelocity(level, gojo, upKick);
                    applyVelocity(level, sukuna, upKick.add(0, 0.08, 0));
                    sendFx(level, GojoFx.HIT, sukuna.getId(), gojo.getBoundingBox().getCenter(), Vec3.ZERO, 1.6f, 10, 0L);
                } else if (sub == 16) {
                    // 空中极速拼刀 + 五条悟瞬移至头顶反客为主下劈！
                    fireDismantleVolley(level, sukuna, gojo.getBoundingBox().getCenter(), 3, true);
                    gojo.swing(InteractionHand.MAIN_HAND);
                    applyVelocity(level, sukuna, new Vec3(0, -1.25, 0));
                } else if (sub == 23) {
                    // 砸地冲击波破方块！
                    sendFx(level, FX_HEAVY_SHOCKWAVE, gojo.getId(), sukuna.position(), new Vec3(0, -1, 0), 2.4f, 14, 0L);
                    sendFx(level, 173, gojo.getId(), sukuna.position(), Vec3.ZERO, 2.4f, 12, 0L);
                    ShinjukuCombatHooks.destroySphere(level, gojo, sukuna.position(), 2.2, 22);
                    level.playSound(null, sukuna.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.1f, 0.7f);
                }
            }
            case 3 -> { // 小节 D：后空翻拉开射程 → 远程术式对轰（解飞刃网 vs 点按茈/苍）！
                if (sub == 1) {
                    retreatFrom(level, sukuna, gojo, 9.5);
                } else if (sub == 10) {
                    fireDismantleVolley(level, sukuna, gojo.getBoundingBox().getCenter(), 4, sukunaAmplified);
                } else if (sub == 18) {
                    gojo.swing(InteractionHand.MAIN_HAND);
                    launchPurpleTap(level, battleId, gojo, sukuna);
                } else if (sub == 30) {
                    dashToward(level, gojo, sukuna.position(), 1.5, true);
                    dashToward(level, sukuna, gojo.position(), 1.5, true);
                }
            }
        }
    }

    // ==================== 5. 基础工具 ====================

    public static Vec3 safeGroundPos(ServerLevel level, double x, double refY, double z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int baseY = (int) Math.round(refY);
        for (int dy = 8; dy >= -8; dy--) {
            BlockPos feet = new BlockPos(bx, baseY + dy, bz);
            if (!level.hasChunkAt(feet)) break;
            BlockState below = level.getBlockState(feet.below());
            BlockState body0 = level.getBlockState(feet);
            BlockState body1 = level.getBlockState(feet.above());
            if (!below.isAir() && !body0.blocksMotion() && !body1.blocksMotion()) {
                return new Vec3(bx + 0.5, feet.getY(), bz + 0.5);
            }
        }
        return new Vec3(x, refY, z);
    }

    public static Vec3 horizDir(Vec3 v) {
        Vec3 h = new Vec3(v.x, 0, v.z);
        return h.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : h.normalize();
    }

    public static void hurtVisual(ServerLevel level, LivingEntity target, float amount) {
        target.hurtTime = 10;
        target.hurtDuration = 10;
        float minHp = Math.max(20.0f, target.getMaxHealth() * 0.15f);
        target.setHealth(Math.max(minHp, target.getHealth() - amount));
    }

    public static void sendFx(ServerLevel level, int kind, int owner, Vec3 pos, Vec3 dir, float size, int life, long seed) {
        Network.send(level, new Network.Effect(kind, owner, pos, dir, size, life, seed));
    }
}
