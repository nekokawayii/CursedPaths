package character.sukuna;

import cn.blockforge.generated.nnnnr1201forge2.Curse;
import cn.blockforge.generated.nnnnr1201forge2.GuardianCombat;
import cn.blockforge.generated.nnnnr1201forge2.Network;
import cn.blockforge.generated.nnnnr1201forge2.ShrineRules;
import cn.blockforge.generated.nnnnr1201forge2.SkillSounds;
import cn.blockforge.generated.nnnnr1201forge2.SoulJourney;
import cn.blockforge.generated.nnnnr1201forge2.VoidJourney;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * 宿傩领域展开「伏魔御厨子」的公共/服务端演出协调器（不引用任何客户端类，专用服务端安全）。
 *
 * <p>只负责演出事件广播、分层音效编排与受击微压制反馈；**不修改任何伤害数值、消耗、冷却、半径或触发规则**。</p>
 */
public final class SukunaDomainFx {
    /** 专属网络特效号段（860–865），仅宿傩「伏魔御厨子」使用。 */
    public static final int FIRST = 860;
    public static final int SEAL_START = 860;
    public static final int SEAL_CANCEL = 861;
    public static final int DOMAIN_BURST = 862;
    public static final int DOMAIN_HIT_FOCUS = 863;
    public static final int DOMAIN_CLOSE = 864;
    public static final int SEAL_STILL_EYE = 865;
    public static final int LAST = 865;

    /** 状态标记位（通过 Network.Effect.seed 传递）。 */
    public static final long FLAG_BURNING = 1L;
    public static final long FLAG_SOUL = 1L << 1;
    public static final long FLAG_VOID = 1L << 2;
    public static final long FLAG_BLUE_VOID = 1L << 3;

    /** 每名施术者的受击音频节流（避免同刻多目标叠加爆音）。 */
    private static final Map<UUID, Long> LAST_HIT_SOUND = new HashMap<>();
    private static final Map<UUID, Long> LAST_AMBIENT_SOUND = new HashMap<>();
    private static final Map<UUID, Long> LAST_HIT_FOCUS_TICK = new HashMap<>();
    private static final Map<UUID, Integer> HIT_FOCUS_BUDGET = new HashMap<>();

    /** 领域命中声浪最小间隔（刻）：既有疾风骤雨感又不刺耳。 */
    private static final long HIT_SOUND_COOLDOWN = 4L;
    /** 领域维持期低频环境斩风间隔（刻）。 */
    private static final long AMBIENT_WIND_INTERVAL = 18L;
    /** 单刻每名施术者最多广播的聚焦斩击目标数（防止群怪卡包）。 */
    private static final int MAX_FOCUS_TARGETS_PER_TICK = 6;

    public static long styleFlags(ServerPlayer p) {
        long flags = 0L;
        if (Curse.awakened(p)) flags |= FLAG_BURNING;
        if (SoulJourney.evolved(p)) flags |= FLAG_SOUL;
        if (VoidJourney.evolved(p)) flags |= FLAG_VOID;
        if (VoidJourney.evolved(p) && GuardianCombat.awakened(p)) flags |= FLAG_BLUE_VOID;
        return flags;
    }

    private static Vec3 behindOffset(ServerPlayer p) {
        double yaw = Math.toRadians(p.getYRot());
        return new Vec3(Math.sin(yaw) * 12.0, 0.0, -Math.cos(yaw) * 12.0);
    }

    private static void send(ServerPlayer p, int kind, Vec3 pos, Vec3 dir, float size, int life, long seed) {
        Network.send(p.serverLevel(), new Network.Effect(kind, p.getId(), pos, dir, size, life, seed).fromCaster(p));
    }

