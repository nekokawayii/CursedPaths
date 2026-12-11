package character.megumi;

import character.CharacterSkill;
import cn.blockforge.generated.nnnnr1201forge2.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * 伏黑惠 · 十种影法术实战轮盘技能服务端实现。
 *
 * <p>全部索敌与伤害严格走 {@link CombatSettings#canHit} / {@link CombatSettings#hurt}，
 * 破方块走 {@link SkillDestruction}，并支持与在场十影式神协同联动。</p>
 */
public final class MegumiCombat {
    private static final ResourceKey<DamageType> TOTALITY_PIERCE = ResourceKey.create(
        Registries.DAMAGE_TYPE, new ResourceLocation("jujutsu_kaisen_cursed_paths", "shadow_totality")
    );

    /** 延时落雷队列（鵺·雷降风暴连续 5 道交错天雷）。 */
    private static final class PendingBolt {
        final ServerPlayer owner;
        final ServerLevel level;
        final Vec3 target;
        final double damage;
        long triggerTick;

        PendingBolt(ServerPlayer owner, ServerLevel level, Vec3 target, double damage, long triggerTick) {
            this.owner = owner;
            this.level = level;
            this.target = target;
            this.damage = damage;
            this.triggerTick = triggerTick;
        }
    }

    private static final List<PendingBolt> PENDING_BOLTS = new ArrayList<>();

    private MegumiCombat() {}

    public static void cast(ServerPlayer p, CharacterSkill skill, int rank) {
        if (p == null || skill == null) return;
        switch (skill.id()) {
            case MegumiSkills.TEN_SHADOWS -> openDirectory(p);
            case MegumiSkills.SHADOW_STEP -> shadowStep(p, rank);
            case MegumiSkills.DOG_HUNT -> dogHunt(p, rank);
            case MegumiSkills.NUE_STORM -> nueStorm(p, rank);
            case MegumiSkills.MAX_ELEPHANT_DROP -> elephantDrop(p, rank);
            case MegumiSkills.SERPENT_AMBUSH -> serpentAmbush(p, rank);
            case MegumiSkills.DOMAIN -> MegumiDomain.cast(p);
            default -> {}
        }
    }

    /** 2200 十影目录：打开十种影法术管理界面（保留完整11式神与魔虚罗操作）。 */
    public static void openDirectory(ServerPlayer p) {
        ShadowSystem.sync(p);
        TenShadows.sync(p);
        Network.sendTo(p, new Network.Effect(308, p.getId(), p.position(), Vec3.ZERO, 0f, 0, 0));
    }

    /** 2201 潜影瞬袭：化作漆黑影渊切入敌背，炸开8道影刺并指挥全部在场式神集火。 */
    private static void shadowStep(ServerPlayer p, int rank) {
        ServerLevel level = p.serverLevel();
        Vec3 from = p.position();
        LivingEntity aim = aimTarget(p, 26.0);
        Vec3 dest;
        if (aim != null && aim.distanceToSqr(p) <= 20.0 * 20.0 && CombatSettings.canHit(p, aim)) {
            Vec3 behind = aim.getLookAngle().multiply(1, 0, 1);
            if (behind.lengthSqr() < 1e-4) behind = aim.position().subtract(from).multiply(1, 0, 1);
            behind = behind.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : behind.normalize();
            dest = safeGround(level, aim.position().subtract(behind.scale(1.8)), p);
        } else {
            Vec3 eye = p.getEyePosition();
            Vec3 end = eye.add(p.getLookAngle().scale(18.0));
            var hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            Vec3 raw = hit.getType() == HitResult.Type.MISS ? end : hit.getLocation().subtract(p.getLookAngle().scale(0.8));
            dest = safeGround(level, raw, p);
        }

        p.teleportTo(dest.x, dest.y, dest.z);
        p.fallDistance = 0;
        if (aim != null) {
            Vec3 face = aim.position().subtract(dest);
            if (face.lengthSqr() > 1e-4) {
                float yaw = (float) (Math.toDegrees(Math.atan2(face.z, face.x)) - 90.0);
                p.setYRot(yaw);
            }
        }

        MegumiFx.send(level, MegumiFx.SHADOW_STEP, from, dest, 5.5f, 28);
        double dmg = 24.0 + rank * 3.0;
        LivingEntity focusTarget = aim;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(dest, dest).inflate(5.5), t -> CombatSettings.canHit(p, t))) {
            if (e.position().distanceToSqr(dest) > 5.5 * 5.5) continue;
            hurtShadow(p, e, dmg, false);
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 2));
            e.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0));
            if (focusTarget == null) focusTarget = e;
        }

        // 统帅所有在场十影式神立刻集火目标
        if (focusTarget != null && focusTarget.isAlive()) {
            p.setLastHurtMob(focusTarget);
            for (ShadowEntity s : level.getEntitiesOfClass(ShadowEntity.class, p.getBoundingBox().inflate(48), x -> x.ownedBy(p) && !x.ritual() && x.isAlive())) {
                s.setTarget(focusTarget);
            }
        }
        p.displayClientMessage(Component.literal("潜影瞬袭 · 影渊突刺！"), true);
    }

    /** 2202 玉犬·影狩突袭：三重黑金破甲影爪 + 在场玉犬瞬移至目标旁协同扑杀。 */
    private static void dogHunt(ServerPlayer p, int rank) {
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        LivingEntity aim = aimTarget(p, 26.0);
        Vec3 center = (aim != null && aim.distanceToSqr(p) <= 16.0 * 16.0)
            ? aim.getBoundingBox().getCenter()
            : eye.add(look.scale(5.5));

        MegumiFx.send(level, MegumiFx.INK_POOL, center.subtract(0, 0.8, 0), center, 2.6f, 24);
        MegumiFx.send(level, MegumiFx.DOG_CLAW, eye, center, 4.4f, 22);

        double dmg = 32.0 + rank * 4.0;
        LivingEntity primary = null;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(5.2), t -> CombatSettings.canHit(p, t))) {
            if (e.getBoundingBox().getCenter().distanceToSqr(center) > 5.2 * 5.2) continue;
            hurtShadow(p, e, dmg, true); // 玉犬浑级无视 65% 护甲撕裂！
            e.addEffect(new MobEffectInstance(MobEffects.WITHER, 80, 1));
            Vec3 knock = e.position().subtract(p.position()).multiply(1, 0, 1);
            if (knock.lengthSqr() > 1e-4) {
                knock = knock.normalize().scale(0.85);
                e.push(knock.x, 0.32, knock.z);
                e.hurtMarked = true;
            }
            if (primary == null) primary = e;
        }

        // 在场玉犬（黑/白/浑）从影中瞬移扑杀同一目标
        if (primary != null && primary.isAlive()) {
            for (ShadowEntity s : level.getEntitiesOfClass(ShadowEntity.class, p.getBoundingBox().inflate(48),
                x -> x.ownedBy(p) && !x.ritual() && x.isAlive() && (x.kind() <= TenShadowRules.TOTALITY))) {
                Vec3 hop = safeGround(level, primary.position().add((level.random.nextDouble() - 0.5) * 2.4, 0, (level.random.nextDouble() - 0.5) * 2.4), s);
                MegumiFx.send(level, MegumiFx.INK_POOL, s.position(), hop, 1.4f, 18);
                s.moveTo(hop.x, hop.y, hop.z, p.getYRot(), 0);
                s.setTarget(primary);
            }
        }
        p.displayClientMessage(Component.literal("玉犬·影狩突袭 · 破甲撕裂！"), true);
    }

    /** 2203 鵺·雷降风暴：在目标区域连续轰下5道苍白电紫立体天雷柱。 */
    private static void nueStorm(ServerPlayer p, int rank) {
        ServerLevel level = p.serverLevel();
        LivingEntity aim = aimTarget(p, 26.0);
        Vec3 center = aim != null && aim.distanceToSqr(p) <= 28.0 * 28.0
            ? aim.position()
            : aimPoint(p, 24);

        long now = level.getGameTime();
        double perBolt = (38.0 + rank * 4.5) * 0.45; // 单道雷伤，多道叠加爆发高
        // 第 1 道立刻轰落中心，后续 4 道间隔 3 刻在 10 格内索敌/环绕轰炸
        strikeLightningAt(p, level, center, perBolt * 1.15);
        List<LivingEntity> victims = level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(10.0), t -> CombatSettings.canHit(p, t));
        for (int i = 1; i <= 4; i++) {
            Vec3 pos;
            if (i - 1 < victims.size()) {
                pos = victims.get(i - 1).position();
            } else {
                double ang = i * (Math.PI * 0.5) + level.random.nextDouble() * 0.5;
                double dist = 3.5 + level.random.nextDouble() * 5.0;
                pos = center.add(Math.cos(ang) * dist, 0, Math.sin(ang) * dist);
            }
            PENDING_BOLTS.add(new PendingBolt(p, level, pos, perBolt, now + i * 3L));
        }
        p.displayClientMessage(Component.literal("鵺·雷降风暴 · 苍雷贯地！"), true);
    }

    private static void strikeLightningAt(ServerPlayer p, ServerLevel level, Vec3 at, double damage) {
        Vec3 sky = at.add((level.random.nextDouble() - 0.5) * 2.4, 22.0, (level.random.nextDouble() - 0.5) * 2.4);
        MegumiFx.send(level, MegumiFx.NUE_LIGHTNING, sky, at, 0.42f, 20);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(4.2), t -> CombatSettings.canHit(p, t))) {
            if (e.position().distanceToSqr(at) > 4.2 * 4.2) continue;
            hurtShadow(p, e, damage, false);
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 3));
            e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 80, 0));
        }
    }

    /** 2204 满象·万象重压：高空撕裂影渊降下满象虚影万钧砸地 + 11 格水瀑地震巨浪！ */
    private static void elephantDrop(ServerPlayer p, int rank) {
        ServerLevel level = p.serverLevel();
        LivingEntity aim = aimTarget(p, 26.0);
        Vec3 center = aim != null && aim.distanceToSqr(p) <= 26.0 * 26.0
            ? aim.position()
            : aimPoint(p, 22);

        MegumiFx.send(level, MegumiFx.ELEPHANT_CRASH, center, center.add(0, 12.0, 0), 11.0f, 38);
        double dmg = 48.0 + rank * 5.5;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(11.0), t -> CombatSettings.canHit(p, t))) {
            double d = e.position().distanceTo(center);
            if (d > 11.0) continue;
            double falloff = 1.0 - 0.45 * (d / 11.0);
            hurtShadow(p, e, dmg * falloff, false);
            Vec3 push = e.position().subtract(center).multiply(1, 0, 1);
            push = push.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : push.normalize();
            e.push(push.x * (1.8 - d * 0.08), 0.82, push.z * (1.8 - d * 0.08));
            e.hurtMarked = true;
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 70, 2));
        }
        // 开启破方块时掀翻浅层尘土增加万钧坠地真实感
        if (SkillDestruction.enabled(level)) {
            BlockPos mid = BlockPos.containing(center);
            int flung = 0;
            for (BlockPos bp : BlockPos.betweenClosed(mid.offset(-4, -1, -4), mid.offset(4, 1, 4))) {
                if (flung >= 20) break;
                Vec3 pos = Vec3.atCenterOf(bp);
                if (pos.distanceToSqr(center) > 16.0) continue;
                if (SkillDestruction.flingEntity(p, bp.immutable(), pos.subtract(center).add(0, 1.4, 0)) != null) flung++;
            }
        }
        p.displayClientMessage(Component.literal("满象·万象重压 · 震地水瀑！"), true);
    }

    /** 2205 大蛇·破土影缚：墨黑影潭破土冲天绞杀 + 2.5 秒禁锢与剧毒虚弱。 */
    private static void serpentAmbush(ServerPlayer p, int rank) {
        ServerLevel level = p.serverLevel();
        LivingEntity aim = aimTarget(p, 26.0);
        Vec3 center = aim != null && aim.distanceToSqr(p) <= 24.0 * 24.0
            ? aim.position()
            : aimPoint(p, 20);

        MegumiFx.send(level, MegumiFx.SERPENT_ERUPT, center, center.add(0, 11.0, 0), 7.5f, 44);
        double dmg = 34.0 + rank * 4.0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(7.5), t -> CombatSettings.canHit(p, t))) {
            if (e.position().distanceToSqr(center) > 7.5 * 7.5) continue;
            hurtShadow(p, e, dmg, false);
            e.setDeltaMovement(0, 0.95, 0);
            e.hurtMarked = true;
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 55, 6)); // 强力影缚定身感
            e.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 1));
            e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 1));
        }
        p.displayClientMessage(Component.literal("大蛇·破土影缚 · 冲天绞杀！"), true);
    }

    public static boolean hurtShadow(ServerPlayer p, LivingEntity target, double baseDamage, boolean pierceArmor) {
        if (target == null || !CombatSettings.canHit(p, target)) return false;
        float dmg = CombatSettings.spellDamage(p, (float) baseDamage);
        DamageSource source;
        if (pierceArmor) {
            dmg = net.minecraft.world.damagesource.CombatRules.getDamageAfterAbsorb(
                dmg, target.getArmorValue() * 0.35f,
                (float) target.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS) * 0.35f
            );
            source = new DamageSource(p.serverLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(TOTALITY_PIERCE), p);
        } else {
            source = p.serverLevel().damageSources().indirectMagic(p, p);
        }
        target.invulnerableTime = 0;
        try {
            AttackTypes.mark(AttackTypes.TEN_SHADOWS);
            return CombatSettings.hurt(p, target, source, dmg);
        } finally {
            AttackTypes.clear();
        }
    }

    private static LivingEntity aimTarget(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().expandTowards(look.scale(range)).inflate(2.5), t -> CombatSettings.canHit(p, t))) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double along = to.dot(look);
            if (along < 0 || along > range) continue;
            double off = to.subtract(look.scale(along)).length();
            if (off > Math.max(1.8, e.getBbWidth() + 0.9)) continue;
            double score = along + off * 4.0;
            if (score < bestScore) { bestScore = score; best = e; }
        }
        return best;
    }

    private static Vec3 aimPoint(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(range));
        var hit = p.serverLevel().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.MISS ? safeGround(p.serverLevel(), end, p) : hit.getLocation();
    }

    private static Vec3 safeGround(ServerLevel level, Vec3 target, LivingEntity entity) {
        Vec3 top = new Vec3(target.x, target.y + 3.0, target.z);
        var ground = level.clip(new ClipContext(top, top.add(0, -10.0, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
        Vec3 cand = ground.getType() == HitResult.Type.BLOCK
            ? new Vec3(target.x, ground.getLocation().y + 0.05, target.z)
            : target;
        return level.noCollision(entity, entity.getBoundingBox().move(cand.subtract(entity.position()))) ? cand : target;
    }

    public static void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent e) {
        if (e.phase != net.minecraftforge.event.TickEvent.Phase.END || PENDING_BOLTS.isEmpty()) return;
        Iterator<PendingBolt> it = PENDING_BOLTS.iterator();
        while (it.hasNext()) {
            PendingBolt b = it.next();
            if (!b.owner.isAlive() || b.owner.isRemoved() || b.owner.serverLevel() != b.level) {
                it.remove();
                continue;
            }
            if (b.level.getGameTime() >= b.triggerTick) {
                strikeLightningAt(b.owner, b.level, b.target, b.damage);
                it.remove();
            }
        }
    }

    public static void reset() {
        PENDING_BOLTS.clear();
    }
}
