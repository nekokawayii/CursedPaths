package character.megumi;

import character.domain.DomainSealManager;
import cn.blockforge.generated.nnnnr1201forge2.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;

import java.util.*;

/**
 * 伏黑惠 · 领域展开「嵌合暗翳庭」。
 *
 * <p>接入 {@link DomainSealManager}（3.6 秒结印 + 大字字幕 + 领域对拼兼容）。
 * 展开半径 22 格、持续 20 秒（400 刻）的漆黑液态影海：
 * <ul>
 *   <li>伏黑惠本人获影渊庇护（速度 II + 抗性 II）且所有十影主动技能冷却减半；</li>
 *   <li>域内敌人深陷漆黑影沼（缓慢 III + 黑暗 + 持续影蚀伤害）；</li>
 *   <li>每 2 秒自动从影海中破浪唤出虚影式神突袭（影爪裂击 / 苍雷轰落 / 影刺冲天），气势磅礴。</li>
 * </ul></p>
 */
public final class MegumiDomain {
    public static final float RADIUS = 22.0f;
    public static final int DURATION_TICKS = 400; // 20 秒

    private static final class ActiveGarden {
        final ServerPlayer owner;
        final ServerLevel level;
        final Vec3 center;
        final long startTick;
        final long endTick;

        ActiveGarden(ServerPlayer owner, ServerLevel level, Vec3 center, long startTick) {
            this.owner = owner;
            this.level = level;
            this.center = center;
            this.startTick = startTick;
            this.endTick = startTick + DURATION_TICKS;
        }
    }

    private static final Map<UUID, ActiveGarden> GARDENS = new HashMap<>();

    private MegumiDomain() {}

    public static boolean active(ServerPlayer p) {
        return p != null && GARDENS.containsKey(p.getUUID());
    }

    /** 领域展开入口：已展开则主动收起，未展开则启动 3.6 秒通用领域结印。 */
    public static void cast(ServerPlayer p) {
        if (p == null) return;
        if (active(p)) {
            close(p, "主动解除嵌合暗翳庭");
            return;
        }
        DomainSealManager.start(p, MegumiSkills.DOMAIN, DomainSealManager.CODE_MEGUMI, () -> open(p));
    }

    private static void open(ServerPlayer p) {
        if (!p.isAlive() || p.isRemoved()) return;
        ServerLevel level = p.serverLevel();
        Vec3 center = p.position();
        long now = level.getGameTime();
        ActiveGarden g = new ActiveGarden(p, level, center, now);
        GARDENS.put(p.getUUID(), g);
        DomainClash.opened(p, center, RADIUS);

        // 首次展开 60 刻巨型液态影海 + 暗影脊柱穹顶（ticks>=50 触发强震与深渊轰鸣）
        MegumiFx.send(level, MegumiFx.DOMAIN_GARDEN, center, center, RADIUS, 60);
        // 开场环绕影柱齐发
        for (int i = 0; i < 6; i++) {
            double ang = i * Math.PI / 3.0;
            Vec3 pillar = center.add(Math.cos(ang) * 7.5, 0, Math.sin(ang) * 7.5);
            MegumiFx.send(level, MegumiFx.INK_POOL, pillar, pillar, 2.4f, 36);
        }
        p.displayClientMessage(Component.literal("领域展开 · 嵌合暗翳庭（十影冷却减半 · 持续 20 秒）"), true);
    }

    public static void close(ServerPlayer p, String reason) {
        if (p == null) return;
        ActiveGarden removed = GARDENS.remove(p.getUUID());
        if (removed == null) return;
        DomainClash.closed(p);
        if (reason != null && !reason.isBlank()) {
            p.displayClientMessage(Component.literal(reason), true);
        }
    }

    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || GARDENS.isEmpty()) return;
        Iterator<Map.Entry<UUID, ActiveGarden>> it = GARDENS.entrySet().iterator();
        while (it.hasNext()) {
            ActiveGarden g = it.next().getValue();
            ServerPlayer p = g.owner;
            long now = g.level.getGameTime();
            if (!p.isAlive() || p.isRemoved() || p.serverLevel() != g.level || now >= g.endTick) {
                it.remove();
                DomainClash.closed(p);
                if (p.isAlive() && now >= g.endTick) {
                    p.displayClientMessage(Component.literal("嵌合暗翳庭已收起"), true);
                }
                continue;
            }

            long age = now - g.startTick;
            // 每 25 刻续发 38 刻影海心跳（ticks < 50 避免重复震屏）
            if (age > 0 && age % 25 == 0) {
                MegumiFx.send(g.level, MegumiFx.DOMAIN_GARDEN, g.center, g.center, RADIUS, 38);
            }

            // 域内伏黑惠庇护
            if (age % 20 == 0 && p.position().distanceToSqr(g.center) <= RADIUS * RADIUS) {
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 45, 1, false, false));
                p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 45, 1, false, false));
            }

            // 若在领域对拼中暂缓必中
            if (DomainClash.active(p)) continue;

            // 域内敌人陷入影沼（每 10 刻判定一次）
            if (age % 10 == 0) {
                List<LivingEntity> victims = g.level.getEntitiesOfClass(
                    LivingEntity.class,
                    new AABB(g.center, g.center).inflate(RADIUS),
                    t -> CombatSettings.canHit(p, t) && t.position().distanceToSqr(g.center) <= RADIUS * RADIUS
                );
                for (LivingEntity v : victims) {
                    v.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 2));
                    v.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 35, 0));
                    if (age % 20 == 0) {
                        MegumiCombat.hurtShadow(p, v, 7.0, false);
                    }
                }

                // 每 40 刻（2 秒）：影海自动幻化虚影式神轮番猛攻（玉犬破甲影爪 / 鵺天雷 / 大蛇影刺）
                if (age % 40 == 0 && !victims.isEmpty()) {
                    int wave = (int) ((age / 40) % 3);
                    int struck = 0;
                    for (LivingEntity v : victims) {
                        if (struck >= 4) break;
                        Vec3 at = v.position();
                        if (wave == 0) {
                            MegumiFx.send(g.level, MegumiFx.DOG_CLAW, at.add(0, 1.5, 0), at.add(0, 0.8, 0), 3.2f, 18);
                            MegumiCombat.hurtShadow(p, v, 14.0, true);
                        } else if (wave == 1) {
                            MegumiFx.send(g.level, MegumiFx.NUE_LIGHTNING, at.add(0, 16.0, 0), at, 0.34f, 16);
                            MegumiCombat.hurtShadow(p, v, 15.0, false);
                        } else {
                            MegumiFx.send(g.level, MegumiFx.SERPENT_ERUPT, at, at.add(0, 7.0, 0), 3.5f, 24);
                            MegumiCombat.hurtShadow(p, v, 13.0, false);
                            v.push(0, 0.55, 0);
                            v.hurtMarked = true;
                        }
                        struck++;
                    }
                }
            }
        }
    }

    public static void reset() {
        GARDENS.clear();
    }
}