    /** 阶段 1 · 结印起手（t = 0 刻）：拉满御厨子主音效至 DOMAIN_VOLUME，叠低频心跳压迫并启动客户端蓄势时间轴。 */
    public static void onSealStart(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        SkillSounds.play(p, "shrine", SkillSounds.DOMAIN_VOLUME);
        level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 2.4f, 0.56f);
        send(p, SEAL_START, p.position(), behindOffset(p), ShrineRules.DOMAIN_FREEZE_TICKS,
            ShrineRules.DOMAIN_OPEN_TICKS, styleFlags(p));
    }

    /** 结印过程逐刻推进（1..79 刻）：20/40 刻心跳递强，60 刻进入「暴风眼」临界停顿，76 刻爆发前尖啸蓄力。 */
    public static void onSealTick(ServerPlayer p, long age) {
        ServerLevel level = p.serverLevel();
        if (age == 20L) {
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 2.7f, 0.66f);
            level.playSound(null, p.blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 1.4f, 0.45f);
        } else if (age == 40L) {
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 3.0f, 0.78f);
            level.playSound(null, p.blockPosition(), SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 1.3f, 0.52f);
        } else if (age == ShrineRules.DOMAIN_FREEZE_TICKS) {
            // 第 60 刻：解冻瞬间进入 20 刻临界静默，在身后神龛落点升起血色预兆法阵
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_NEARBY_CLOSEST, SoundSource.PLAYERS, 2.8f, 0.50f);
            send(p, SEAL_STILL_EYE, p.position(), behindOffset(p),
                ShrineRules.DOMAIN_OPEN_TICKS - ShrineRules.DOMAIN_FREEZE_TICKS,
                ShrineRules.DOMAIN_OPEN_TICKS - ShrineRules.DOMAIN_FREEZE_TICKS, styleFlags(p));
        } else if (age == ShrineRules.DOMAIN_OPEN_TICKS - 4L) {
            // 爆发前 0.2 秒极短促的空间拉扯预响
            level.playSound(null, p.blockPosition(), SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 1.6f, 0.44f);
        }
    }

    /** 结印提前取消：平滑撤回客户端聚能与血雾。 */
    public static void onSealCancel(ServerPlayer p) {
        send(p, SEAL_CANCEL, p.position(), Vec3.ZERO, 0f, 1, 0L);
    }

    /** 阶段 2 · 领域成形爆点（第 80 刻）：重低音破空 + 凶神降世低鸣 + 利刃风暴初啸 + 客户端爆发包。 */
    public static void onDomainOpen(ServerPlayer p, Vec3 center, Vec3 shrineOffset, float radius, int duration) {
        ServerLevel level = p.serverLevel();
        Vec3 shrine = center.add(shrineOffset);
        // 分层爆发音效：低频震荡 + 神龛破土 + 利刃撕裂 + 空间碎裂
        level.playSound(null, center.x, center.y, center.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 3.2f, 0.50f);
        level.playSound(null, shrine.x, shrine.y, shrine.z, SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, 2.1f, 0.45f);
        SkillSounds.playAt(level, center, "cleave", 3.4f, 0.72f);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.9f, 0.46f);
        send(p, DOMAIN_BURST, center, shrineOffset, radius, duration, styleFlags(p));
    }

    /** 阶段 3 · 维持期环境斩风（每刻调用，内部节流）：保持领域持续压迫氛围。 */
    public static void onDomainTick(ServerPlayer p, Vec3 center, Vec3 shrineOffset, long age) {
        if (age < 12L) return;
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        long last = LAST_AMBIENT_SOUND.getOrDefault(p.getUUID(), Long.MIN_VALUE);
        if (now - last < AMBIENT_WIND_INTERVAL) return;
        LAST_AMBIENT_SOUND.put(p.getUUID(), now);
        float pitch = 0.40f + level.random.nextFloat() * 0.22f;
        level.playSound(null, center.x, center.y, center.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.75f, pitch);
        if (Curse.awakened(p) && age % 36L < AMBIENT_WIND_INTERVAL) {
            Vec3 shrine = center.add(shrineOffset);
            level.playSound(null, shrine.x, shrine.y, shrine.z, SoundEvents.BLAZE_AMBIENT, SoundSource.PLAYERS, 0.9f, 0.55f);
        }
    }

    /**
     * 阶段 3 · 必中斩击命中反馈（**不改任何伤害值**）：
     * 1) 节流广播聚焦 3D 乱斩特效包 {@link #DOMAIN_HIT_FOCUS}；
     * 2) 叠放变调 {@code dismantle} / {@code cleave} 与高速金属锋鸣声浪；
     * 3) 给普通体型目标施加极轻微的原地颤抖压制（绝不把目标击飞出领域，强化“被万刀钉死削碎”的打击感）。
     */
    public static void onDomainHit(ServerPlayer p, LivingEntity target, boolean red, boolean killed) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        UUID ownerId = p.getUUID();

        // ① 轻微原地受击压制顿挫（不改变伤害，不击飞大型首领或把目标推离领域）
        if (!killed && target.isAlive() && target.getBbWidth() < 3.0f) {
            Vec3 v = target.getDeltaMovement();
            double jx = (level.random.nextDouble() - 0.5) * 0.065;
            double jz = (level.random.nextDouble() - 0.5) * 0.065;
            double vy = Math.min(v.y, 0.04);
            target.setDeltaMovement(v.x * 0.76 + jx, vy, v.z * 0.76 + jz);
            target.hurtMarked = true;
        }

        // ② 节流聚焦斩击视觉包（每刻每施术者最多 6 个目标，优先保留击杀瞬间）
        long budgetTick = LAST_HIT_FOCUS_TICK.getOrDefault(ownerId, Long.MIN_VALUE);
        int used = budgetTick == now ? HIT_FOCUS_BUDGET.getOrDefault(ownerId, 0) : 0;
        if (killed || used < MAX_FOCUS_TARGETS_PER_TICK) {
            LAST_HIT_FOCUS_TICK.put(ownerId, now);
            HIT_FOCUS_BUDGET.put(ownerId, used + 1);
            Vec3 hitPos = target.getBoundingBox().getCenter();
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            double tilt = (level.random.nextDouble() - 0.5) * 1.4;
            Vec3 slashDir = new Vec3(Math.cos(ang), tilt, Math.sin(ang)).normalize();
            long packed = (target.getId() & 0xFFFFFFFFL)
                | (red ? (1L << 32) : 0L)
                | (killed ? (1L << 33) : 0L);
            send(p, DOMAIN_HIT_FOCUS, hitPos, slashDir, Math.max(1.2f, target.getBbHeight()), killed ? 14 : 10, packed);
        }

        // ③ 节流利刃连斩声浪（每 4 刻最多一次，击杀时立刻触发额外斩断重响）
        long lastSound = LAST_HIT_SOUND.getOrDefault(ownerId, Long.MIN_VALUE);
        if (killed || now - lastSound >= HIT_SOUND_COOLDOWN) {
            LAST_HIT_SOUND.put(ownerId, now);
            Vec3 at = target.getBoundingBox().getCenter();
            boolean useCleave = killed || red || level.random.nextBoolean();
            String soundId = useCleave ? "cleave" : "dismantle";
            float vol = killed ? 1.55f : (useCleave ? 1.20f : 1.05f);
            float pitch = (killed ? 0.72f : 0.86f) + level.random.nextFloat() * 0.42f;
            SkillSounds.playAt(level, at, soundId, vol, pitch);
            level.playSound(null, at.x, at.y, at.z,
                killed ? SoundEvents.TRIDENT_HIT : SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, killed ? 1.15f : 0.85f, 1.35f + level.random.nextFloat() * 0.45f);
        }
    }

    /** 阶段 4 · 领域收尾（自然到期 / 手动收起）：播碎裂与祭坛沉降余响，通知客户端执行 26 刻退场崩解演出。 */
    public static void onDomainClose(ServerPlayer p, Vec3 center, Vec3 shrineOffset, float radius) {
        ServerLevel level = p.serverLevel();
        SkillSounds.playAt(level, center, "domainshatter", 2.8f, 0.82f);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 2.2f, 0.55f);
        send(p, DOMAIN_CLOSE, center, shrineOffset, radius, 26, styleFlags(p));
        LAST_HIT_SOUND.remove(p.getUUID());
        LAST_AMBIENT_SOUND.remove(p.getUUID());
        LAST_HIT_FOCUS_TICK.remove(p.getUUID());
        HIT_FOCUS_BUDGET.remove(p.getUUID());
    }

    public static void clearServer() {
        LAST_HIT_SOUND.clear();
        LAST_AMBIENT_SOUND.clear();
        LAST_HIT_FOCUS_TICK.clear();
        HIT_FOCUS_BUDGET.clear();
    }

    private SukunaDomainFx() {}
}
