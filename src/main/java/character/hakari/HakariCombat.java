package character.hakari;

import cn.blockforge.generated.nnnnr1201forge2.*;
import character.CharacterService;
import character.CharacterSkill;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;

/**
 * 秤金次 · 坐杀博徒（r371 大改，用户逐条规格）。
 *
 * <p>**抽奖**：攻击命中一次拨动老虎机一格（粗粝打击被动），幸运硬币期间翻倍；
 * 每满 10 格掷一次骰子（1/8 中奖），满 **30 格必定中奖**。
 *
 * <p>**中奖 4 分 11 秒（5020 刻）**：无限咒力、每秒回 20% 最大生命、平A与技能冷却 -90%、
 * 领域冷却清零、伤害 ×2、逆转反击（致死保护并回血，不重置中奖持续时间）。
 */
public final class HakariCombat {
    public static final int JACKPOT_TICKS = 5020;            // 4 分 11 秒
    public static final int LUCK_MAX = 30;                   // 打满 30 次必中
    public static final int ROLL_EVERY = 10;                 // 每 10 格掷一次
    public static final double ROLL_CHANCE = 1.0 / 8.0;      // 单次掷骰中奖率
    public static final double HEAL_PER_SECOND = 0.20;       // 中奖每秒回 20% 最大生命
    public static final double JACKPOT_DAMAGE = 2.0;         // 中奖伤害 ×2
    public static final double JACKPOT_COOLDOWN = 0.10;      // 冷却 ×0.1（-90%）
    public static final int COIN_TICKS = 100;                // 幸运硬币 5 秒
    public static final int COIN_TOSS_TICKS = 18;
    public static final int DOOR_FALL_TICKS = 8;
    public static final int LOVE_TRAIN_WARMUP_TICKS = 8;
    public static final int LOVE_TRAIN_TRAVEL_TICKS = 19;
    public static final int GUARD_TICKS = 60;                // 车门格挡 3 秒
    public static final int BLEED_TICKS = 40;                // 撕裂（流血）
    private static final int CHEAT_TICKS = 100;
    private static final double CHEAT_SPEED_BONUS = 0.2;
    private static final UUID PASSIVE_SPEED_ID = UUID.fromString("7a1c5f10-1111-4a2b-9c00-0000aaaabbbb");
    private static final UUID CHEAT_SPEED_ID = UUID.fromString("7a1c5f10-1111-4a2b-9c00-0000aaaabbbc");

    static final String K_LUCK = "HakariLuck", K_ROLLED = "HakariRolled", K_JACKPOT = "HakariJackpotUntil",
        K_TRAIN_USED = "HakariTrainUsed", K_COIN = "HakariCoinUntil", K_GUARD = "HakariGuardUntil",
        K_CHEAT = "HakariCheatUntil", K_GLOW = "HakariGlowTarget", K_SPEED = "HakariSpeedUntil";
    private static final String K_COIN_START = "HakariCoinStart", K_GUARD_ANCHOR = "HakariGuardAnchor";

    private record Strike(ServerPlayer caster, ServerLevel level, long due, CharacterSkill skill,
                          Vec3 origin, Vec3 direction, Vec3 impact, float damage) {}
    private record LoveWave(ServerPlayer caster, ServerLevel level, long launch, Vec3 origin, Vec3 end,
                            Vec3 direction, float damage, Set<UUID> hit) {}
    private static final List<Strike> STRIKES = new ArrayList<>();
    private static final List<LoveWave> LOVE_WAVES = new ArrayList<>();
    private static final Set<MaidBridge.Actor> MAIDS = new HashSet<>();
    private static final Set<ServerPlayer> GUARD_COUNTERS = new HashSet<>();

    public static long now(ServerPlayer p) { return p.level().getGameTime(); }

    public static boolean jackpot(ServerPlayer p) {
        return p != null && Curse.data(p).getLong(K_JACKPOT) > now(p);
    }

    private static int luck(ServerPlayer p) { return Curse.data(p).getInt(K_LUCK); }

