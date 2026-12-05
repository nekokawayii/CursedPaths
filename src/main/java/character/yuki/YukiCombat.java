package character.yuki;

import character.CharacterSkill;
import cn.blockforge.generated.nnnnr1201forge2.CombatSafety;
import cn.blockforge.generated.nnnnr1201forge2.CombatSettings;
import cn.blockforge.generated.nnnnr1201forge2.Curse;
import cn.blockforge.generated.nnnnr1201forge2.DomainClash;
import cn.blockforge.generated.nnnnr1201forge2.MaidBridge;
import cn.blockforge.generated.nnnnr1201forge2.Network;
import cn.blockforge.generated.nnnnr1201forge2.NpcBridge;
import cn.blockforge.generated.nnnnr1201forge2.SkillDestruction;
import cn.blockforge.generated.nnnnr1201forge2.YukiBlackHole;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 九十九由基的战斗实现（重做版）。
 * <p>核心机制：
 * <ul>
 *   <li>假想质量（0~10 层，每层 +25%，最高 ×3.5）：忠实原作，<b>不再施加自身缓慢</b>；近战与长鞭命中可自动叠层，也可主动凝聚或潜行卸重。</li>
 *   <li>式神「凰轮」三形态：裂空长鞭（130° 横扫 + 鞭锋暴击）、陨星踢（高速球体弹道 + 缠缚星震联动）、重压缠缚（3.5 秒强控碾压 / 地面伏击圈）。</li>
 *   <li>高爆发与终极奥义：天崩重轰（短蓄势裂地 + 6% 最大生命真伤保底 + 概念突破）、质量坍缩黑洞（独立技能，5 秒真实引力牵引与三段撕裂）。</li>
 *   <li>领域 {@link #domain}、真伤通道 {@link #trueDamage}（漏壶极之番共用）、27 章后回血与减伤被动全部保留不变。</li>
 * </ul>
 */
public final class YukiCombat {
    /** 存档键：当前假想质量层数（0~10）。 */
    private static final String MASS_KEY = "YukiVirtualMass";
    /** 存档键：凰轮长鞭交替挥舞方向。 */
    private static final String WHIP_FLIP_KEY = "YukiWhipFlip";
    /** 假想质量层数上限（1 + 0.25 × 10 = ×3.5，与旧版强度上限完全一致）。 */
    public static final int MASS_MAX = 10;
    private static final double MASS_STEP = 0.25;

    /** 碎星拳撞墙震荡追踪：记录击退方向与附加震荡伤。 */
    private static final class WallSlam {
        final ServerLevel level;
        final UUID owner;
        final UUID target;
        final Vec3 pushDir;
        final float bonusDamage;
        final long until;

        WallSlam(ServerLevel level, UUID owner, UUID target, Vec3 pushDir, float bonusDamage, long until) {
            this.level = level;
            this.owner = owner;
            this.target = target;
            this.pushDir = pushDir;
            this.bonusDamage = bonusDamage;
            this.until = until;
        }
    }

    /** 凰轮·陨星踢真实弹道：逐刻高速推进，支持贯穿与缠缚星震联动。 */
    private static final class GarudaShot {
        final ServerLevel level;
        final UUID owner;
        Vec3 pos;
        final Vec3 dir;
        final double radius;
        final double maxDist;
        final float damage;
        final int maxTargets;
        double traveled;
        final Set<UUID> hit = new HashSet<>();

        GarudaShot(ServerLevel level, UUID owner, Vec3 start, Vec3 dir, double radius, double maxDist, float damage, int maxTargets) {
            this.level = level;
            this.owner = owner;
            this.pos = start;
            this.dir = dir;
            this.radius = radius;
            this.maxDist = maxDist;
            this.damage = damage;
            this.maxTargets = maxTargets;
        }
    }

    /** 凰轮·重压缠缚：既支持直接缠绕目标，也支持无目标时在落点布设 3.5 秒伏击圈。 */
    private static final class GarudaBind {
        final ServerLevel level;
        final UUID owner;
        UUID target;
        Vec3 anchor;
        final float tickDamage;
        final float biteDamage;
        final int maxSplash;
        final long born;
        final long until;
        long nextPulse;

        GarudaBind(ServerLevel level, UUID owner, UUID target, Vec3 anchor, float biteDamage, float tickDamage, int maxSplash, long born, long until) {
            this.level = level;
            this.owner = owner;
            this.target = target;
            this.anchor = anchor;
            this.biteDamage = biteDamage;
            this.tickDamage = tickDamage;
            this.maxSplash = maxSplash;
            this.born = born;
            this.until = until;
            this.nextPulse = born + 10;
        }
    }

    /** 天崩重轰 5 刻短蓄势任务。 */
    private static final class BreakerCharge {
        final ServerLevel level;
        final UUID owner;
        final CharacterSkill skill;
        final int rank;
        final long executeAt;

        BreakerCharge(ServerLevel level, UUID owner, CharacterSkill skill, int rank, long executeAt) {
            this.level = level;
            this.owner = owner;
            this.skill = skill;
            this.rank = rank;
            this.executeAt = executeAt;
        }
    }

    /** 质量坍缩黑洞 5 秒持续引力任务（分三段结算总伤害）。 */
    private static final class BlackHoleJob {
        final ServerLevel level;
        final UUID owner;
        final Vec3 center;
        final float totalDamage;
        final long born;
        final long until;
        boolean midDone;
        boolean endDone;

        BlackHoleJob(ServerLevel level, UUID owner, Vec3 center, float totalDamage, long born, long until) {
            this.level = level;
            this.owner = owner;
            this.center = center;
            this.totalDamage = totalDamage;
            this.born = born;
            this.until = until;
        }
    }

    private static final List<WallSlam> WALL_SLAMS = new ArrayList<>();
    private static final List<GarudaShot> SHOTS = new ArrayList<>();
    private static final Map<UUID, GarudaBind> BINDS = new HashMap<>();
    private static final List<GarudaBind> TRAPS = new ArrayList<>();
    private static final Map<UUID, BreakerCharge> BREAKERS = new HashMap<>();
    private static final List<BlackHoleJob> BLACK_HOLES = new ArrayList<>();

    private static final DustParticleOptions GOLD_DUST = new DustParticleOptions(new Vector3f(1.0f, 0.78f, 0.36f), 1.35f);
    private static final DustParticleOptions BONE_DUST = new DustParticleOptions(new Vector3f(0.96f, 0.92f, 0.82f), 1.25f);
    private static final DustParticleOptions HOLE_BLUE = new DustParticleOptions(new Vector3f(0.42f, 0.86f, 1.0f), 1.6f);
    private static final DustParticleOptions HOLE_ORANGE = new DustParticleOptions(new Vector3f(1.0f, 0.52f, 0.14f), 1.9f);

    public static int mass(Player p) {
        if (p == null) return 0;
        return Math.max(0, Math.min(MASS_MAX, Curse.data(p).getInt(MASS_KEY)));
    }

    private static void setMass(Player p, int value) {
        Curse.data(p).putInt(MASS_KEY, Math.max(0, Math.min(MASS_MAX, value)));
    }

    /** 当前假想质量伤害倍率（0 层 ×1.0，满 10 层 ×3.5）。 */
    public static double massMultiplier(Player p) {
        return 1.0 + MASS_STEP * mass(p);
    }

    private static String fmtMul(double mul) {
        return String.format(Locale.ROOT, "%.2f", mul);
    }

    private static int gainMass(ServerPlayer p, int delta, boolean notify) {
        int before = mass(p);
        int next = Math.min(MASS_MAX, before + Math.max(0, delta));
        setMass(p, next);
        if (next > 0) {
            p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 160, Math.min(2, next / 4), false, false, true));
        }
        if (notify) {
            if (next >= MASS_MAX && before >= MASS_MAX) {
                p.displayClientMessage(Component.translatableWithFallback(
                    "msg.jujutsu_kaisen_cursed_paths.yuki.mass_full",
                    "假想质量已达上限 %1$s/%2$s · 术式倍率 ×%3$s（可随时引爆质量黑洞）",
                    next, MASS_MAX, fmtMul(massMultiplier(p))), true);
            } else {
                p.displayClientMessage(Component.translatableWithFallback(
                    "msg.jujutsu_kaisen_cursed_paths.yuki.mass_stack",
                    "假想质量 %1$s/%2$s · 术式倍率 ×%3$s",
                    next, MASS_MAX, fmtMul(massMultiplier(p))), true);
            }
        }
        return next;
    }

    private static List<LivingEntity> around(ServerPlayer p, Vec3 center, double radius, boolean requireLos) {
        return p.level().getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
            e -> CombatSettings.canHit(p, e) && (!requireLos || p.hasLineOfSight(e)));
    }

    private static Vec3 aimPoint(ServerLevel level, ServerPlayer p, double maxRange, double missRange) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        Vec3 end = eye.add(look.scale(maxRange));
        var hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.MISS
            ? eye.add(look.scale(missRange))
            : hit.getLocation().subtract(look.scale(1.2));
    }

    // =========================================================================
    // 2000 · 星之怒·碎星拳
    // =========================================================================

    /** 碎星拳：踏步冲拳 + 锥形高击退 + 命中自动 +1 层假想质量 + 敌人撞墙额外 20% 碎岩震荡。 */
    public static void starFist(ServerPlayer p, CharacterSkill skill, int rank) {
        Vec3 eye = p.getEyePosition();
        Vec3 dir = p.getLookAngle().normalize();
        Vec3 horiz = new Vec3(dir.x, 0, dir.z);
        if (horiz.lengthSqr() > 1e-4) {
            horiz = horiz.normalize();
            // 轻快踏步冲拳（纯速度推进，绝不穿墙）
            p.push(horiz.x * 0.85, p.onGround() ? 0.10 : 0.02, horiz.z * 0.85);
            p.hurtMarked = true;
        }

        double range = skill.range();
        double cosHalf = Math.cos(Math.toRadians(skill.halfAngle()));
        float damage = CombatSettings.spellDamage(p, skill.damageAt(rank) * massMultiplier(p));
        int maxTargets = skill.targetsAt(rank);

        List<LivingEntity> candidates = around(p, eye.add(dir.scale(range * 0.5)), range * 0.6 + skill.radius(), true);
        candidates.sort(Comparator.comparingDouble(p::distanceToSqr));

        long now = p.level().getGameTime();
        int hitCount = 0;
        for (LivingEntity e : candidates) {
            if (hitCount >= maxTargets) break;
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            if (to.length() > range) continue;
            Vec3 toDir = to.lengthSqr() < 1e-5 ? dir : to.normalize();
            if (toDir.dot(dir) < cosHalf) continue;

            if (!CombatSettings.hurt(p, e, p.damageSources().playerAttack(p), damage)) continue;
            Vec3 kb = new Vec3(toDir.x, 0, toDir.z);
            if (kb.lengthSqr() < 1e-4) kb = dir;
            else kb = kb.normalize();
            e.push(kb.x * 2.0, 0.55, kb.z * 2.0);
            e.hurtMarked = true;
            if (e.isAlive() && skill.slowTicks() > 0) {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, skill.slowTicks(), skill.slowAmplifier(), false, false, true));
            }
            if (e.isAlive() && p.level() instanceof ServerLevel level) {
                WALL_SLAMS.add(new WallSlam(level, p.getUUID(), e.getUUID(), kb, damage * 0.20f, now + 6));
            }
            hitCount++;
        }

        if (hitCount > 0) {
            gainMass(p, 1, true);
        }

        if (p.level() instanceof ServerLevel level) {
            Vec3 fxPos = eye.add(dir.scale(1.6));
            Network.send(level, new Network.Effect(YukiFx.PUNCH, p.getId(), fxPos, dir, (float) range, 14, 0));
            for (int i = 1; i <= 7; i++) {
                Vec3 at = eye.add(dir.scale(range * i / 7.0));
                level.sendParticles(GOLD_DUST, at.x, at.y, at.z, 3, 0.25, 0.25, 0.25, 0.02);
            }
            level.sendParticles(ParticleTypes.CRIT, eye.x + dir.x * 3.0, eye.y + dir.y * 3.0, eye.z + dir.z * 3.0, 12, 0.45, 0.45, 0.45, 0.12);
            level.playSound(null, p.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.95f, 0.72f);
            level.playSound(null, p.blockPosition(), SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.55f, 0.55f);
        }
    }

    // =========================================================================
    // 2005 · 凰轮·裂空长鞭
    // =========================================================================

    /** 凰轮长鞭：130° 大弧度骨节长鞭横扫；外圈 7–11 格鞭锋甜点触发 1.25 倍暴击与迟滞，命中 +1 层假想质量。 */
    public static void garudaWhip(ServerPlayer p, CharacterSkill skill, int rank) {
        Vec3 eye = p.getEyePosition();
        Vec3 dir = p.getLookAngle().normalize();
        Vec3 horiz = new Vec3(dir.x, 0, dir.z);
        if (horiz.lengthSqr() < 1e-4) horiz = new Vec3(0, 0, 1);
        else horiz = horiz.normalize();
        boolean flip = Curse.data(p).getBoolean(WHIP_FLIP_KEY);
        Curse.data(p).putBoolean(WHIP_FLIP_KEY, !flip);

        // 挥鞭切向：右→左 或 左→右
        Vec3 right = new Vec3(-horiz.z, 0, horiz.x);
        Vec3 sweepTangent = flip ? right : right.scale(-1);

        double range = skill.range();
        double cosHalf = Math.cos(Math.toRadians(skill.halfAngle()));
        float baseDamage = CombatSettings.spellDamage(p, skill.damageAt(rank) * massMultiplier(p));
        int maxTargets = skill.targetsAt(rank);

        List<LivingEntity> candidates = around(p, p.getBoundingBox().getCenter(), range + 1.5, true);
        candidates.sort(Comparator.comparingDouble(p::distanceToSqr));

        int hitCount = 0;
        int tipHits = 0;
        for (LivingEntity e : candidates) {
            if (hitCount >= maxTargets) break;
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist > range || Math.abs(to.y) > 4.0) continue;
            Vec3 toHoriz = new Vec3(to.x, 0, to.z);
            if (toHoriz.lengthSqr() > 1e-4 && toHoriz.normalize().dot(horiz) < cosHalf) continue;

            boolean sweetSpot = dist >= 7.0;
            float dmg = sweetSpot ? baseDamage * 1.25f : baseDamage;
            if (!CombatSettings.hurt(p, e, p.damageSources().playerAttack(p), dmg)) continue;

            Vec3 fling = sweepTangent.scale(1.15).add(horiz.scale(0.55));
            e.push(fling.x, sweetSpot ? 0.48 : 0.30, fling.z);
            e.hurtMarked = true;
            if (e.isAlive() && sweetSpot) {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, skill.slowTicks(), skill.slowAmplifier(), false, false, true));
                tipHits++;
            }
            hitCount++;
        }

        if (hitCount > 0) {
            gainMass(p, 1, true);
        }

        if (p.level() instanceof ServerLevel level) {
            Vec3 origin = eye.add(0, -0.25, 0);
            Network.send(level, new Network.Effect(YukiFx.WHIP, p.getId(), origin, horiz, (float) range, 14, flip ? 1 : 0));
            double halfRad = Math.toRadians(skill.halfAngle());
            for (int i = 0; i <= 14; i++) {
                double a = (flip ? -1 : 1) * (-halfRad + 2 * halfRad * i / 14.0);
                Vec3 ray = horiz.scale(Math.cos(a)).add(right.scale(Math.sin(a)));
                Vec3 tip = origin.add(ray.scale(range * 0.92));
                level.sendParticles(BONE_DUST, tip.x, tip.y, tip.z, 2, 0.12, 0.12, 0.12, 0.01);
                if (i % 2 == 0) {
                    level.sendParticles(GOLD_DUST, origin.x + ray.x * range * 0.65, origin.y, origin.z + ray.z * range * 0.65, 1, 0.1, 0.1, 0.1, 0.01);
                }
            }
            level.playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.35f, 0.72f);
            level.playSound(null, p.blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 0.85f, tipHits > 0 ? 1.15f : 0.75f);
        }
    }

    // =========================================================================
    // 2001 · 凰轮·陨星踢
    // =========================================================================

    /** 陨星踢：将凰轮蜷缩成高密度球体高速抽射，沿真实弹道贯穿 22 格；命中缠缚目标引爆星震。 */
    public static void garudaKick(ServerPlayer p, CharacterSkill skill, int rank) {
        if (!(p.level() instanceof ServerLevel level)) return;
        Vec3 dir = p.getLookAngle().normalize();
        Vec3 start = p.getEyePosition().add(dir.scale(1.1));
        float damage = CombatSettings.spellDamage(p, skill.damageAt(rank) * massMultiplier(p));

        GarudaShot shot = new GarudaShot(level, p.getUUID(), start, dir, skill.radius(), skill.range(), damage, skill.targetsAt(rank));
        level.playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.3f, 0.65f);
        level.playSound(null, p.blockPosition(), SoundEvents.PHANTOM_SWOOP, SoundSource.PLAYERS, 1.4f, 0.75f);
        level.playSound(null, p.blockPosition(), SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 0.55f, 1.35f);

        // 首刻立即推进一段，近身手感零延迟
        if (stepShot(shot, p)) {
            SHOTS.add(shot);
        }
    }

    private static boolean stepShot(GarudaShot shot, ServerPlayer owner) {
        double step = 3.2;
        double remaining = shot.maxDist - shot.traveled;
        if (remaining <= 0.05) return false;
        double advance = Math.min(step, remaining);
        Vec3 next = shot.pos.add(shot.dir.scale(advance));

        var blockHit = shot.level.clip(new ClipContext(shot.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        boolean stoppedByWall = blockHit.getType() != HitResult.Type.MISS;
        if (stoppedByWall) {
            next = blockHit.getLocation();
        }

        // 沿段搜敌并结算贯穿
        AABB segBox = new AABB(shot.pos, next).inflate(shot.radius + 0.8);
        List<LivingEntity> candidates = shot.level.getEntitiesOfClass(LivingEntity.class, segBox,
            e -> !shot.hit.contains(e.getUUID()) && CombatSettings.canHit(owner, e));
        candidates.sort(Comparator.comparingDouble(e -> e.getBoundingBox().getCenter().distanceToSqr(shot.pos)));

        for (LivingEntity e : candidates) {
            if (shot.hit.size() >= shot.maxTargets) break;
            if (distToSegment(e.getBoundingBox().getCenter(), shot.pos, next) > shot.radius + e.getBbWidth() * 0.5) continue;
            shot.hit.add(e.getUUID());

            boolean combo = BINDS.remove(e.getUUID()) != null;
            float hitDamage = combo ? shot.damage * 1.25f : shot.damage;
            CombatSettings.hurt(owner, e, owner.damageSources().playerAttack(owner), hitDamage);
            e.push(shot.dir.x * 1.85, 0.45 + Math.max(0, shot.dir.y * 0.5), shot.dir.z * 1.85);
            e.hurtMarked = true;

            if (combo) {
                triggerGarudaCombo(shot.level, owner, e.getUUID(), e.getBoundingBox().getCenter(), shot.damage * 0.25f);
            }
        }

        // 破坏方块遵循统一开关与保护区
        SkillDestruction.sphere(owner, next, 1.8);

        // 客户端 3D 球体凰轮 + 音爆环
        Network.send(shot.level, new Network.Effect(YukiFx.KICK_BALL, owner.getId(), next, shot.dir, 1.2f, 6, 0));
        shot.level.sendParticles(BONE_DUST, next.x, next.y, next.z, 5, 0.25, 0.25, 0.25, 0.02);
        shot.level.sendParticles(GOLD_DUST, next.x, next.y, next.z, 6, 0.35, 0.35, 0.35, 0.03);

        shot.traveled += shot.pos.distanceTo(next);
        shot.pos = next;
        if (stoppedByWall) {
            shot.level.sendParticles(ParticleTypes.EXPLOSION, next.x, next.y, next.z, 2, 0.3, 0.3, 0.3, 0.0);
            shot.level.playSound(null, BlockPos.containing(next), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.9f, 0.85f);
            return false;
        }
        return shot.traveled < shot.maxDist;
    }

    /** 凰轮联动：陨星踢命中缠缚目标，主目标吃 1.25 倍直击，周边 4.5 格引爆 25% 星震波。 */
    private static void triggerGarudaCombo(ServerLevel level, ServerPlayer owner, UUID primaryId, Vec3 center, float shockDamage) {
        for (LivingEntity t : around(owner, center, 4.5, false)) {
            if (!t.getUUID().equals(primaryId)) {
                t.invulnerableTime = 0;
                CombatSettings.hurt(owner, t, owner.damageSources().indirectMagic(owner, owner), shockDamage);
            }
            Vec3 away = t.getBoundingBox().getCenter().subtract(center);
            Vec3 push = away.lengthSqr() < 1e-4 ? new Vec3(0, 1, 0) : away.normalize();
            t.push(push.x * 1.2, 0.5, push.z * 1.2);
            t.hurtMarked = true;
        }
        Network.send(level, new Network.Effect(YukiFx.KICK_BALL, owner.getId(), center, Vec3.ZERO, 4.5f, 16, 1));
        level.sendParticles(ParticleTypes.FLASH, center.x, center.y, center.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 20, 0.8, 0.6, 0.8, 0.22);
        level.sendParticles(GOLD_DUST, center.x, center.y, center.z, 24, 1.1, 0.7, 1.1, 0.06);
        level.playSound(null, BlockPos.containing(center), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.35f, 0.58f);
        owner.displayClientMessage(Component.translatableWithFallback(
            "msg.jujutsu_kaisen_cursed_paths.yuki.garuda_combo",
            "凰轮联动 · 星震爆发！"), true);
    }

    // =========================================================================
    // 2006 · 凰轮·重压缠缚
    // =========================================================================

    /** 凰轮缠缚：锁定 16 格内敌对目标持续 3.5 秒重压碾压；无目标则在落点布设重力伏击圈。 */
    public static void garudaBind(ServerPlayer p, CharacterSkill skill, int rank) {
        if (!(p.level() instanceof ServerLevel level)) return;
        Vec3 eye = p.getEyePosition();
        Vec3 dir = p.getLookAngle().normalize();
        double range = skill.range();
        Vec3 aim = aimPoint(level, p, range, range * 0.75);

        LivingEntity locked = findBindTarget(p, eye, dir, range, aim);
        double mult = massMultiplier(p);
        float biteDamage = CombatSettings.spellDamage(p, (12.0 + 3.0 * Math.max(0, rank)) * mult);
        float tickDamage = CombatSettings.spellDamage(p, (3.0 + 0.7 * Math.max(0, rank)) * mult);
        long now = level.getGameTime();
        long until = now + 70; // 3.5 秒 = 70 刻（含 7 次碾压）

        if (locked != null) {
            GarudaBind bind = new GarudaBind(level, p.getUUID(), locked.getUUID(), locked.position(), biteDamage, tickDamage, skill.targetsAt(rank), now, until);
            BINDS.put(locked.getUUID(), bind);
            applyBindSnap(bind, p, locked);
            p.displayClientMessage(Component.translatableWithFallback(
                "msg.jujutsu_kaisen_cursed_paths.yuki.bind_hit",
                "凰轮·重压缠缚 · 锁定 %1$s（3.5 秒）",
                locked.getDisplayName()), true);
        } else {
            // 前方无敌人时在准星落点布设 3.5 秒重力伏击圈，敌人靠近即刻扑咬缠缚
            Vec3 ground = findGround(level, aim);
            GarudaBind trap = new GarudaBind(level, p.getUUID(), null, ground, biteDamage, tickDamage, skill.targetsAt(rank), now, until);
            TRAPS.add(trap);
            Network.send(level, new Network.Effect(YukiFx.BIND_COIL, p.getId(), ground, Vec3.ZERO, 3.0f, 70, 0));
            level.sendParticles(BONE_DUST, ground.x, ground.y + 0.3, ground.z, 18, 1.2, 0.2, 1.2, 0.02);
            level.playSound(null, BlockPos.containing(ground), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.2f, 0.65f);
            p.displayClientMessage(Component.translatableWithFallback(
                "msg.jujutsu_kaisen_cursed_paths.yuki.bind_trap",
                "凰轮·重压缠缚 · 已在落点布设重力伏击圈（3.5 秒）"), true);
        }
    }

    private static LivingEntity findBindTarget(ServerPlayer p, Vec3 eye, Vec3 dir, double range, Vec3 aim) {
        Vec3 end = eye.add(dir.scale(range));
        AABB box = new AABB(eye, end).inflate(3.5);
        List<LivingEntity> list = p.level().getEntitiesOfClass(LivingEntity.class, box,
            e -> CombatSettings.canHit(p, e) && p.hasLineOfSight(e));
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity e : list) {
            Vec3 c = e.getBoundingBox().getCenter();
            double lateral = distToSegment(c, eye, end);
            if (lateral > 3.0) continue;
            double score = lateral * 2.5 + c.distanceTo(eye) * 0.15;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        if (best != null) return best;
        // 兜底：准星落点 4 格内最近敌对目标
        List<LivingEntity> nearAim = around(p, aim, 4.0, false);
        nearAim.sort(Comparator.comparingDouble(e -> e.position().distanceToSqr(aim)));
        return nearAim.isEmpty() ? null : nearAim.get(0);
    }

    private static void applyBindSnap(GarudaBind bind, ServerPlayer owner, LivingEntity target) {
        CombatSettings.hurt(owner, target, owner.damageSources().playerAttack(owner), bind.biteDamage);
        pinTarget(target);
        Network.send(bind.level, new Network.Effect(YukiFx.BIND_COIL, owner.getId(), target.position(), Vec3.ZERO,
            Math.max(1.2f, target.getBbWidth() * 1.35f), (int) Math.max(10, bind.until - bind.level.getGameTime()), target.getId()));
        bind.level.sendParticles(BONE_DUST, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 18, 0.5, 0.5, 0.5, 0.03);
        bind.level.playSound(null, target.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.3f, 0.55f);
        bind.level.playSound(null, target.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.7f, 0.65f);
    }

    private static void pinTarget(LivingEntity target) {
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 25, 4, false, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 25, 0, false, false, true));
        Vec3 v = target.getDeltaMovement();
        target.setDeltaMovement(v.x * 0.15, Math.min(v.y, -0.35), v.z * 0.15);
        target.hurtMarked = true;
    }

    // =========================================================================
    // 2002 · 星之怒·假想质量
    // =========================================================================

    /** 假想质量：普通释放 +2 层（上限 10 层 ×3.5，绝不自减速）；潜行释放瞬间卸重并震退贴身敌人。 */
    public static void virtualMass(ServerPlayer p, CharacterSkill skill, int rank) {
        if (p.isShiftKeyDown()) {
            setMass(p, 0);
            p.removeEffect(MobEffects.DAMAGE_BOOST);
            // 潜行卸重：向外震退 4.5 格贴身敌人
            for (LivingEntity e : around(p, p.position(), 4.5, false)) {
                Vec3 away = e.position().subtract(p.position());
                Vec3 push = away.lengthSqr() < 1e-4 ? p.getLookAngle() : away.normalize();
                e.push(push.x * 1.4, 0.35, push.z * 1.4);
                e.hurtMarked = true;
            }
            p.displayClientMessage(Component.translatableWithFallback(
                "msg.jujutsu_kaisen_cursed_paths.yuki.mass_clear",
                "假想质量解除 · 斥浪震退并恢复常态"), true);
            if (p.level() instanceof ServerLevel level) {
                Network.send(level, new Network.Effect(YukiFx.MASS_AURA, p.getId(), p.position().add(0, 1.0, 0), Vec3.ZERO, 4.5f, 16, 1));
                level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 1.0, p.getZ(), 26, 0.7, 0.5, 0.7, 0.08);
                level.playSound(null, p.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 1.0f, 1.3f);
                level.playSound(null, p.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.7f, 1.15f);
            }
            return;
        }

        int next = gainMass(p, 2, true);
        // 忠实原作：假想质量不拖累自身行动，反以轻身概念短时提速 2 秒
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 40, 0, false, false, true));
        // 4 格重力斥浪：轻微震退贴身敌对目标
        for (LivingEntity e : around(p, p.position(), 4.0, false)) {
            Vec3 away = e.position().subtract(p.position());
            Vec3 push = away.lengthSqr() < 1e-4 ? p.getLookAngle() : away.normalize();
            e.push(push.x * 1.0, 0.25, push.z * 1.0);
            e.hurtMarked = true;
        }
        if (p.level() instanceof ServerLevel level) {
            Network.send(level, new Network.Effect(YukiFx.MASS_AURA, p.getId(), p.position().add(0, 1.0, 0), Vec3.ZERO, (float) next, 24, 0));
            level.sendParticles(GOLD_DUST, p.getX(), p.getY() + 1.0, p.getZ(), 20 + next * 3, 0.65, 0.7, 0.65, 0.04);
            level.playSound(null, p.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.85f, 0.65f + next * 0.04f);
            level.playSound(null, p.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.70f, 0.52f + next * 0.045f);
        }
    }

    // =========================================================================
    // 2003 · 星之怒·天崩重轰
    // =========================================================================

    /** 天崩重轰：5 刻短蓄势后全力挥拳，锥形 + 10 格裂地冲击波，无视防御、保底 6% 最大生命真伤并击碎抗性。 */
    public static void heavenBreaker(ServerPlayer p, CharacterSkill skill, int rank) {
        if (!(p.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        BREAKERS.put(p.getUUID(), new BreakerCharge(level, p.getUUID(), skill, rank, now + 5));
        Vec3 fist = p.getEyePosition().add(p.getLookAngle().scale(1.1));
        Network.send(level, new Network.Effect(YukiFx.BREAKER_CHARGE, p.getId(), fist, p.getLookAngle(), 1.6f, 6, 0));
        level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 1.05f, 1.45f);
        p.displayClientMessage(Component.translatableWithFallback(
            "msg.jujutsu_kaisen_cursed_paths.yuki.breaker_charge",
            "天崩重轰 · 假想质量聚力！"), true);
    }

    private static void executeHeavenBreaker(ServerLevel level, ServerPlayer p, CharacterSkill skill, int rank) {
        Vec3 eye = p.getEyePosition();
        Vec3 dir = p.getLookAngle().normalize();
        Vec3 horiz = new Vec3(dir.x, 0, dir.z);
        if (horiz.lengthSqr() > 1e-4) {
            horiz = horiz.normalize();
            p.push(horiz.x * 0.70, p.onGround() ? 0.10 : 0.02, horiz.z * 0.70);
            p.hurtMarked = true;
        }

        double coneRange = skill.range();
        double waveRange = 10.0;
        double cosHalf = Math.cos(Math.toRadians(skill.halfAngle()));
        Vec3 waveEnd = eye.add(dir.scale(waveRange));
        float base = CombatSettings.spellDamage(p, skill.damageAt(rank) * massMultiplier(p));
        int maxTargets = skill.targetsAt(rank);

        List<LivingEntity> candidates = around(p, eye.add(dir.scale(waveRange * 0.5)), waveRange * 0.65 + skill.radius(), false);
        candidates.sort(Comparator.comparingDouble(p::distanceToSqr));

        int hitCount = 0;
        for (LivingEntity e : candidates) {
            if (hitCount >= maxTargets) break;
            Vec3 center = e.getBoundingBox().getCenter();
            Vec3 to = center.subtract(eye);
            boolean inCone = to.length() <= coneRange && (to.lengthSqr() < 1e-4 || to.normalize().dot(dir) >= cosHalf);
            boolean inWave = distToSegment(center, eye, waveEnd) <= 2.4 + e.getBbWidth() * 0.5;
            if (!inCone && !inWave) continue;

            // 概念突破：驱散抗性提升与伤害吸收
            e.removeEffect(MobEffects.DAMAGE_RESISTANCE);
            e.removeEffect(MobEffects.ABSORPTION);

            // 保底 6% 目标最大生命真实伤害（保持原有重击强度下限）
            float floor = e.getMaxHealth() * 0.06f;
            float before = e.getHealth();
            if (!CombatSettings.hurt(p, e, p.damageSources().indirectMagic(p, p), Math.max(base, floor))) continue;
            float lost = before - e.getHealth();
            if (e.isAlive() && lost < floor) {
                trueDamage(p, e, floor - lost);
            }
            if (e.isAlive()) {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, skill.slowTicks(), skill.slowAmplifier(), false, false, true));
                e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, skill.slowTicks(), 0, false, false, true));
            }
            Vec3 kbDir = to.lengthSqr() < 1e-4 ? dir : to.normalize();
            e.push(kbDir.x * 2.8, 0.95, kbDir.z * 2.8);
            e.hurtMarked = true;
            hitCount++;
        }

        // 沿 10 格冲击波触发统一破方块
        SkillDestruction.sphere(p, eye.add(dir.scale(5.5)), 3.2);
        Network.send(level, new Network.Effect(YukiFx.BREAKER_BLAST, p.getId(), eye.add(dir.scale(1.4)), dir, (float) waveRange, 18, 0));
        level.sendParticles(ParticleTypes.FLASH, eye.x + dir.x * 3.5, eye.y + dir.y * 3.5, eye.z + dir.z * 3.5, 1, 0, 0, 0, 0);
        for (int i = 1; i <= 14; i++) {
            Vec3 at = eye.add(dir.scale(waveRange * i / 14.0));
            level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 3, 0.45, 0.35, 0.45, 0.14);
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 4, 0.55, 0.4, 0.55, 0.18);
            level.sendParticles(GOLD_DUST, at.x, at.y - 0.3, at.z, 5, 0.5, 0.3, 0.5, 0.04);
        }
        level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.35f, 0.65f);
        level.playSound(null, p.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.6f, 0.42f);
        p.displayClientMessage(Component.translatableWithFallback(
            "msg.jujutsu_kaisen_cursed_paths.yuki.breaker_hit",
            "天崩重轰 · 命中 %1$s 个目标",
            hitCount), true);
    }

    // =========================================================================
    // 2007 · 终极奥义·质量坍缩黑洞
    // =========================================================================

    /**
     * 质量坍缩黑洞：独立终极技。
     * <ul>
     *   <li>消耗当前全部 n（0~10）层假想质量：倍率 2.0 + 0.15n（满层 ×3.5），非致死自伤 45% + 4.5%n（满层 90%）；</li>
     *   <li>在准星落点开启 5 秒真实世界空间黑洞（{@link YukiBlackHole}），24 格持续向黑洞中心强力吸扯，分三段结算总伤；</li>
     *   <li>NPC 生命 ≥ 35% 时自动跳过并退还咒力与冷却，防止满血自残。</li>
     * </ul>
     */
    public static void blackHole(ServerPlayer p, CharacterSkill skill, int rank) {
        if (!(p.level() instanceof ServerLevel level)) return;
        // NPC 仅在生命低于 35% 的绝境时动用同归于尽黑洞
        if (NpcBridge.isNpcActor(p) && p.getHealth() >= p.getMaxHealth() * 0.35f) {
            Curse.add(p, skill.cost());
            Curse.data(p).remove("CharacterSkillCooldown_" + skill.id());
            return;
        }

        int stacks = mass(p);
        setMass(p, 0);
        double multiplier = 2.0 + 0.15 * stacks;
        double selfFraction = 0.45 + 0.045 * stacks;
        int selfPct = (int) Math.round(selfFraction * 100.0);

        float selfDamage = (float) Math.max(0.0, Math.min(p.getMaxHealth() * selfFraction, p.getHealth() - 1.0));
        if (selfDamage > 0f) {
            p.hurt(p.damageSources().magic(), selfDamage);
        }

        Vec3 center = aimPoint(level, p, 24.0, 12.0);
        YukiBlackHole.open(level, p, center, YukiBlackHole.RADIUS, YukiBlackHole.LIFETIME);
        SkillDestruction.sphere(p, center, 4.0);

        float totalDamage = CombatSettings.spellDamage(p, skill.damageAt(rank) * multiplier);
        long now = level.getGameTime();
        BlackHoleJob job = new BlackHoleJob(level, p.getUUID(), center, totalDamage, now, now + YukiBlackHole.LIFETIME);
        BLACK_HOLES.add(job);

        // 首段爆发（50% 总伤）+ 初始引力牵引
        pulseBlackHole(job, p, 0.50f, false);
        emitBlackHoleFallbackParticles(level, center);
        level.playSound(null, BlockPos.containing(center), SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 2.0f, 0.4f);
        p.displayClientMessage(Component.translatableWithFallback(
            "msg.jujutsu_kaisen_cursed_paths.yuki.black_hole_cast",
            "质量坍缩黑洞展开（消耗 %1$s 层 · 倍率 ×%2$s · 自身承受 %3$s%% 生命反噬）",
            stacks, fmtMul(multiplier), selfPct), false);
    }

    private static void pulseBlackHole(BlackHoleJob job, ServerPlayer owner, float damageFraction, boolean finalBurst) {
        float dmg = damageFraction > 0f ? job.totalDamage * damageFraction : 0f;
        for (LivingEntity e : around(owner, job.center, 24.0, false)) {
            Vec3 pull = job.center.subtract(e.getBoundingBox().getCenter());
            double dist = Math.max(0.6, pull.length());
            double strength = Math.min(2.6, 8.5 / (dist + 1.4));
            Vec3 v = pull.normalize().scale(strength);
            e.push(v.x, Math.min(0.45, v.y * 0.45 + 0.08), v.z);
            e.hurtMarked = true;
            if (dmg > 0f) {
                CombatSettings.hurt(owner, e, owner.damageSources().indirectMagic(owner, owner), dmg);
            }
        }
        Network.send(job.level, new Network.Effect(YukiFx.HOLE_PULSE, owner.getId(), job.center, Vec3.ZERO,
            finalBurst ? 10.0f : 7.5f, finalBurst ? 18 : 10, finalBurst ? 1 : 0));
    }

    private static void emitBlackHoleFallbackParticles(ServerLevel level, Vec3 center) {
        for (int i = 0; i < 120; i++) {
            double a = i * Math.PI / 15.0;
            double t = i / 120.0;
            double r = 0.9 + 4.4 * t;
            var type = (t < 0.45 || i % 4 == 0) ? HOLE_BLUE : HOLE_ORANGE;
            level.sendParticles(type,
                center.x + Math.cos(a) * r, center.y + Math.sin(a * 0.5) * 0.12, center.z + Math.sin(a) * r,
                1, 0, 0, 0, 0);
        }
        level.sendParticles(ParticleTypes.SQUID_INK, center.x, center.y, center.z, 18, 0.35, 0.12, 0.35, 0.01);
    }

    // =========================================================================
    // 2004 · 领域展开·星轨坠亡（原样保留）
    // =========================================================================

    /** 领域展开·星轨坠亡（逻辑完全交由 YukiDomain，不做改动）。 */
    public static void domain(ServerPlayer p, CharacterSkill skill, int rank) {
        YukiDomain.open(p);
    }

    // =========================================================================
    // 服务端每刻维护（撞墙震荡 / 陨星踢弹道 / 凰轮缠缚 / 天崩蓄势 / 持续黑洞）
    // =========================================================================

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent e) {
        if (e.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        tickWallSlams();
        tickShots();
        tickBindsAndTraps();
        tickBreakers();
        tickBlackHoles();
    }

    private static void tickWallSlams() {
        if (WALL_SLAMS.isEmpty()) return;
        for (Iterator<WallSlam> it = WALL_SLAMS.iterator(); it.hasNext(); ) {
            WallSlam slam = it.next();
            long now = slam.level.getGameTime();
            if (now > slam.until) { it.remove(); continue; }
            ServerPlayer owner = MaidBridge.find(slam.level, slam.owner);
            if (owner == null || !(slam.level.getEntity(slam.target) instanceof LivingEntity target) || !target.isAlive()) {
                it.remove();
                continue;
            }
            Vec3 center = target.getBoundingBox().getCenter();
            var wallHit = slam.level.clip(new ClipContext(center, center.add(slam.pushDir.scale(0.95)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
            if (target.horizontalCollision || wallHit.getType() != HitResult.Type.MISS) {
                target.invulnerableTime = 0;
                CombatSettings.hurt(owner, target, owner.damageSources().playerAttack(owner), slam.bonusDamage);
                Network.send(slam.level, new Network.Effect(YukiFx.PUNCH, owner.getId(), center, slam.pushDir.scale(-1), 2.8f, 12, 1));
                slam.level.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z, 2, 0.3, 0.3, 0.3, 0);
                slam.level.sendParticles(GOLD_DUST, center.x, center.y, center.z, 14, 0.45, 0.45, 0.45, 0.06);
                slam.level.playSound(null, target.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.9f, 0.5f);
                it.remove();
            }
        }
    }

    private static void tickShots() {
        if (SHOTS.isEmpty()) return;
        for (Iterator<GarudaShot> it = SHOTS.iterator(); it.hasNext(); ) {
            GarudaShot shot = it.next();
            ServerPlayer owner = MaidBridge.find(shot.level, shot.owner);
            if (owner == null || !owner.isAlive() || !stepShot(shot, owner)) {
                it.remove();
            }
        }
    }

    private static void tickBindsAndTraps() {
        if (!BINDS.isEmpty()) {
            for (Iterator<Map.Entry<UUID, GarudaBind>> it = BINDS.entrySet().iterator(); it.hasNext(); ) {
                GarudaBind bind = it.next().getValue();
                long now = bind.level.getGameTime();
                ServerPlayer owner = MaidBridge.find(bind.level, bind.owner);
                if (now >= bind.until || owner == null || !owner.isAlive()
                    || !(bind.level.getEntity(bind.target) instanceof LivingEntity target) || !target.isAlive()) {
                    it.remove();
                    continue;
                }
                pinTarget(target);
                if (now >= bind.nextPulse) {
                    bind.nextPulse = now + 10;
                    CombatSettings.hurt(owner, target, owner.damageSources().playerAttack(owner), bind.tickDamage);
                    // 周边 3 格重力波及（最多 maxSplash - 1 名额外目标）
                    int splash = 0;
                    for (LivingEntity other : around(owner, target.position(), 3.0, false)) {
                        if (other.getUUID().equals(target.getUUID())) continue;
                        if (++splash >= bind.maxSplash) break;
                        CombatSettings.hurt(owner, other, owner.damageSources().indirectMagic(owner, owner), bind.tickDamage * 0.55f);
                        other.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 2, false, false, true));
                    }
                    bind.level.sendParticles(GOLD_DUST, target.getX(), target.getY() + 0.4, target.getZ(), 10, 0.5, 0.25, 0.5, 0.02);
                    bind.level.playSound(null, target.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.45f, 0.55f);
                }
            }
        }

        if (!TRAPS.isEmpty()) {
            for (Iterator<GarudaBind> it = TRAPS.iterator(); it.hasNext(); ) {
                GarudaBind trap = it.next();
                long now = trap.level.getGameTime();
                ServerPlayer owner = MaidBridge.find(trap.level, trap.owner);
                if (now >= trap.until || owner == null || !owner.isAlive()) {
                    it.remove();
                    continue;
                }
                List<LivingEntity> caught = around(owner, trap.anchor, 3.2, false);
                if (!caught.isEmpty()) {
                    caught.sort(Comparator.comparingDouble(e -> e.position().distanceToSqr(trap.anchor)));
                    LivingEntity victim = caught.get(0);
                    GarudaBind active = new GarudaBind(trap.level, trap.owner, victim.getUUID(), victim.position(),
                        trap.biteDamage, trap.tickDamage, trap.maxSplash, now, now + 70);
                    BINDS.put(victim.getUUID(), active);
                    applyBindSnap(active, owner, victim);
                    it.remove();
                } else if (now % 10 == 0) {
                    trap.level.sendParticles(BONE_DUST, trap.anchor.x, trap.anchor.y + 0.15, trap.anchor.z, 6, 1.3, 0.08, 1.3, 0.01);
                }
            }
        }
    }

    private static void tickBreakers() {
        if (BREAKERS.isEmpty()) return;
        for (Iterator<Map.Entry<UUID, BreakerCharge>> it = BREAKERS.entrySet().iterator(); it.hasNext(); ) {
            BreakerCharge charge = it.next().getValue();
            long now = charge.level.getGameTime();
            if (now < charge.executeAt) continue;
            it.remove();
            ServerPlayer owner = MaidBridge.find(charge.level, charge.owner);
            if (owner != null && owner.isAlive()) {
                executeHeavenBreaker(charge.level, owner, charge.skill, charge.rank);
            }
        }
    }

    private static void tickBlackHoles() {
        if (BLACK_HOLES.isEmpty()) return;
        for (Iterator<BlackHoleJob> it = BLACK_HOLES.iterator(); it.hasNext(); ) {
            BlackHoleJob job = it.next();
            long now = job.level.getGameTime();
            ServerPlayer owner = MaidBridge.find(job.level, job.owner);
            if (now >= job.until || owner == null) {
                it.remove();
                continue;
            }
            long age = now - job.born;
            if (!job.midDone && age >= 40) {
                job.midDone = true;
                pulseBlackHole(job, owner, 0.25f, false);
                job.level.playSound(null, BlockPos.containing(job.center), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.1f, 0.42f);
            } else if (!job.endDone && age >= 80) {
                job.endDone = true;
                pulseBlackHole(job, owner, 0.25f, true);
                SkillDestruction.sphere(owner, job.center, 4.0);
                job.level.playSound(null, BlockPos.containing(job.center), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.8f, 0.35f);
            } else if (age > 0 && age % 5 == 0) {
                pulseBlackHole(job, owner, 0f, false);
                job.level.sendParticles(HOLE_BLUE, job.center.x, job.center.y, job.center.z, 8, 2.2, 0.4, 2.2, 0.02);
            }
        }
    }

    /** 停服/换存档清理运行态队列。 */
    public static void reset() {
        WALL_SLAMS.clear();
        SHOTS.clear();
        BINDS.clear();
        TRAPS.clear();
        BREAKERS.clear();
        BLACK_HOLES.clear();
    }

    // =========================================================================
    // 几何辅助
    // =========================================================================

    private static double distToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        if (len2 < 1e-6) return p.distanceTo(a);
        double t = Math.max(0.0, Math.min(1.0, p.subtract(a).dot(ab) / len2));
        return p.distanceTo(a.add(ab.scale(t)));
    }

    private static Vec3 findGround(ServerLevel level, Vec3 at) {
        Vec3 down = at.add(0, -8.0, 0);
        var hit = level.clip(new ClipContext(at.add(0, 1.0, 0), down, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        return hit.getType() == HitResult.Type.MISS ? at : hit.getLocation();
    }

    // =========================================================================
    // 保留的公共真伤通道与九十九被动（与漏壶 / 个人线成长 / NPC 保持 100% 兼容）
    // =========================================================================

    /**
     * 真伤：无视限伤、护甲、减伤、伤害事件。
     * <p>净土守护者这类 BOSS 在 setHealth 里用 private 的 internalHealth 开关做兜底，
     * 普通写血会被夹到 HitCap；这里用反射临时把开关打开再写，写完整回原值。
     * <p>同时供 {@code JogoCombat} 极之番·陨调用，严禁改动方法签名。
     */
    public static void trueDamage(ServerPlayer p, LivingEntity e, double amount) {
        if (e == null || amount <= 0 || !CombatSafety.canAffect(p, e)
            || DomainClash.active(p) || DomainClash.active(e)) return;
        float want = (float) Math.max(0.0, e.getHealth() - amount);
        try {
            var field = findField(e.getClass(), "internalHealth");
            if (field != null) {
                field.setAccessible(true);
                boolean previous = field.getBoolean(e);
                field.setBoolean(e, true);
                try {
                    e.setHealth(want);
                } finally {
                    field.setBoolean(e, previous);
                }
            } else {
                e.setHealth(want);
            }
        } catch (ReflectiveOperationException ex) {
            e.setHealth(want);
        }
        e.hurtMarked = true;
        if (e.getHealth() <= 0f) e.die(p.damageSources().magic());
    }

    private static java.lang.reflect.Field findField(Class<?> type, String name) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                return c.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    /** 回血：27 章以后按章节数提供每秒生命恢复（上限最大生命的 3%）。 */
    public static float regenPerSecond(ServerPlayer p) {
        int rank = character.CharacterService.rank(p);
        float raw = 1f + Math.max(0, rank - 27) * 0.5f;
        return Math.min(raw, p.getMaxHealth() * 0.03f);
    }

    /** 每秒结算一次生命恢复（仅九十九由基）；同时清理旧存档残留的缓慢标记并在有假想质量时释放微弱星屑。 */
    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void onPlayerTick(net.minecraftforge.event.TickEvent.PlayerTickEvent e) {
        if (e.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        if (!(e.player instanceof ServerPlayer p) || p.level().isClientSide) return;
        if (p.tickCount % 20 != 0) return;
        var def = character.CharacterService.selected(p);
        if (def == null || !"yuki".equals(def.id())) return;

        int stacks = mass(p);
        if (stacks > 0 && p.level() instanceof ServerLevel level) {
            level.sendParticles(GOLD_DUST, p.getX(), p.getY() + 0.9, p.getZ(), Math.min(8, 2 + stacks / 2), 0.45, 0.55, 0.45, 0.01);
        }

        if (p.getHealth() <= 0 || p.getHealth() >= p.getMaxHealth()) return;
        p.heal(regenPerSecond(p));
    }

    /** 27 章以后每多一章 +1% 减伤，上限 30%。 */
    public static double resist(ServerPlayer p) {
        if (!"yuki".equals(character.CharacterService.selected(p) == null ? ""
            : character.CharacterService.selected(p).id())) return 0;
        int rank = character.CharacterService.rank(p);
        return Math.min(0.30, Math.max(0, rank - 27) * 0.01);
    }

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void onHurt(net.minecraftforge.event.entity.living.LivingHurtEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        double cut = resist(p);
        if (cut <= 0) return;
        e.setAmount((float) (e.getAmount() * (1 - cut)));
    }

    private YukiCombat() {}
}