    // ── 抽奖 ────────────────────────────────────────────
    /** 拨动老虎机 amount 格（幸运硬币期间翻倍），满 10 格掷骰、满 30 格必中。 */
    public static void roll(ServerPlayer p, int amount) {
        if (!CharacterService.hakari(p) || amount <= 0 || jackpot(p)) return;
        trackMaid(p);
        CompoundTag data = Curse.data(p);
        long n = now(p);
        boolean coin = data.getLong(K_COIN_START) <= n && data.getLong(K_COIN) > n;
        int gain = amount * (coin ? 2 : 1);
        int value = Math.min(LUCK_MAX, data.getInt(K_LUCK) + gain);
        data.putInt(K_LUCK, value);
        int rolled = data.getInt(K_ROLLED);
        boolean win = value >= LUCK_MAX;
        while (!win && value - rolled >= ROLL_EVERY) {
            rolled += ROLL_EVERY;
            if (p.level().random.nextDouble() < ROLL_CHANCE) win = true;
        }
        data.putInt(K_ROLLED, rolled);
        broadcastSlot(p, value);
        if (win) startJackpot(p);
    }

    /** 把"当前幸运值/滚动"发给领域内所有人（敌方屏幕也会出现老虎机）。 */
    private static void broadcastSlot(ServerPlayer p, int value) {
        if (!(p.level() instanceof ServerLevel level)) return;
        Network.send(level, new Network.Effect(HakariFx.SLOT, p.getId(), p.position(), Vec3.ZERO, value, 30, 0));
    }

    public static void startJackpot(ServerPlayer p) {
        trackMaid(p);
        CompoundTag data = Curse.data(p);
        long n = now(p);
        data.putLong(K_JACKPOT, n + JACKPOT_TICKS);
        HakariDomain.close(p,"中奖后结界解除");
        data.putInt(K_LUCK, 0);
        data.putInt(K_ROLLED, 0);
        data.putBoolean(K_TRAIN_USED, false);
        data.remove("CharacterSkillCooldown_" + HakariSkills.DOMAIN);   // 术式熔断解除
        fx(p, HakariFx.JACKPOT, MaidBridge.body(p).position(), Vec3.ZERO, 1f, JACKPOT_TICKS);
        p.displayClientMessage(Component.literal("中奖！坐杀博徒 · 4 分 11 秒").withStyle(ChatFormatting.GOLD), false);
        p.sendSystemMessage(Component.literal("老虎机摇出三个一样的图案：无限咒力、每秒回 20% 生命、冷却 -90%")
            .withStyle(ChatFormatting.GOLD));
        heal(p, 1.0);
    }

    public static void endJackpot(ServerPlayer p) {
        Curse.data(p).remove(K_JACKPOT);
        fx(p, HakariFx.JACKPOT_END, MaidBridge.body(p).position(), Vec3.ZERO, 0f, 0);
        p.displayClientMessage(Component.literal("中奖结束 · 再来一局").withStyle(ChatFormatting.GRAY), false);
    }

    private static void heal(ServerPlayer p, double fraction) {
        LivingEntity body = MaidBridge.body(p);
        body.setHealth((float) Math.min(body.getMaxHealth(), body.getHealth() + body.getMaxHealth() * fraction));
    }

    // ── 每刻维护 ────────────────────────────────────────
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase == TickEvent.Phase.END && e.player instanceof ServerPlayer p && !(p instanceof MaidBridge.Actor))
            tickCaster(p);
    }

    private static void tickCaster(ServerPlayer p) {
        if (!CharacterService.hakari(p)) {
            clearSpeed(p, PASSIVE_SPEED_ID);
            clearSpeed(p, CHEAT_SPEED_ID);
            return;
        }
        CompoundTag data = Curse.data(p);
        long n = now(p);
        long until = data.getLong(K_JACKPOT);
        if (until != 0) {
            if (n >= until) endJackpot(p);
            else {
                Curse.addRaw(p, 4000);                              // 无限咒力
                if (n % 20 == 0) heal(p, HEAL_PER_SECOND);          // 自动反转术式
                int remaining = (int) (until - n);
                if (remaining < JACKPOT_TICKS && remaining % 20 == 0)
                    fx(p, HakariFx.JACKPOT_SYNC, MaidBridge.body(p).position(), Vec3.ZERO,
                        (float) remaining / JACKPOT_TICKS, remaining);
            }
        } else if (n % 20 == 0) {
            // 赌徒的嗅觉：未中奖时移速 +20%，并高亮 20 格内血量最低的敌人
            speed(p, PASSIVE_SPEED_ID, "赌徒的嗅觉", 0.2);
            highlight(p);
        }
        long speedUntil = data.getLong(K_SPEED);
        if (speedUntil > n) speed(p, CHEAT_SPEED_ID, "出老千", CHEAT_SPEED_BONUS);
        else if (speedUntil != 0) {
            clearSpeed(p, CHEAT_SPEED_ID);
            data.remove(K_SPEED);
        }
    }

    private static void speed(ServerPlayer p, UUID id, String name, double bonus) {
        var attribute = MaidBridge.body(p).getAttribute(Attributes.MOVEMENT_SPEED);
        if (attribute == null) return;
        double amount = attribute.getBaseValue() * bonus;
        var existing = attribute.getModifier(id);
        if (existing != null && existing.getAmount() == amount) return;
        attribute.removeModifier(id);
        attribute.addTransientModifier(new AttributeModifier(id, name, amount, AttributeModifier.Operation.ADDITION));
    }

    private static void clearSpeed(ServerPlayer p, UUID id) {
        var attribute = MaidBridge.body(p).getAttribute(Attributes.MOVEMENT_SPEED);
        if (attribute != null) attribute.removeModifier(id);
    }

    private static void highlight(ServerPlayer p) {
        LivingEntity best = null;
        double health = Double.MAX_VALUE;
        for (LivingEntity living : p.serverLevel().getEntitiesOfClass(LivingEntity.class,
                new AABB(p.position(), p.position()).inflate(20),
                t -> t != p && t.isAlive() && CombatSettings.canHit(p, t))) {
            if (living.getHealth() < health) { health = living.getHealth(); best = living; }
        }
        CompoundTag data = Curse.data(p);
        int previous = data.getInt(K_GLOW);
        if (previous != 0 && (best == null || previous != best.getId())
            && p.serverLevel().getEntity(previous) instanceof LivingEntity old) old.setGlowingTag(false);
        if (best != null) { best.setGlowingTag(true); data.putInt(K_GLOW, best.getId()); }
    }

    // ── 受击/命中钩子 ────────────────────────────────────
    @SubscribeEvent public static void hurt(LivingHurtEvent e) {
        if (e.isCanceled() || e.getEntity().level().isClientSide || e.getAmount() <= 0) return;
        LivingEntity target = e.getEntity();
        ServerPlayer attackerCaster = CombatSettings.caster(e.getSource());
        ServerPlayer defender = hakariDefender(target);
        var source = e.getSource().getEntity();
        if (source == null) source = e.getSource().getDirectEntity();

        // 车门固定在开门时的位置和方向；伤害仍按守门者正面来袭结算。
        if (defender != null && Curse.data(defender).getLong(K_GUARD) > now(defender)
                && source instanceof LivingEntity attacker) {
            CompoundTag anchor = Curse.data(defender).getCompound(K_GUARD_ANCHOR);
            String dimension = anchor.getString("dim");
            if (dimension.isEmpty() || dimension.equals(defender.level().dimension().location().toString())) {
                Vec3 dir = dimension.isEmpty() ? horizontalLook(defender) : new Vec3(anchor.getDouble("dx"), 0, anchor.getDouble("dz"));
                Vec3 to = attacker.position().subtract(target.position()).multiply(1, 0, 1).normalize();
                if (dir.dot(to) > 0.25) {
                    e.setCanceled(true);
                    roll(defender, 2);
                    Vec3 point = dimension.isEmpty() ? target.position() : new Vec3(anchor.getDouble("x"), anchor.getDouble("y"), anchor.getDouble("z"));
                    fx(defender, HakariFx.BLOCK, point, dir, 1f, 16);
                    if (!GUARD_COUNTERS.contains(attackerCaster) && CombatSettings.canHit(defender, attacker)) {
                        if (attacker instanceof Mob mob) NaoyaStun.stun(mob, 30);
                        GUARD_COUNTERS.add(defender);
                        try {
                            CombatSettings.hurt(defender, attacker, defender.damageSources().playerAttack(defender), 14);
                        } finally {
                            GUARD_COUNTERS.remove(defender);
                        }
                    }
                    return;
                }
            }
        }
        // 粗粝打击：在原命中加成，不递归触发同一个受伤事件。
        if (attackerCaster != null && CharacterService.hakari(attackerCaster)
                && CombatSettings.canHit(attackerCaster, target)) {
            e.setAmount(e.getAmount() * 1.5f);
            target.addEffect(new MobEffectInstance(MobEffects.WITHER, BLEED_TICKS, 0, false, false));
            roll(attackerCaster, 1);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void confirmedDamage(LivingDamageEvent e) {
        LivingEntity target = e.getEntity();
        if (e.isCanceled() || e.getAmount() <= 0 || target.level().isClientSide) return;
        ServerPlayer defender = hakariDefender(target);
        // 盔甲、药水、吸收已结算；单独播 777，不重置中奖倒计时。
        if (defender != null && jackpot(defender) && e.getAmount() >= target.getHealth()) {
            e.setCanceled(true);
            heal(defender, 1.0);
            fx(defender, HakariFx.REVERSAL, target.position(), defender.getLookAngle(), 1f, 32);
            defender.displayClientMessage(Component.literal("逆转反击！").withStyle(ChatFormatting.GREEN), false);
            return;
        }
        ServerPlayer attacker = CombatSettings.caster(e.getSource());
        if (attacker != null && CharacterService.hakari(attacker) && jackpot(attacker) && CombatSettings.canHit(attacker, target))
            fx(attacker, HakariFx.ENDLESS_HIT, MaidBridge.body(attacker).position(), attacker.getLookAngle(), 1f, 20);
    }

    private static ServerPlayer hakariDefender(LivingEntity target) {
        ServerPlayer p = target instanceof ServerPlayer player ? player : NpcBridge.existing(target);
        if (p == null) p = MaidBridge.caster(target);
        return p != null && CharacterService.hakari(p) ? p : null;
    }

    /** 极简眩晕（只锁 AI，30 刻后由服务端恢复）。 */
    private static final class NaoyaStun {
        static void stun(Mob mob, int ticks) {
            character.npc.NpcControl.stun(mob, "hakari_guard", ticks);
        }
    }
    // ── 技能 ────────────────────────────────────────────
    public static void cast(ServerPlayer p, CharacterSkill skill) {
        if (!CharacterService.hakari(p) || !p.isAlive()) return;
        trackMaid(p);
        switch (skill.id()) {
            case HakariSkills.DOOR_SMASH -> doorSmash(p, skill);
            case HakariSkills.DOOR_GUARD -> doorGuard(p);
            case HakariSkills.TRAIN_RUSH -> trainRush(p, skill);
            case HakariSkills.STEEL_BALLS -> steelBalls(p, skill);
            case HakariSkills.LUCKY_COIN -> luckyCoin(p);
            case HakariSkills.CHEAT -> cheat(p);
            case HakariSkills.DOMAIN -> HakariDomain.toggle(p);
            case HakariSkills.LOVE_TRAIN -> loveTrain(p, skill);
            case HakariSkills.ENDLESS -> p.displayClientMessage(
                Component.literal(jackpot(p) ? "无限咒力平推：生效中" : "中奖后才生效").withStyle(ChatFormatting.GOLD), true);
            case HakariSkills.REVERSAL -> p.displayClientMessage(
                Component.literal(jackpot(p) ? "逆转反击：待机中" : "中奖后才生效").withStyle(ChatFormatting.GREEN), true);
            default -> { }
        }
    }

    private static void doorSmash(ServerPlayer p, CharacterSkill skill) {
        LivingEntity body = MaidBridge.body(p);
        Vec3 origin = body.position(), dir = horizontalLook(p);
        Vec3 at = origin.add(dir.scale(skill.range() * 0.6));
        var ground = p.serverLevel().clip(new ClipContext(at.add(0, 1, 0), at.add(0, -3, 0),
            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body));
        if (ground.getType() == HitResult.Type.BLOCK) at = ground.getLocation();
        fx(p, HakariFx.DOOR, at, dir, 2.4f, 26);
        STRIKES.add(new Strike(p, p.serverLevel(), now(p) + DOOR_FALL_TICKS, skill, origin, dir, at, damage(p, skill.damage())));
    }

    private static void landDoor(Strike strike) {
        ServerPlayer p = strike.caster();
        Vec3 center = strike.impact().add(0, MaidBridge.body(p).getEyeHeight(), 0);
        for (LivingEntity target : around(p, center, strike.skill().radius() + 1.5)) {
            CombatSettings.hurt(p, target, p.damageSources().playerAttack(p), strike.damage());
            Vec3 push = target.position().subtract(strike.origin()).multiply(1, 0, 1).normalize().scale(2.2);
            target.setDeltaMovement(target.getDeltaMovement().add(push.x, 0.55, push.z));
            target.hurtMarked = true;
        }
        roll(p, 2);
    }

    private static void doorGuard(ServerPlayer p) {
        CompoundTag data = Curse.data(p), anchor = new CompoundTag();
        Vec3 point = MaidBridge.body(p).position(), dir = horizontalLook(p);
        anchor.putString("dim", p.level().dimension().location().toString());
        anchor.putDouble("x", point.x);
        anchor.putDouble("y", point.y);
        anchor.putDouble("z", point.z);
        anchor.putDouble("dx", dir.x);
        anchor.putDouble("dz", dir.z);
        data.put(K_GUARD_ANCHOR, anchor);
        data.putLong(K_GUARD, now(p) + GUARD_TICKS);
        fx(p, HakariFx.BLOCK, point, dir, 1.6f, GUARD_TICKS);
        p.displayClientMessage(Component.literal("车门格挡 · 3 秒").withStyle(ChatFormatting.GRAY), true);
    }

    private static void trainRush(ServerPlayer p, CharacterSkill skill) {
        LivingEntity body = MaidBridge.body(p);
        Vec3 dir = horizontalLook(p), from = body.position(), at = from;
        ServerLevel level = p.serverLevel();
        for (double d = 0.25; d <= skill.range(); d += 0.25) {
            Vec3 next = from.add(dir.scale(d));
            if (!level.noCollision(body, body.getBoundingBox().move(next.subtract(from)))) break;
            at = next;
        }
        if (!at.equals(from)) {
            p.teleportTo(at.x, at.y, at.z);
            body.hurtMarked = true;
            body.fallDistance = 0;
        }
        Vec3 end = body.position();
        double distance = Math.max(0, end.subtract(from).dot(dir));
        fx(p, HakariFx.TRAIN, from, dir, (float) distance, 16);
        if (distance > 0) {
            for (LivingEntity target : alongPath(p, from, from.add(dir.scale(distance)), dir, 3)) {
                Vec3 center = target.getBoundingBox().getCenter();
                float before = vitality(target);
                if (!CombatSettings.hurt(p, target, p.damageSources().playerAttack(p), damage(p, skill.damage()))) continue;
                if (vitality(target) < before) fx(p, HakariFx.TRAIN_HIT, center, dir, 1f, 18);
                Vec3 push = dir.scale(2.4);
                target.setDeltaMovement(target.getDeltaMovement().add(push.x, 0.5, push.z));
                target.hurtMarked = true;
            }
        }
        roll(p, 2);
    }

    private static void steelBalls(ServerPlayer p, CharacterSkill skill) {
        Vec3 eye = MaidBridge.body(p).getEyePosition(), dir = p.getLookAngle();
        fx(p, HakariFx.SPARK, eye, dir, (float) skill.range(), 26);
        for (LivingEntity target : around(p, eye.add(dir.scale(skill.range() * 0.5)), skill.range() * 0.75)) {
            Vec3 center = target.getBoundingBox().getCenter(), to = center.subtract(eye);
            if (to.length() > skill.range() + 2) continue;
            if (to.normalize().dot(dir) < Math.cos(Math.toRadians(60))) continue;
            float before = vitality(target);
            if (CombatSettings.hurt(p, target, p.damageSources().playerAttack(p), damage(p, skill.damage() * 0.6))
                    && vitality(target) < before)
                fx(p, HakariFx.BALL_HIT, center, to.normalize(), 1f, 16);
            if (p.level().random.nextDouble() < 0.5) roll(p, 1);
        }
    }

    private static void luckyCoin(ServerPlayer p) {
        long start = now(p) + COIN_TOSS_TICKS;
        CompoundTag data = Curse.data(p);
        data.putLong(K_COIN_START, start);
        data.putLong(K_COIN, start + COIN_TICKS);
        fx(p, HakariFx.COIN, MaidBridge.body(p).position(), Vec3.ZERO, 1f, COIN_TOSS_TICKS + COIN_TICKS);
        p.displayClientMessage(Component.literal("幸运硬币 · 落下后 5 秒内拨动翻倍").withStyle(ChatFormatting.GOLD), true);
    }

    private static void cheat(ServerPlayer p) {
        CompoundTag data = Curse.data(p);
        data.putInt(K_LUCK, 0);
        data.putInt(K_ROLLED, 0);
        data.putLong(K_SPEED, now(p) + CHEAT_TICKS);
        speed(p, CHEAT_SPEED_ID, "出老千", CHEAT_SPEED_BONUS);
        fx(p, HakariFx.CHEAT, MaidBridge.body(p).position(), p.getLookAngle(), 1f, CHEAT_TICKS);
        p.displayClientMessage(Component.literal("出老千：计数清空，移速提升").withStyle(ChatFormatting.RED), true);
    }

    private static void loveTrain(ServerPlayer p, CharacterSkill skill) {
        if (!jackpot(p)) { p.displayClientMessage(Component.literal("只能在中奖的 4 分 11 秒内使用").withStyle(ChatFormatting.GRAY), true); return; }
        Curse.data(p).putBoolean(K_TRAIN_USED, true);   // 只做记录，不再限制次数：中奖期间可以无限开
        Vec3 from = MaidBridge.body(p).position(), dir = horizontalLook(p), to = from.add(dir.scale(skill.range()));
        fx(p, HakariFx.LOVE_TRAIN, from, dir, (float) skill.range(), 48);
        LOVE_WAVES.add(new LoveWave(p, p.serverLevel(), now(p) + LOVE_TRAIN_WARMUP_TICKS,
            from, to, dir, damage(p, skill.damage()), new HashSet<>()));
        p.displayClientMessage(Component.literal("纯爱列车 · 全速前进").withStyle(ChatFormatting.GREEN), true);
    }

    private static void advanceLoveTrain(LoveWave wave, int age) {
        ServerPlayer p = wave.caster();
        Vec3 from = wave.origin().lerp(wave.end(), Math.max(0, age - 1) / (double) LOVE_TRAIN_TRAVEL_TICKS);
        Vec3 to = wave.origin().lerp(wave.end(), age / (double) LOVE_TRAIN_TRAVEL_TICKS);
        for (LivingEntity target : alongPath(p, from, to, wave.direction(), 4)) {
            if (!wave.hit().add(target.getUUID())) continue;
            if (!CombatSettings.hurt(p, target, p.damageSources().playerAttack(p), wave.damage())) continue;
            Vec3 push = wave.direction().scale(3.2);
            target.setDeltaMovement(target.getDeltaMovement().add(push.x, 0.9, push.z));
            target.hurtMarked = true;
        }
        SkillDestruction.immediate(p, from, to, 3);
    }

    @SubscribeEvent public static void strikeTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        for (Strike strike : List.copyOf(STRIKES)) {
            ServerPlayer p = strike.caster();
            if (!validCaster(p, strike.level())) {
                STRIKES.remove(strike);
            } else if (now(p) >= strike.due()) {
                STRIKES.remove(strike);
                landDoor(strike);
            }
        }
        for (LoveWave wave : List.copyOf(LOVE_WAVES)) {
            if (!validCaster(wave.caster(), wave.level())) {
                LOVE_WAVES.remove(wave);
                continue;
            }
            long age = wave.level().getGameTime() - wave.launch();
            if (age < 0) continue;
            if (age < LOVE_TRAIN_TRAVEL_TICKS) advanceLoveTrain(wave, (int) age);
            else {
                LOVE_WAVES.remove(wave);
                advanceLoveTrain(wave, LOVE_TRAIN_TRAVEL_TICKS);
            }
        }
        for (MaidBridge.Actor p : List.copyOf(MAIDS)) {
            if (!validCaster(p, p.serverLevel())) {
                MAIDS.remove(p);
                clearSpeed(p, PASSIVE_SPEED_ID);
                clearSpeed(p, CHEAT_SPEED_ID);
            } else tickCaster(p);
        }
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent e) {
        STRIKES.clear();
        LOVE_WAVES.clear();
        MAIDS.clear();
        GUARD_COUNTERS.clear();
    }

    // ── 工具 ────────────────────────────────────────────
    private static boolean validCaster(ServerPlayer p, ServerLevel level) {
        LivingEntity body = MaidBridge.body(p);
        return p.isAlive() && !p.isRemoved() && !p.hasDisconnected() && p.level() == level
            && body.isAlive() && !body.isRemoved() && body.level() == level && CharacterService.hakari(p);
    }

    private static void trackMaid(ServerPlayer p) {
        if (p instanceof MaidBridge.Actor maid) MAIDS.add(maid);
    }

    private static Vec3 horizontalLook(ServerPlayer p) {
        return Vec3.directionFromRotation(0, p.getYRot());
    }

    private static void fx(ServerPlayer p, int kind, Vec3 position, Vec3 direction, float size, int life) {
        var visual = new Network.Effect(kind, MaidBridge.body(p).getId(), position, direction, size, life, 0);
        var level = p.serverLevel();
        // 这些表现只描述已决定的服务端时序与坐标，不参与不义游戏锚点或无下限的特效位移。
        Network.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
            position.x, position.y, position.z, 128, level.dimension())), visual);
    }

    private static List<LivingEntity> alongPath(ServerPlayer p, Vec3 from, Vec3 to, Vec3 dir, double radius) {
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        double length = to.subtract(from).dot(dir);
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(radius), target -> {
            if (!CombatSettings.canHit(p, target)) return false;
            AABB bounds = target.getBoundingBox();
            Vec3 offset = bounds.getCenter().subtract(from);
            double halfX = bounds.getXsize() * 0.5, halfZ = bounds.getZsize() * 0.5;
            double halfAlong = Math.abs(dir.x) * halfX + Math.abs(dir.z) * halfZ;
            double halfSide = Math.abs(side.x) * halfX + Math.abs(side.z) * halfZ;
            double along = offset.dot(dir);
            return along + halfAlong >= 0 && along - halfAlong <= length
                && Math.abs(offset.dot(side)) <= radius + halfSide;
        });
    }

    private static float vitality(LivingEntity target) {
        return target.getHealth() + target.getAbsorptionAmount();
    }

    private static List<LivingEntity> around(ServerPlayer p, Vec3 center, double radius) {
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
            t -> t != p && t.isAlive() && !t.isSpectator() && CombatSettings.canHit(p, t));
    }

    private static float damage(ServerPlayer p, double raw) {
        return (float) (raw * (jackpot(p) ? JACKPOT_DAMAGE : 1.0));
    }

    /** 中奖期间冷却 ×0.1（注册给 CharacterCasting）。 */
    public static double cooldownScale(ServerPlayer p) {
        return jackpot(p) ? JACKPOT_COOLDOWN : 1.0;
    }

    public static void testReset(ServerPlayer p) {
        CompoundTag data = Curse.data(p);
        boolean hadJackpot = data.getLong(K_JACKPOT) != 0;
        data.remove(K_LUCK);
        data.remove(K_ROLLED);
        data.remove(K_JACKPOT);
        data.remove(K_TRAIN_USED);
        data.remove(K_COIN);
        data.remove(K_COIN_START);
        data.remove(K_GUARD);
        data.remove(K_GUARD_ANCHOR);
        data.remove(K_CHEAT);
        data.remove(K_SPEED);
        data.remove(K_GLOW);
        STRIKES.removeIf(strike -> strike.caster() == p);
        LOVE_WAVES.removeIf(wave -> wave.caster() == p);
        clearSpeed(p, PASSIVE_SPEED_ID);
        clearSpeed(p, CHEAT_SPEED_ID);
        if (hadJackpot) fx(p, HakariFx.JACKPOT_END, MaidBridge.body(p).position(), Vec3.ZERO, 0f, 0);
        else Network.sendTo(p, new Network.Effect(HakariFx.JACKPOT_END, p.getId(), p.position(), Vec3.ZERO, 0f, 0, 0));
    }

    private HakariCombat() {}
}
