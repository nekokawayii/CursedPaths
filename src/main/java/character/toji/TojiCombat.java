package character.toji;

import character.CharacterPackets;
import character.CharacterService;
import cn.blockforge.generated.nnnnr1201forge2.*;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 伏黑甚尔纯肉体快慢刀战斗核心：
 * <ul>
 *   <li>独立体术余额 + 每 2 刻平滑恢复，零咒力且统一走 CombatSettings 结算；</li>
 *   <li>时间轴动作调度器（前摇蓄势 → 精准多段判定 → 后摇），玩家与 NPC 共用；</li>
 *   <li>快慢刀体系：R 瞬影快慢三段切（快→快→慢）、Shift+R / 长按 K 自由控时蓄势慢刀、
 *       蓄势中途按空格/J/左键触发「虚晃闪步·快刀变招」、跳+R 跃身与空中滞空慢刀「坠星劈」；</li>
 *   <li>输入缓冲（7 刻）消除吞键，命中或变招自动衔接战斗节奏窗。</li>
 * </ul>
 */
public final class TojiCombat {
    private static final UUID SPEED = UUID.fromString("480bb88f-333a-45aa-8bbb-001100220001"),
        HEALTH = UUID.fromString("480bb88f-333a-45aa-8bbb-001100220002"),
        ATTACK = UUID.fromString("480bb88f-333a-45aa-8bbb-001100220003"),
        RESIST = UUID.fromString("480bb88f-333a-45aa-8bbb-001100220004"),
        STAGE5_ATK_BUFF = UUID.fromString("480bb88f-333a-45aa-8bbb-001100220015");

    private static final String K_CHAIN_STAGE = "TojiChainStage", K_CHAIN_UNTIL = "TojiChainUntil",
        K_BUFFER_KIND = "TojiBufferKind", K_BUFFER_UNTIL = "TojiBufferUntil",
        K_NORMAL_STAGE = "TojiNormalStage", K_NORMAL_UNTIL = "TojiNormalUntil",
        K_NORMAL_LOCK = "TojiNormalLockUntil", K_ATK_BUFF_UNTIL = "TojiAtkBuffUntil";

    /** 时间轴中的一个延迟触发事件。 */
    public static final class Step {
        final int atTick;
        final java.util.function.Consumer<ServerPlayer> action;
        boolean fired;

        public Step(int atTick, java.util.function.Consumer<ServerPlayer> action) {
            this.atTick = Math.max(0, atTick);
            this.action = action;
        }
    }

    /** 正在进行的定时动作（前摇/蓄势/多段连击）。 */
    private static final class Timeline {
        final long startTick;
        final int totalTicks;
        final int cancelUntilTick;
        final List<Step> steps;

        Timeline(long startTick, int totalTicks, int cancelUntilTick, List<Step> steps) {
            this.startTick = startTick;
            this.totalTicks = Math.max(1, totalTicks);
            this.cancelUntilTick = cancelUntilTick;
            this.steps = steps;
        }
    }

    /** 自由控时慢刀蓄势状态（常态长按 K 或 QTE 长按左键）。 */
    private static final class ChargeState {
        final long startTick;
        boolean flashedFull;

        ChargeState(long startTick) {
            this.startTick = startTick;
        }
    }

    /** 到期自动清理的临时破甲记录。 */
    private static final class ArmorBreakEntry {
        final java.lang.ref.WeakReference<LivingEntity> ref;
        final UUID modifierId;
        final long expireAt;

        ArmorBreakEntry(LivingEntity entity, UUID modifierId, long expireAt) {
            this.ref = new java.lang.ref.WeakReference<>(entity);
            this.modifierId = modifierId;
            this.expireAt = expireAt;
        }
    }

    private static final Map<UUID, Timeline> TIMELINES = new ConcurrentHashMap<>();
    private static final Map<UUID, ChargeState> CHARGES = new ConcurrentHashMap<>();
    private static final List<ArmorBreakEntry> ARMOR_BREAKS = new ArrayList<>();

    public static double maximum(Player p) { return TojiRules.maximum(CharacterService.rank(p)); }

    public static double stamina(Player p) {
        var d = Curse.data(p);
        return TojiRules.current(d.contains("TojiStamina") ? d.getDouble("TojiStamina") : maximum(p),
            CharacterService.rank(p));
    }

    private static void modifier(Player p, Attribute attribute, UUID id, double value) {
        var a = p.getAttribute(attribute);
        if (a == null) return;
        var old = a.getModifier(id);
        if (old != null && Math.abs(old.getAmount() - value) < 0.000001) return;
        a.removeModifier(id);
        if (value != 0) {
            a.addTransientModifier(new AttributeModifier(id, "天宇暴君肉体", value, AttributeModifier.Operation.ADDITION));
        }
    }

    /** 每刻维护：闪身速度加成与 5A「天与杀意」加攻 Buff 到期清理。 */
    public static void tickBuffs(ServerPlayer p) {
        long now = p.level().getGameTime();
        TojiQte.clearExpired(p, now);
        CompoundTag d = Curse.data(p);
        long atkUntil = d.getLong(K_ATK_BUFF_UNTIL);
        if (atkUntil != 0 && now >= atkUntil) {
            d.remove(K_ATK_BUFF_UNTIL);
            var attr = p.getAttribute(Attributes.ATTACK_DAMAGE);
            if (attr != null) attr.removeModifier(STAGE5_ATK_BUFF);
            syncHud(p, TojiFx.HUD_ATK_BUFF, 1, 0);
        }
        long normUntil = d.getLong(K_NORMAL_UNTIL);
        if (normUntil != 0 && now > normUntil) {
            d.remove(K_NORMAL_STAGE);
            d.remove(K_NORMAL_UNTIL);
            syncHud(p, TojiFx.HUD_NORMAL_STAGE, 1, 0);
        }
    }

    /** 查询当前有效的平 A 段数（1..6，超时或未起手返回 0）。 */
    public static int currentNormalStage(ServerPlayer p) {
        CompoundTag d = Curse.data(p);
        long until = d.getLong(K_NORMAL_UNTIL);
        if (until == 0 || p.level().getGameTime() > until) return 0;
        return Math.max(0, Math.min(TojiRules.NORMAL_STAGES, d.getInt(K_NORMAL_STAGE)));
    }

    /** 清空当前平 A 段数（段数派生连招触发后调用）。 */
    public static void resetNormalStage(ServerPlayer p) {
        CompoundTag d = Curse.data(p);
        d.remove(K_NORMAL_STAGE);
        d.remove(K_NORMAL_UNTIL);
        syncHud(p, TojiFx.HUD_NORMAL_STAGE, 1, 0);
    }

    /** 5A 起手赋予「天与杀意」+25% 攻击力加成（4 秒）。 */
    private static void applyStage5AtkBuff(ServerPlayer p) {
        var attr = p.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attr != null) {
            attr.removeModifier(STAGE5_ATK_BUFF);
            attr.addTransientModifier(new AttributeModifier(STAGE5_ATK_BUFF, "天与杀意·五段加攻",
                TojiRules.STAGE5_ATK_BUFF_PCT, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        long now = p.level().getGameTime();
        Curse.data(p).putLong(K_ATK_BUFF_UNTIL, now + TojiRules.STAGE5_ATK_BUFF_TICKS);
        syncHud(p, TojiFx.HUD_ATK_BUFF, TojiRules.STAGE5_ATK_BUFF_TICKS,
            (int) Math.round(TojiRules.STAGE5_ATK_BUFF_PCT * 100));
    }

    public static void attributes(Player p) {
        boolean active = CharacterService.toji(p);
        int r = TojiRules.rank(CharacterService.rank(p));
        modifier(p, Attributes.MAX_HEALTH, HEALTH, active ? 20 + 10 * r : 0);
        modifier(p, Attributes.ATTACK_DAMAGE, ATTACK, active ? 4 + 2 * r : 0);
        modifier(p, Attributes.MOVEMENT_SPEED, SPEED, active ? 0.025 + 0.008 * r : 0);
        modifier(p, Attributes.KNOCKBACK_RESISTANCE, RESIST, active ? 0.2 + 0.1 * r : 0);
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    /** 体术不用 Curse.canUseTechnique：该方法本来就禁止零咒力角色。 */
    public static boolean allowed(ServerPlayer p) {
        return CharacterService.toji(p) && p.isAlive() && !p.isSpectator() && !p.isPassenger() && !p.isSleeping()
            && !p.isUsingItem()
            && !(MaidBridge.body(p) instanceof net.minecraft.world.entity.Mob mob && mob.isNoAi())
            && !PrisonSystem.locked(p) && !ObserverRitual.active(p) && !GojoEntity.mindLocked(p)
            && !GuardianPlayerSkills.locked(p)
            && !SixfoldFinale.controlled(p) && !DomainClash.active(p) && !DomainClash.stunned(MaidBridge.body(p))
            && !Uraume.locked(p) && !NetBranches.locked(p) && !CombatExpansion.controlled(p)
            && !DismantleMotion.active(p);
    }

    /** 当前是否正在执行时间轴或蓄势（用于 NPC 节流或客户端交互判断）。 */
    public static boolean isBusy(ServerPlayer p) {
        return TIMELINES.containsKey(p.getUUID()) || CHARGES.containsKey(p.getUUID());
    }

    /** 当前是否处于可被「虚晃闪步」取消变招的慢刀蓄势阶段。 */
    public static boolean isWindupCancelable(ServerPlayer p) {
        if (CHARGES.containsKey(p.getUUID())) return true;
        Timeline tl = TIMELINES.get(p.getUUID());
        if (tl == null) return false;
        long elapsed = p.level().getGameTime() - tl.startTick;
        return tl.cancelUntilTick > 0 && elapsed < tl.cancelUntilTick;
    }

    /** 登记一个时间轴动作（供主动体术与 TojiCombos 共用）。 */
    public static void schedule(ServerPlayer p, int totalTicks, int cancelUntilTick, Step... steps) {
        List<Step> list = new ArrayList<>(steps.length);
        for (Step s : steps) if (s != null) list.add(s);
        Timeline tl = new Timeline(p.level().getGameTime(), totalTicks, cancelUntilTick, list);
        TIMELINES.put(p.getUUID(), tl);
        // 立刻触发 atTick == 0 的步骤，避免第 0 刻延迟到下一 tick
        runDueSteps(p, tl, 0);
    }

    /** 注册临时破甲到期自动清理。 */
    static void registerArmorBreak(LivingEntity target, UUID modifierId, long expireAt) {
        synchronized (ARMOR_BREAKS) {
            ARMOR_BREAKS.removeIf(e -> {
                LivingEntity cur = e.ref.get();
                return cur == null || !cur.isAlive() || (cur == target && e.modifierId.equals(modifierId));
            });
            ARMOR_BREAKS.add(new ArmorBreakEntry(target, modifierId, expireAt));
        }
    }

    private static void cleanupArmorBreaks(long now) {
        synchronized (ARMOR_BREAKS) {
            if (ARMOR_BREAKS.isEmpty()) return;
            Iterator<ArmorBreakEntry> it = ARMOR_BREAKS.iterator();
            while (it.hasNext()) {
                ArmorBreakEntry entry = it.next();
                LivingEntity entity = entry.ref.get();
                if (entity == null || !entity.isAlive()) { it.remove(); continue; }
                if (now >= entry.expireAt) {
                    var attr = entity.getAttribute(Attributes.ARMOR);
                    if (attr != null) attr.removeModifier(entry.modifierId);
                    it.remove();
                }
            }
        }
    }

    // ── 主体术/快慢刀入口（Physical.kind < 200）────────────
    public static void cast(ServerPlayer p, int kind) {
        if (kind >= 100) { TojiQte.input(p, kind - 100); return; }
        if (!allowed(p)) return;
        long now = p.level().getGameTime();

        // 虚晃变招：只要正在慢刀蓄势/前摇期，立刻无视冷却取消当前慢刀并切极速快刀
        if (kind == TojiRules.KIND_FEINT_CANCEL) {
            tryFeintCancel(p);
            return;
        }
        // 松手释放自由蓄势慢刀
        if (kind == TojiRules.KIND_CHARGE_RELEASE) {
            releaseCharge(p);
            return;
        }
        // 蓄势开始（长按 K）
        if (kind == TojiRules.KIND_CHARGE_START) {
            startCharge(p);
            return;
        }
        // 常态 K 轻点：极速试探快刀
        if (kind == TojiRules.KIND_FAST_STRIKE) {
            executeOrBuffer(p, kind, now);
            return;
        }
        // 魂游 6 段平 A（支持输入缓冲）
        if (kind == TojiRules.KIND_NORMAL_ATTACK) {
            executeNormalOrBuffer(p, now);
            return;
        }
        // 段数派生连招（K/H/G/J 按当前平 A 段数直接触发对应连招）
        if (kind >= TojiRules.KIND_STAGE_BRANCH_K && kind <= TojiRules.KIND_STAGE_BRANCH_J) {
            executeStageBranch(p, kind);
            return;
        }
        if (kind < 0 || kind > 2) return;
        executeOrBuffer(p, kind, now);
    }

    private static void executeNormalOrBuffer(ServerPlayer p, long now) {
        CompoundTag d = Curse.data(p);
        // 5A/6A 蓄势中或普通段锁帧期内提前点左键 → 写入输入缓冲，锁帧一过立刻无缝接下一段
        if (now < d.getLong(K_NORMAL_LOCK) || TIMELINES.containsKey(p.getUUID()) || CHARGES.containsKey(p.getUUID())) {
            d.putInt(K_BUFFER_KIND, TojiRules.KIND_NORMAL_ATTACK);
            d.putLong(K_BUFFER_UNTIL, now + TojiRules.INPUT_BUFFER_TICKS);
            return;
        }
        normalAttack(p);
    }

    /**
     * 检测施术者主手是否持有「刀 / 刃器」（服务端、客户端、NPC 甚尔全共用）。
     * <ul>
     *   <li>持刀：原版/外置 SwordItem（显式排除游云三节棍、黑绳、法槌等钝器/非刀物）、
     *       本模组天逆蛑/屠魔坐/处刑人之剑/改造剑，以及注册名含刀剑关键字的刃器；</li>
     *   <li>空手或拿其他东西（方块、食物、游云、工具等）：返回 false，全面走纯肉体体术动作与无刀痕音爆气浪！</li>
     * </ul>
     */
    public static boolean holdingBlade(LivingEntity entity) {
        if (entity == null) return false;
        LivingEntity body = (entity instanceof ServerPlayer sp) ? MaidBridge.body(sp) : entity;
        net.minecraft.world.item.ItemStack stack = body.getMainHandItem();
        if (stack.isEmpty() && body != entity) stack = entity.getMainHandItem();
        if (stack.isEmpty()) return false;
        net.minecraft.world.item.Item item = stack.getItem();
        if (item == Content.YUYUN.get() || item == Content.BLACK_ROPE.get() || item == Content.GAVEL.get()) {
            return false;
        }
        if (item == Content.TENKA_SPEAR.get()
            || item == Content.SLAUGHTER_DEMON.get()
            || item == Content.EXECUTIONER_SWORD.get()
            || item == Content.TRANSFIGURED_SWORD.get()) {
            return true;
        }
        if (item instanceof net.minecraft.world.item.SwordItem) return true;
        var key = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(item);
        if (key == null) return false;
        String path = key.getPath().toLowerCase(java.util.Locale.ROOT);
        if (path.contains("rope") || path.contains("club") || path.contains("staff")
            || path.contains("hammer") || path.contains("mace") || path.contains("gavel")
            || path.contains("yuyun")) {
            return false;
        }
        return path.contains("sword") || path.contains("blade") || path.contains("katana")
            || path.contains("knife") || path.contains("dagger") || path.contains("saber")
            || path.contains("scimitar") || path.contains("claymore") || path.contains("tenka")
            || path.contains("slaughter") || path.contains("muramasa") || path.contains("cleaver")
            || path.contains("tachi") || path.contains("rapier");
    }

    /** 将刀弧样式按是否持刀自动映射到对应样式：持刀画刀弧，空手/非刀自动转无刀痕纯体术气爆。 */
    public static int styleForWeapon(LivingEntity entity, int style) {
        if (style >= 20 || holdingBlade(entity)) return style;
        return switch (style) {
            case TojiFx.SLASH_FAST_LEFT, TojiFx.SLASH_FAST_RIGHT -> TojiFx.IMPACT_PUNCH_FAST;
            case TojiFx.SLASH_FAST_CROSS -> TojiFx.IMPACT_PUNCH_FLURRY;
            case TojiFx.SLASH_SLOW_SWEEP -> TojiFx.IMPACT_KICK_HEAVY;
            case TojiFx.SLASH_SLOW_CLEAVE, TojiFx.SLASH_AIR_PLUNGE -> TojiFx.IMPACT_GROUND_SLAM;
            case TojiFx.SLASH_IAIDO_PIERCE, TojiFx.SLASH_FEINT_SNAP -> TojiFx.IMPACT_FEINT_ELBOW;
            default -> TojiFx.IMPACT_PUNCH_FAST;
        };
    }

    /** 甚尔魂游 6 段平 A（玩家与 NPC 共用；自动区分持刀快慢刀 vs 空手/非刀纯体术拳脚）。 */
    public static boolean normalAttack(ServerPlayer p) {
        if (!allowed(p)) return false;
        long now = p.level().getGameTime();
        CompoundTag d = Curse.data(p);
        int cur = currentNormalStage(p);
        int next = (cur % TojiRules.NORMAL_STAGES) + 1;
        int rank = TojiRules.rank(CharacterService.rank(p));
        int lock = TojiRules.normalDuration(next);
        boolean blade = holdingBlade(p);

        d.putInt(K_NORMAL_STAGE, next);
        d.putLong(K_NORMAL_UNTIL, now + lock + TojiRules.NORMAL_CHAIN_WINDOW);
        d.putLong(K_NORMAL_LOCK, now + lock);
        syncHud(p, TojiFx.HUD_NORMAL_STAGE, lock + TojiRules.NORMAL_CHAIN_WINDOW, next);

        Vec3 look = horizontalLook(p);
        switch (next) {
            case 1 -> {
                // 1A：慢沉肩蓄势 3.5t → 第 4 刻 1 帧闪电爆冲直拳 / 快掠右斜斩（0.85x）
                broadcastPose(p, blade ? TojiFx.POSE_A1 : TojiFx.POSE_B1, 16);
                schedule(p, lock, 0, new Step(4, actor -> {
                    Vec3 dir = horizontalLook(actor);
                    boolean hasBlade = holdingBlade(actor);
                    smallStep(actor, dir, 0.85);
                    actor.swing(InteractionHand.MAIN_HAND, true);
                    actor.serverLevel().playSound(null, actor.blockPosition(),
                        hasBlade ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.PLAYER_ATTACK_STRONG,
                        SoundSource.PLAYERS, 1.0f, hasBlade ? 1.55f : 0.92f);
                    if (!hasBlade) {
                        actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.TRIDENT_THROW,
                            SoundSource.PLAYERS, 0.85f, 1.55f);
                    }
                    broadcastSlash(actor, actor.position().add(0, 1.05, 0).add(dir.scale(0.95)), dir,
                        hasBlade ? TojiFx.SLASH_FAST_RIGHT : TojiFx.IMPACT_PUNCH_FAST, 10, TojiRules.reach(rank) + 0.35);
                    scaledMeleeArc(actor, dir, TojiRules.reach(rank) + 0.35, 0.15, TojiRules.MULT_1A,
                        0.28, 0, 6, 2, false);
                }));
            }
            case 2 -> {
                // 2A：顺势慢拉肘拧腰 3.5t → 第 4 刻 1 帧闪电左重摆拳 / 反手切（1.00x）
                broadcastPose(p, blade ? TojiFx.POSE_A2 : TojiFx.POSE_B2, 16);
                schedule(p, lock, 0, new Step(4, actor -> {
                    Vec3 dir = horizontalLook(actor);
                    boolean hasBlade = holdingBlade(actor);
                    smallStep(actor, dir, 0.95);
                    actor.swing(InteractionHand.MAIN_HAND, true);
                    actor.serverLevel().playSound(null, actor.blockPosition(),
                        hasBlade ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.PLAYER_ATTACK_STRONG,
                        SoundSource.PLAYERS, 1.1f, hasBlade ? 1.7f : 0.78f);
                    if (!hasBlade) {
                        actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.TRIDENT_THROW,
                            SoundSource.PLAYERS, 0.9f, 1.32f);
                    }
                    broadcastSlash(actor, actor.position().add(0, 1.05, 0).add(dir.scale(0.95)), dir,
                        hasBlade ? TojiFx.SLASH_FAST_LEFT : TojiFx.IMPACT_PUNCH_FAST, 10, TojiRules.reach(rank) + 0.5);
                    scaledMeleeArc(actor, dir, TojiRules.reach(rank) + 0.4, 0.1, TojiRules.MULT_2A,
                        0.36, 0, 7, 3, false);
                }));
            }
            case 3 -> {
                // 3A：慢沉身蓄势 2.5t → 第 3/5/7 刻三连闪电重拳 / 乱刃三连（0.42x + 0.42x + 0.48x！）
                broadcastPose(p, blade ? TojiFx.POSE_A3 : TojiFx.POSE_B3, 18);
                schedule(p, lock, 0,
                    new Step(3, actor -> {
                        Vec3 dir = horizontalLook(actor);
                        boolean hasBlade = holdingBlade(actor);
                        smallStep(actor, dir, 0.5);
                        actor.swing(InteractionHand.MAIN_HAND, true);
                        actor.serverLevel().playSound(null, actor.blockPosition(),
                            hasBlade ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.PLAYER_ATTACK_STRONG,
                            SoundSource.PLAYERS, 0.95f, hasBlade ? 1.95f : 1.18f);
                        if (!hasBlade) actor.serverLevel().playSound(null, actor.blockPosition(),
                            SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.75f, 1.78f);
                        broadcastSlash(actor, actor.position().add(0, 1.0, 0).add(dir.scale(0.95)), dir,
                            hasBlade ? TojiFx.SLASH_FAST_LEFT : TojiFx.IMPACT_PUNCH_FLURRY, 8, TojiRules.reach(rank) + 0.25);
                        scaledMeleeArc(actor, dir, TojiRules.reach(rank) + 0.3, 0.1, TojiRules.MULT_3A_HIT1,
                            0.08, 0, 4, 3, false);
                    }),
                    new Step(5, actor -> {
                        Vec3 dir = horizontalLook(actor);
                        boolean hasBlade = holdingBlade(actor);
                        smallStep(actor, dir, 0.45);
                        actor.swing(InteractionHand.MAIN_HAND, true);
                        actor.serverLevel().playSound(null, actor.blockPosition(),
                            hasBlade ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.PLAYER_ATTACK_STRONG,
                            SoundSource.PLAYERS, 0.95f, hasBlade ? 2.05f : 1.28f);
                        if (!hasBlade) actor.serverLevel().playSound(null, actor.blockPosition(),
                            SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.75f, 1.9f);
                        broadcastSlash(actor, actor.position().add(0, 1.15, 0).add(dir.scale(1.0)), dir,
                            hasBlade ? TojiFx.SLASH_FAST_RIGHT : TojiFx.IMPACT_PUNCH_FLURRY, 8, TojiRules.reach(rank) + 0.35);
                        scaledMeleeArc(actor, dir, TojiRules.reach(rank) + 0.35, 0.1, TojiRules.MULT_3A_HIT2,
                            0.08, 0, 4, 3, false);
                    }),
                    new Step(7, actor -> {
                        Vec3 dir = horizontalLook(actor);
                        boolean hasBlade = holdingBlade(actor);
                        smallStep(actor, dir, 0.6);
                        actor.swing(InteractionHand.MAIN_HAND, true);
                        actor.serverLevel().playSound(null, actor.blockPosition(),
                            hasBlade ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.PLAYER_ATTACK_STRONG,
                            SoundSource.PLAYERS, 1.1f, hasBlade ? 1.85f : 0.88f);
                        if (!hasBlade) actor.serverLevel().playSound(null, actor.blockPosition(),
                            SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.85f, 1.42f);
                        broadcastSlash(actor, actor.position().add(0, 1.08, 0).add(dir.scale(1.05)), dir,
                            hasBlade ? TojiFx.SLASH_FAST_CROSS : TojiFx.IMPACT_PUNCH_FLURRY, 10, TojiRules.reach(rank) + 0.5);
                        scaledMeleeArc(actor, dir, TojiRules.reach(rank) + 0.45, 0.05, TojiRules.MULT_3A_HIT3,
                            0.28, 0, 8, 3, false);
                    }));
            }
            case 4 -> {
                // 4A：慢深蹲蓄腿拧腰 5.5t → 第 6 刻 1 帧闪电 360° 回旋重踢 / 重斩 + 碎地 + 黑白闪屏（1.35x）
                broadcastPose(p, blade ? TojiFx.POSE_A4 : TojiFx.POSE_B4, 22);
                broadcastWindup(p, p.position().add(0, 0.95, 0), look, TojiFx.WINDUP_SLOW, 6, 75);
                p.serverLevel().playSound(null, p.blockPosition(),
                    blade ? SoundEvents.IRON_GOLEM_REPAIR : SoundEvents.PLAYER_ATTACK_KNOCKBACK,
                    SoundSource.PLAYERS, 0.55f, 0.68f);
                schedule(p, lock, 6, new Step(6, actor -> {
                    Vec3 dir = horizontalLook(actor);
                    boolean hasBlade = holdingBlade(actor);
                    smallStep(actor, dir, 1.15);
                    actor.swing(InteractionHand.MAIN_HAND, true);
                    actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG,
                        SoundSource.PLAYERS, 1.3f, hasBlade ? 0.72f : 0.52f);
                    actor.serverLevel().playSound(null, actor.blockPosition(),
                        hasBlade ? SoundEvents.IRON_GOLEM_HURT : SoundEvents.TRIDENT_THROW,
                        SoundSource.PLAYERS, 0.95f, hasBlade ? 0.65f : 0.88f);
                    if (!hasBlade) {
                        actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.GENERIC_EXPLODE,
                            SoundSource.PLAYERS, 0.48f, 1.35f);
                    }
                    broadcastSlash(actor, actor.position().add(0, 0.95, 0).add(dir.scale(0.95)), dir,
                        hasBlade ? TojiFx.SLASH_SLOW_SWEEP : TojiFx.IMPACT_KICK_HEAVY, 15, TojiRules.reach(rank) + 1.0);
                    groundShatter(actor, actor.position().add(dir.scale(1.1)), 2.2, false);
                    scaledMeleeArc(actor, dir, TojiRules.reach(rank) + 0.75, -0.05, TojiRules.MULT_4A,
                        0.82, 0.15, 16, 4, true);
                }));
            }
            case 5 -> {
                // 5A：慢深蹲死沉蓄势 6.8t（起手加攻+25%）→ 第 7 刻蹬地碎地闪电升龙拳 / 破锋上挑 + 黑白闪屏（1.55x）
                applyStage5AtkBuff(p);
                broadcastPose(p, blade ? TojiFx.POSE_A5 : TojiFx.POSE_B5, 24);
                broadcastWindup(p, p.position().add(0, 1.05, 0), look, TojiFx.WINDUP_FULL_FLASH, 7, 95);
                p.serverLevel().sendParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 0.5, p.getZ(),
                    6, 0.45, 0.2, 0.45, 0.06);
                p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.WITHER_SHOOT,
                    SoundSource.PLAYERS, 0.55f, 0.62f);
                p.serverLevel().playSound(null, p.blockPosition(),
                    blade ? SoundEvents.TRIDENT_RETURN : SoundEvents.PLAYER_ATTACK_KNOCKBACK,
                    SoundSource.PLAYERS, 0.95f, blade ? 1.5f : 0.72f);
                p.displayClientMessage(Component.literal(blade
                        ? "5A · 天与杀意（攻击 +25%）· 破锋上挑 → 接 6A 终极重击！"
                        : "5A · 天与杀意（攻击 +25%）· 冲天升龙拳 → 接 6A 碎地重拳！")
                    .withStyle(ChatFormatting.GOLD), true);
                schedule(p, lock, 7, new Step(7, actor -> {
                    Vec3 dir = horizontalLook(actor);
                    boolean hasBlade = holdingBlade(actor);
                    groundShatter(actor, actor.position(), 2.6, false);
                    smallStep(actor, dir, 1.45);
                    actor.swing(InteractionHand.MAIN_HAND, true);
                    actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG,
                        SoundSource.PLAYERS, 1.35f, 0.58f);
                    actor.serverLevel().playSound(null, actor.blockPosition(),
                        hasBlade ? SoundEvents.ANVIL_LAND : SoundEvents.TRIDENT_THROW,
                        SoundSource.PLAYERS, 1.05f, hasBlade ? 0.75f : 0.74f);
                    if (!hasBlade) {
                        actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.GENERIC_EXPLODE,
                            SoundSource.PLAYERS, 0.58f, 1.12f);
                    }
                    broadcastSlash(actor, actor.position().add(0, 1.15, 0).add(dir.scale(1.0)), dir,
                        hasBlade ? TojiFx.SLASH_AIR_PLUNGE : TojiFx.IMPACT_UPPERCUT, 16, TojiRules.reach(rank) + 1.25);
                    var targets = scaledMeleeArcReturn(actor, dir, TojiRules.reach(rank) + 0.95, 0.0,
                        TojiRules.MULT_5A, 0.6, 0.25, 20, 4, true);
                    for (LivingEntity hit : targets) {
                        var mv = hit.getDeltaMovement();
                        hit.setDeltaMovement(mv.x, Math.max(mv.y, 0.48), mv.z);
                        hit.hurtMarked = true;
                    }
                }));
            }
            default -> {
                // 6A：慢腾空高举蓄势 10t（天地屏息）→ 第 10 刻 1 帧闪电暴砸碎地 + 三段漫画黑白闪屏（2.65x，叠 5A 3.31x！）
                broadcastPose(p, blade ? TojiFx.POSE_A6 : TojiFx.POSE_B6, 28);
                broadcastWindup(p, p.position().add(0, 1.15, 0), look, TojiFx.WINDUP_SLOW, 10, 95);
                syncHud(p, TojiFx.HUD_CHARGE_UPDATE, 10, 60);
                p.serverLevel().playSound(null, p.blockPosition(),
                    blade ? SoundEvents.IRON_GOLEM_REPAIR : SoundEvents.WITHER_SHOOT,
                    SoundSource.PLAYERS, 0.7f, 0.46f);
                p.displayClientMessage(Component.literal(blade
                        ? "6A · 终极绝断重击蓄势…（空格/J 虚晃变招）"
                        : "6A · 终极碎地重拳蓄势…（空格/J 虚晃变招）")
                    .withStyle(ChatFormatting.RED), true);
                schedule(p, lock, 10,
                    new Step(8, actor -> {
                        boolean hasBlade = holdingBlade(actor);
                        broadcastWindup(actor, actor.position().add(0, 1.2, 0), horizontalLook(actor),
                            TojiFx.WINDUP_FULL_FLASH, 5, 100);
                        syncHud(actor, TojiFx.HUD_CHARGE_UPDATE, 4, 100);
                        actor.serverLevel().playSound(null, actor.blockPosition(),
                            hasBlade ? SoundEvents.TRIDENT_RETURN : SoundEvents.IRON_GOLEM_HURT,
                            SoundSource.PLAYERS, 1.05f, hasBlade ? 1.9f : 0.82f);
                    }),
                    new Step(10, actor -> {
                        syncHud(actor, TojiFx.HUD_CHARGE_END, 1, 0);
                        Vec3 dir = horizontalLook(actor);
                        boolean hasBlade = holdingBlade(actor);
                        Vec3 start = actor.position();
                        Vec3 dest = stepDash(actor, dir, 2.5);
                        if (dest.distanceToSqr(start) > 0.04) {
                            spawnDashTrail(actor.serverLevel(), start, dest);
                            actor.teleportTo(dest.x, dest.y, dest.z);
                            syncMotion(actor);
                        }
                        double reach = TojiRules.reach(rank) + 1.85;
                        Vec3 impactPos = actor.position().add(dir.scale(1.65));
                        actor.swing(InteractionHand.MAIN_HAND, true);
                        if (hasBlade) {
                            broadcastSlash(actor, actor.position().add(0, 1.05, 0).add(dir.scale(1.15)), dir,
                                TojiFx.SLASH_SLOW_CLEAVE, 17, reach + 0.35);
                            broadcastSlash(actor, impactPos.add(0, 0.2, 0), dir,
                                TojiFx.SLASH_SLOW_SWEEP, 16, reach + 0.45);
                        } else {
                            // 纯体术碎地重拳：夸张黑白拳风 + 碎地深墨裂纹 + 22 块 3D 飞溅碎岩
                            broadcastSlash(actor, impactPos.add(0, 0.1, 0), dir,
                                TojiFx.IMPACT_GROUND_SLAM, 22, reach + 0.95);
                        }
                        groundShatter(actor, impactPos, 3.8, true);
                        actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.GENERIC_EXPLODE,
                            SoundSource.PLAYERS, 1.15f, 0.58f);
                        actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG,
                            SoundSource.PLAYERS, 1.45f, 0.40f);
                        actor.serverLevel().playSound(null, actor.blockPosition(),
                            hasBlade ? SoundEvents.ANVIL_LAND : SoundEvents.TRIDENT_THUNDER,
                            SoundSource.PLAYERS, 0.78f, hasBlade ? 0.5f : 1.32f);
                        actor.serverLevel().sendParticles(ParticleTypes.CRIT, impactPos.x, impactPos.y + 0.45,
                            impactPos.z, 20, 0.95, 0.25, 0.95, 0.3);
                        scaledMeleeArc(actor, dir, reach, -0.25, TojiRules.MULT_6A, 1.65, 0.45, 30, 6 + rank, true);
                        TojiQte.openFlowWindow(actor, TojiRules.ACTIVE_FLOW_TICKS);
                        actor.displayClientMessage(Component.literal(hasBlade
                                ? "6A · 天与暴君终极绝断重击！破甲 45%"
                                : "6A · 天与暴君终极碎地重拳！破甲 45%")
                            .withStyle(ChatFormatting.RED), true);
                    }));
            }
        }
        return true;
    }

    /** 按当前平 A 段数（1~6）一键触发对应的派生连招！ */
    private static boolean executeStageBranch(ServerPlayer p, int branchKind) {
        if (!allowed(p)) return false;
        int stage = currentNormalStage(p);
        if (stage <= 0) return false;
        // 5A/6A 蓄势中按 J 优先触发虚晃闪步变招
        if (branchKind == TojiRules.KIND_STAGE_BRANCH_J && isWindupCancelable(p)) {
            if (tryFeintCancel(p)) { resetNormalStage(p); return true; }
        }
        int rank = TojiRules.rank(CharacterService.rank(p));
        if (!TojiRules.canSpend(stamina(p), rank, branchKind)) {
            p.displayClientMessage(Component.literal("体术不足，无法派生连招").withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        // 允许打断当前平 A 后摇，立刻接段数连招！
        TIMELINES.remove(p.getUUID());
        CHARGES.remove(p.getUUID());
        syncHud(p, TojiFx.HUD_CHARGE_END, 1, 0);
        if (!TojiCombos.fireByStage(p, stage, branchKind)) return false;
        spendStamina(p, branchKind, TojiRules.cooldown(branchKind));
        resetNormalStage(p);
        TojiQte.openFlowWindow(p, TojiRules.ACTIVE_FLOW_TICKS);
        return true;
    }

    /** 真实碎地：采样地面真实材质喷射碎石块，若开启 sukunaDesblock 则通过 SkillDestruction 联动真震裂地表。 */
    private static void groundShatter(ServerPlayer actor, Vec3 center, double radius, boolean heavy) {
        ServerLevel level = actor.serverLevel();
        net.minecraft.core.BlockPos below = net.minecraft.core.BlockPos.containing(center.x, center.y - 0.35, center.z);
        net.minecraft.world.level.block.state.BlockState state = level.getBlockState(below);
        if (state.isAir()) state = level.getBlockState(below.below());
        if (state.isAir()) state = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var blockOpt = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, state);
        int ringCount = heavy ? 28 : 14;
        for (int i = 0; i < ringCount; i++) {
            double ang = (i / (double) ringCount) * Math.PI * 2.0;
            double r = radius * (0.28 + (i % 3) * 0.22);
            double x = center.x + Math.cos(ang) * r;
            double z = center.z + Math.sin(ang) * r;
            level.sendParticles(blockOpt, x, center.y + 0.18, z, heavy ? 4 : 2,
                0.22, 0.28, 0.22, heavy ? 0.38 : 0.24);
        }
        level.playSound(null, below, state.getSoundType().getBreakSound(),
            SoundSource.PLAYERS, heavy ? 1.15f : 0.75f, heavy ? 0.65f : 0.85f);
        if (SkillDestruction.enabled(level)) {
            SkillDestruction.impact(actor, center, heavy ? Math.min(3.0, radius * 0.72) : Math.min(1.8, radius * 0.48));
        }
    }

    private static void smallStep(ServerPlayer p, Vec3 dir, double dist) {
        Vec3 start = p.position();
        Vec3 dest = stepDash(p, dir, dist);
        if (dest.distanceToSqr(start) > 0.02) {
            p.teleportTo(dest.x, dest.y, dest.z);
            syncMotion(p);
        }
    }

    private static boolean scaledMeleeArc(ServerPlayer p, Vec3 direction, double reach, double minDot,
                                          double multiplier, double knockback, double armorIgnore, int stunTicks,
                                          int maxHits, boolean heavy) {
        return !scaledMeleeArcReturn(p, direction, reach, minDot, multiplier, knockback, armorIgnore,
            stunTicks, maxHits, heavy).isEmpty();
    }

    private static List<LivingEntity> scaledMeleeArcReturn(ServerPlayer p, Vec3 direction, double reach, double minDot,
                                                           double multiplier, double knockback, double armorIgnore,
                                                           int stunTicks, int maxHits, boolean heavy) {
        var targets = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(reach + 1.0),
            t -> {
                double eff = reach + t.getBbWidth() * 0.5;
                return CombatSettings.canHit(p, t) && p.hasLineOfSight(t) && p.distanceToSqr(t) <= eff * eff;
            });
        targets.sort(java.util.Comparator.comparingDouble(p::distanceToSqr));
        List<LivingEntity> hitList = new ArrayList<>();
        double qteMult = TojiQte.consumeNextHit(p);
        double baseAtk = p.getAttributeValue(Attributes.ATTACK_DAMAGE);
        for (var target : targets) {
            double distSq = p.distanceToSqr(target);
            Vec3 delta = target.position().subtract(p.position()).multiply(1, 0, 1);
            if (distSq > 1.85 && delta.lengthSqr() > 0.01 && direction.dot(delta.normalize()) < minDot) continue;
            target.invulnerableTime = 0;
            AttackTypes.mark(AttackTypes.UNARMED);
            if (armorIgnore > 0) TojiCombos.armorBreak(target, armorIgnore, TojiRules.ARMOR_BREAK_TICKS);
            float amount = (float) Math.max(1.0, baseAtk * multiplier * qteMult);
            if (CombatSettings.hurt(p, target, p.damageSources().playerAttack(p), amount)) {
                if (knockback > 0) target.knockback(knockback, -direction.x, -direction.z);
                if (stunTicks > 0) TojiQte.stun(p, target, stunTicks);
                boolean hasBlade = holdingBlade(p);
                p.serverLevel().sendParticles(ParticleTypes.CRIT,
                    target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                    heavy ? 12 : 6, 0.3, 0.25, 0.3, heavy ? 0.24 : 0.14);
                if (heavy && !hasBlade) {
                    p.serverLevel().sendParticles(ParticleTypes.CLOUD,
                        target.getX(), target.getY() + target.getBbHeight() * 0.45, target.getZ(),
                        3, 0.25, 0.15, 0.25, 0.08);
                }
                p.serverLevel().playSound(null, target.blockPosition(),
                    heavy ? (hasBlade ? SoundEvents.PLAYER_ATTACK_CRIT : SoundEvents.PLAYER_ATTACK_KNOCKBACK)
                        : (hasBlade ? SoundEvents.PLAYER_ATTACK_NODAMAGE : SoundEvents.PLAYER_ATTACK_KNOCKBACK),
                    SoundSource.PLAYERS, heavy ? 1.05f : 0.7f, heavy ? 0.7f : 1.35f);
                hitList.add(target);
            }
            if (hitList.size() >= maxHits) break;
        }
        return hitList;
    }

    private static void executeOrBuffer(ServerPlayer p, int kind, long now) {
        // 如果正在蓄势重斩时按 R，直接视为虚晃变招，手感极其顺滑
        if (kind == TojiRules.KIND_DASH_CHAIN && isWindupCancelable(p)) {
            if (tryFeintCancel(p)) return;
        }
        if (Curse.active(p, "TojiCooldown") || TIMELINES.containsKey(p.getUUID())) {
            // 存入 7 刻输入缓冲：不再冷冰冰丢弃按键
            CompoundTag d = Curse.data(p);
            d.putInt(K_BUFFER_KIND, kind);
            d.putLong(K_BUFFER_UNTIL, now + TojiRules.INPUT_BUFFER_TICKS);
            return;
        }
        executeNow(p, kind);
    }

    private static boolean executeNow(ServerPlayer p, int kind) {
        if (!allowed(p)) return false;
        int rank = TojiRules.rank(CharacterService.rank(p));
        if (!TojiRules.canSpend(stamina(p), rank, kind)) {
            p.displayClientMessage(Component.literal("体术不足，停手稍候恢复").withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        return switch (kind) {
            case TojiRules.KIND_DASH_CHAIN -> executeDashChain(p, rank);
            case TojiRules.KIND_DELAY_HEAVY -> executeDelayHeavy(p, rank);
            case TojiRules.KIND_LEAP -> executeLeapOrPlunge(p, rank);
            case TojiRules.KIND_FAST_STRIKE -> executeFastPoke(p, rank);
            case TojiRules.KIND_NORMAL_ATTACK -> normalAttack(p);
            default -> false;
        };
    }

    // ── 1. R 键：处于 1A~6A 段数窗优先派生段数连招，否则执行瞬影快慢三段切 ──
    private static boolean executeDashChain(ServerPlayer p, int rank) {
        // 空中已跃起时按 R → 直接派生空中滞空慢刀「坠星劈」
        if (!p.onGround() && Curse.data(p).getBoolean("TojiAirUsed")) {
            return executeAirPlunge(p, rank);
        }
        // 段数触发优先：当前处于 1A~6A 连段窗口且前方有目标时，R 一键派生对应段数体术连招！
        int normalStage = currentNormalStage(p);
        if (normalStage > 0 && TojiCombos.fireByStage(p, normalStage, TojiRules.KIND_DASH_CHAIN)) {
            spendStamina(p, TojiRules.KIND_DASH_CHAIN, 10);
            resetNormalStage(p);
            TojiQte.openFlowWindow(p, TojiRules.ACTIVE_FLOW_TICKS);
            return true;
        }
        CompoundTag d = Curse.data(p);
        long now = p.level().getGameTime();
        int stage = now <= d.getLong(K_CHAIN_UNTIL) ? d.getInt(K_CHAIN_STAGE) : 0;
        stage = (stage % 3) + 1;

        spendStamina(p, TojiRules.KIND_DASH_CHAIN, stage == 3 ? 20 : TojiRules.cooldown(TojiRules.KIND_DASH_CHAIN));
        d.putInt(K_CHAIN_STAGE, stage == 3 ? 0 : stage);
        d.putLong(K_CHAIN_UNTIL, stage == 3 ? 0 : now + TojiRules.FAST_CHAIN_WINDOW);
        syncHud(p, TojiFx.HUD_CHAIN_STAGE, 36, stage);

        Vec3 dir = horizontalLook(p);
        if (stage == 1) {
            // 第一段【快刀·掠影瞬刺】：高容错迈步突进 + 2 刻冷银极速斩
            Vec3 start = p.position();
            Vec3 dest = stepDash(p, dir, TojiRules.dash(rank));
            if (dest.distanceToSqr(start) > 0.04) {
                p.teleportTo(dest.x, dest.y, dest.z);
                syncMotion(p);
                spawnDashTrail(p.serverLevel(), start, dest);
            }
            p.swing(InteractionHand.MAIN_HAND, true);
            broadcastPose(p, TojiFx.POSE_FAST_1, 12);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 0.95f, 1.55f);
            schedule(p, 7, 0,
                new Step(2, actor -> {
                    Vec3 look = horizontalLook(actor);
                    broadcastSlash(actor, actor.position().add(0, 1.05, 0).add(look.scale(1.1)), look,
                        TojiFx.SLASH_FAST_LEFT, 7, TojiRules.reach(rank));
                    boolean hit = meleeArc(actor, rank, look, TojiRules.reach(rank) + 0.4, 0.25,
                        TojiRules.fastBonus(rank, 1), 0.35, 0, 8, 2, false);
                    if (hit) TojiQte.openFlowWindow(actor, TojiRules.ACTIVE_FLOW_TICKS);
                }));
            p.displayClientMessage(Component.literal("快刀 · 掠影瞬刺（再按 R 接二连）").withStyle(ChatFormatting.WHITE), true);
            return true;
        }
        if (stage == 2) {
            // 第二段【快刀·回身二连挑】：贴身小滑步 + 第 1 刻与第 4 刻双段快斩
            Vec3 dest = stepDash(p, dir, 1.8);
            if (dest.distanceToSqr(p.position()) > 0.02) {
                spawnDashTrail(p.serverLevel(), p.position(), dest);
                p.teleportTo(dest.x, dest.y, dest.z);
                syncMotion(p);
            }
            p.swing(InteractionHand.MAIN_HAND, true);
            broadcastPose(p, TojiFx.POSE_FAST_2, 14);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 0.95f, 1.75f);
            schedule(p, 9, 0,
                new Step(1, actor -> {
                    Vec3 look = horizontalLook(actor);
                    broadcastSlash(actor, actor.position().add(0, 1.0, 0).add(look.scale(1.1)), look,
                        TojiFx.SLASH_FAST_RIGHT, 6, TojiRules.reach(rank));
                    meleeArc(actor, rank, look, TojiRules.reach(rank) + 0.3, 0.15,
                        TojiRules.fastBonus(rank, 2), 0.2, 0, 6, 3, false);
                }),
                new Step(4, actor -> {
                    Vec3 look = horizontalLook(actor);
                    actor.swing(InteractionHand.MAIN_HAND, true);
                    actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                        SoundSource.PLAYERS, 1.0f, 1.9f);
                    broadcastSlash(actor, actor.position().add(0, 1.2, 0).add(look.scale(1.15)), look,
                        TojiFx.SLASH_FAST_CROSS, 8, TojiRules.reach(rank) + 0.3);
                    boolean hit = meleeArc(actor, rank, look, TojiRules.reach(rank) + 0.5, 0.1,
                        TojiRules.fastBonus(rank, 2) + 2.0, 0.45, 0, 10, 3, false);
                    if (hit) TojiQte.openFlowWindow(actor, TojiRules.ACTIVE_FLOW_TICKS);
                }));
            p.displayClientMessage(Component.literal("快刀 · 回身二连（再按 R 蓄势慢刀绝斩）").withStyle(ChatFormatting.AQUA), true);
            return true;
        }
        // 第三段【延迟慢刀·蓄势绝斩】：10 刻压身蓄势（可被虚晃闪步取消）→ 爆发血金重劈
        startDelayedHeavySlash(p, rank, TojiRules.CHAIN3_WINDUP, 0.85, "慢刀 · 蓄势绝斩");
        return true;
    }

    // ── 2. Shift+R：固定节奏高张力延迟慢刀（可取消变招）───
    private static boolean executeDelayHeavy(ServerPlayer p, int rank) {
        if (!p.onGround() && Curse.data(p).getBoolean("TojiAirUsed")) {
            return executeAirPlunge(p, rank);
        }
        spendStamina(p, TojiRules.KIND_DELAY_HEAVY, TojiRules.cooldown(TojiRules.KIND_DELAY_HEAVY));
        startDelayedHeavySlash(p, rank, TojiRules.SHIFT_R_WINDUP, 0.9, "慢刀 · 断魄重劈");
        return true;
    }

    private static void startDelayedHeavySlash(ServerPlayer p, int rank, int windupTicks, double ratio, String label) {
        broadcastPose(p, TojiFx.POSE_SLOW_HOLD, windupTicks + 4);
        broadcastWindup(p, p.position().add(0, 1.0, 0), horizontalLook(p), TojiFx.WINDUP_SLOW, windupTicks, 60);
        syncHud(p, TojiFx.HUD_CHARGE_UPDATE, windupTicks + 2, 45);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR,
            SoundSource.PLAYERS, 0.55f, 0.55f);
        p.displayClientMessage(Component.literal("蓄势慢刀…（空格 / J / R 虚晃变招）").withStyle(ChatFormatting.GOLD), true);

        int flashTick = Math.max(1, windupTicks - 2);
        schedule(p, windupTicks + 10, windupTicks,
            new Step(flashTick, actor -> {
                broadcastWindup(actor, actor.position().add(0, 1.1, 0), horizontalLook(actor),
                    TojiFx.WINDUP_FULL_FLASH, 5, 100);
                syncHud(actor, TojiFx.HUD_CHARGE_UPDATE, 4, 100);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.TRIDENT_RETURN,
                    SoundSource.PLAYERS, 0.85f, 1.65f);
            }),
            new Step(windupTicks, actor -> {
                syncHud(actor, TojiFx.HUD_CHARGE_END, 1, 0);
                releaseHeavyStrike(actor, rank, ratio, label, 2.3);
            }));
    }

    /** 慢刀爆发结算（供三段终结、Shift+R 和自由蓄力释放共用）。 */
    private static void releaseHeavyStrike(ServerPlayer p, int rank, double ratio, String label, double lungeDist) {
        Vec3 look = horizontalLook(p);
        Vec3 start = p.position();
        Vec3 dest = stepDash(p, look, lungeDist);
        if (dest.distanceToSqr(start) > 0.04) {
            spawnDashTrail(p.serverLevel(), start, dest);
            p.teleportTo(dest.x, dest.y, dest.z);
            syncMotion(p);
        }
        boolean full = ratio >= 0.95;
        double reach = TojiRules.reach(rank) + (full ? 1.5 : 1.0);
        p.swing(InteractionHand.MAIN_HAND, true);
        broadcastPose(p, full ? TojiFx.POSE_SLOW_FULL : TojiFx.POSE_SLOW_CLEAVE, full ? 18 : 16);
        broadcastSlash(p, p.position().add(0, 1.1, 0).add(look.scale(1.2)), look,
            TojiFx.SLASH_SLOW_CLEAVE, full ? 16 : 13, reach);
        if (full) {
            broadcastSlash(p, p.position().add(0, 0.9, 0).add(look.scale(1.0)), look,
                TojiFx.SLASH_SLOW_SWEEP, 15, reach + 0.5);
        }
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG,
            SoundSource.PLAYERS, 1.1f, full ? 0.52f : 0.65f);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.ANVIL_LAND,
            SoundSource.PLAYERS, full ? 0.45f : 0.28f, 0.6f);

        double armorIgnore = full ? 0.50 : 0.35;
        boolean hit = meleeArc(p, rank, look, reach, -0.05, TojiRules.slowBonus(rank, ratio),
            full ? 1.35 : 1.05, armorIgnore, full ? 26 : 18, 4 + rank, true);
        TojiQte.dust(p.serverLevel(), p.position().add(look.scale(1.8)), full ? 3.2 : 2.3);
        if (hit) TojiQte.openFlowWindow(p, TojiRules.ACTIVE_FLOW_TICKS);
        p.displayClientMessage(Component.literal(label + (full ? " · 破甲 50%" : " · 破甲 35%"))
            .withStyle(full ? ChatFormatting.RED : ChatFormatting.GOLD), true);
    }

    // ── 3. 自由控时蓄势慢刀（常态长按 K / QTE 长按左键）───
    public static void startCharge(ServerPlayer p) {
        if (!allowed(p)) return;
        if (CHARGES.containsKey(p.getUUID())) return;
        int rank = TojiRules.rank(CharacterService.rank(p));
        if (!TojiRules.canSpend(stamina(p), rank, TojiRules.KIND_CHARGE_START)) {
            p.displayClientMessage(Component.literal("体术不足，无法蓄势").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        // 允许打断普通快刀后摇进入蓄势，提升连段流利度
        TIMELINES.remove(p.getUUID());
        long now = p.level().getGameTime();
        CHARGES.put(p.getUUID(), new ChargeState(now));
        broadcastPose(p, TojiFx.POSE_SLOW_HOLD, TojiRules.SLOW_MAX_CHARGE + 4);
        broadcastWindup(p, p.position().add(0, 1.0, 0), horizontalLook(p), TojiFx.WINDUP_SLOW,
            TojiRules.SLOW_MAX_CHARGE, 40);
        syncHud(p, TojiFx.HUD_CHARGE_UPDATE, TojiRules.SLOW_MAX_CHARGE, 15);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR,
            SoundSource.PLAYERS, 0.5f, 0.6f);
    }

    public static void releaseCharge(ServerPlayer p) {
        ChargeState state = CHARGES.remove(p.getUUID());
        if (state == null) return;
        syncHud(p, TojiFx.HUD_CHARGE_END, 1, 0);
        if (!allowed(p)) return;
        int held = (int) Math.max(1, p.level().getGameTime() - state.startTick);
        int rank = TojiRules.rank(CharacterService.rank(p));
        double ratio = TojiRules.chargeRatio(held);
        if (ratio <= 0.0) {
            // 蓄势不满半蓄 → 无缝转成极速试探快刀，绝不白按
            executeFastPoke(p, rank);
            return;
        }
        if (!TojiRules.canSpend(stamina(p), rank, TojiRules.KIND_CHARGE_RELEASE)) return;
        spendStamina(p, TojiRules.KIND_CHARGE_RELEASE, TojiRules.cooldown(TojiRules.KIND_CHARGE_RELEASE));
        String name = ratio >= 0.95 ? "天与绝断斩 · 满蓄慢刀" : "延迟慢刀 · 断魄斩";
        releaseHeavyStrike(p, rank, ratio, name, ratio >= 0.95 ? 2.8 : 2.1);
    }

    // ── 4. 虚晃闪步 · 快刀变招（慢刀蓄势中秒切快刀骗招）──
    public static boolean tryFeintCancel(ServerPlayer p) {
        if (!allowed(p) || !isWindupCancelable(p)) return false;
        int rank = TojiRules.rank(CharacterService.rank(p));
        if (!TojiRules.canSpend(stamina(p), rank, TojiRules.KIND_FEINT_CANCEL)) return false;

        CHARGES.remove(p.getUUID());
        TIMELINES.remove(p.getUUID());
        syncHud(p, TojiFx.HUD_CHARGE_END, 1, 0);
        spendStamina(p, TojiRules.KIND_FEINT_CANCEL, TojiRules.cooldown(TojiRules.KIND_FEINT_CANCEL));

        Vec3 origin = p.position();
        Vec3 look = horizontalLook(p);
        // 优先切向最近敌人的侧角（真人侧步骗招感），没敌人就沿准星突滑
        LivingEntity target = TojiQte.target(p, 6.5);
        Vec3 moveDir = look;
        if (target != null) {
            Vec3 toTarget = target.position().subtract(origin).multiply(1, 0, 1);
            if (toTarget.lengthSqr() > 0.04) {
                Vec3 fwd = toTarget.normalize();
                Vec3 side = new Vec3(-fwd.z, 0, fwd.x);
                moveDir = fwd.scale(0.85).add(side.scale(0.55)).normalize();
            }
        }
        Vec3 dest = stepDash(p, moveDir, TojiRules.FEINT_DISTANCE);
        broadcastFeint(p, origin, moveDir, origin.distanceTo(dest), 12);
        if (dest.distanceToSqr(origin) > 0.04) {
            p.teleportTo(dest.x, dest.y, dest.z);
            syncMotion(p);
        }
        long now = p.level().getGameTime();
        Curse.data(p).putLong(TojiQte.K_IFRAME, now + TojiRules.FEINT_IFRAMES);
        p.swing(InteractionHand.MAIN_HAND, true);
        broadcastPose(p, TojiFx.POSE_FEINT_STEP, 13);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
            SoundSource.PLAYERS, 0.55f, 1.85f);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
            SoundSource.PLAYERS, 0.9f, 1.95f);

        // 2 刻后极速反刺快刀：附带 25% 破甲与强制打断
        schedule(p, 6, 0, new Step(2, actor -> {
            Vec3 strikeDir = horizontalLook(actor);
            LivingEntity aim = TojiQte.target(actor, 5.0);
            if (aim != null) {
                Vec3 to = aim.position().subtract(actor.position()).multiply(1, 0, 1);
                if (to.lengthSqr() > 0.01) strikeDir = to.normalize();
            }
            broadcastSlash(actor, actor.position().add(0, 1.05, 0).add(strikeDir.scale(1.0)), strikeDir,
                TojiFx.SLASH_FEINT_SNAP, 8, TojiRules.reach(rank) + 0.5);
            meleeArc(actor, rank, strikeDir, TojiRules.reach(rank) + 0.8, 0.0,
                TojiRules.feintBonus(rank), 0.45, 0.25, 14, 2, false);
            TojiQte.openFlowWindow(actor, TojiRules.ACTIVE_FLOW_TICKS);
        }));
        p.displayClientMessage(Component.literal("虚晃闪步 · 变招快刺！").withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return true;
    }

    // ── 5. 试探极速快斩（常态轻点 K 或短蓄松手）───────────
    private static boolean executeFastPoke(ServerPlayer p, int rank) {
        if (!TojiRules.canSpend(stamina(p), rank, TojiRules.KIND_FAST_STRIKE)) return false;
        spendStamina(p, TojiRules.KIND_FAST_STRIKE, TojiRules.cooldown(TojiRules.KIND_FAST_STRIKE));
        Vec3 look = horizontalLook(p);
        Vec3 dest = stepDash(p, look, 1.4);
        if (dest.distanceToSqr(p.position()) > 0.02) {
            p.teleportTo(dest.x, dest.y, dest.z);
            syncMotion(p);
        }
        p.swing(InteractionHand.MAIN_HAND, true);
        broadcastPose(p, TojiFx.POSE_FAST_POKE, 10);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
            SoundSource.PLAYERS, 0.85f, 1.85f);
        schedule(p, 5, 0, new Step(1, actor -> {
            Vec3 dir = horizontalLook(actor);
            broadcastSlash(actor, actor.position().add(0, 1.05, 0).add(dir.scale(1.1)), dir,
                TojiFx.SLASH_FAST_RIGHT, 6, TojiRules.reach(rank) + 0.2);
            boolean hit = meleeArc(actor, rank, dir, TojiRules.reach(rank) + 0.4, 0.2,
                TojiRules.fastBonus(rank, 1), 0.3, 0, 8, 2, false);
            if (hit) TojiQte.openFlowWindow(actor, TojiRules.ACTIVE_FLOW_TICKS);
        }));
        return true;
    }

    // ── 6. 跳+R：跃身 / 空中滞空慢刀「坠星劈」──────────────
    private static boolean executeLeapOrPlunge(ServerPlayer p, int rank) {
        boolean airUsed = Curse.data(p).getBoolean("TojiAirUsed");
        if (!p.onGround() && (airUsed || p.fallDistance > 1.0f)) {
            return executeAirPlunge(p, rank);
        }
        spendStamina(p, TojiRules.KIND_LEAP, TojiRules.cooldown(TojiRules.KIND_LEAP));
        Vec3 dir = horizontalLook(p);
        p.setDeltaMovement(dir.scale(0.68 + 0.1 * rank).add(0, 0.68 + 0.08 * rank, 0));
        syncMotion(p);
        Curse.data(p).putBoolean("TojiAirUsed", true);
        Curse.status(p, "TojiLeapLock", 8);
        p.fallDistance = 0;
        p.swing(InteractionHand.MAIN_HAND, true);
        broadcastPose(p, TojiFx.POSE_LEAP_VAULT, 14);
        p.serverLevel().sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY(), p.getZ(), 18, 0.45, 0.1, 0.45, 0.04);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
            SoundSource.PLAYERS, 0.9f, 1.35f);
        p.displayClientMessage(Component.literal("跃身腾空（空中再按 R 触发滞空慢刀·坠星劈）").withStyle(ChatFormatting.AQUA), true);
        return true;
    }

    private static boolean executeAirPlunge(ServerPlayer p, int rank) {
        if (Curse.active(p, "TojiPlungeLock")) return false;
        spendStamina(p, TojiRules.KIND_LEAP, 18);
        Curse.status(p, "TojiPlungeLock", 24);
        // 空中骤然悬停蓄势 6 刻（高张力滞空慢刀！）→ 急速俯冲劈落
        p.setDeltaMovement(p.getDeltaMovement().x * 0.15, 0.18, p.getDeltaMovement().z * 0.15);
        syncMotion(p);
        p.fallDistance = 0;
        broadcastPose(p, TojiFx.POSE_AIR_HOLD, TojiRules.AIR_PLUNGE_WINDUP + 4);
        broadcastWindup(p, p.position().add(0, 0.8, 0), horizontalLook(p), TojiFx.WINDUP_AIR,
            TojiRules.AIR_PLUNGE_WINDUP, 85);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.TRIDENT_RETURN,
            SoundSource.PLAYERS, 0.8f, 1.5f);
        p.displayClientMessage(Component.literal("凌空蓄势 · 坠星劈！").withStyle(ChatFormatting.RED), true);

        int windup = TojiRules.AIR_PLUNGE_WINDUP;
        schedule(p, windup + 8, windup - 1,
            new Step(windup, actor -> {
                Vec3 look = horizontalLook(actor);
                actor.setDeltaMovement(look.scale(1.15).add(0, -1.25, 0));
                syncMotion(actor);
                actor.fallDistance = 0;
                broadcastPose(actor, TojiFx.POSE_AIR_PLUNGE, 14);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG,
                    SoundSource.PLAYERS, 1.15f, 0.55f);
            }),
            new Step(windup + 3, actor -> {
                Vec3 look = horizontalLook(actor);
                double reach = TojiRules.reach(rank) + 1.8;
                broadcastSlash(actor, actor.position().add(0, 0.9, 0).add(look.scale(1.1)), look,
                    TojiFx.SLASH_AIR_PLUNGE, 15, reach);
                meleeArc(actor, rank, look, reach, -0.5, TojiRules.airPlungeBonus(rank),
                    1.2, 0.4, 24, 5 + rank, true);
                TojiQte.dust(actor.serverLevel(), actor.position(), 3.6);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.ANVIL_LAND,
                    SoundSource.PLAYERS, 0.5f, 0.55f);
                TojiQte.openFlowWindow(actor, TojiRules.ACTIVE_FLOW_TICKS);
            }));
        return true;
    }

    // ── 通用近战弧线判定（支持多段无敌帧穿透与破甲）────────
    private static boolean meleeArc(ServerPlayer p, int rank, Vec3 direction, double reach, double minDot,
                                    double bonusDamage, double knockback, double armorIgnore, int stunTicks,
                                    int maxHits, boolean heavy) {
        var targets = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(reach),
            t -> CombatSettings.canHit(p, t) && p.hasLineOfSight(t) && p.distanceToSqr(t) <= reach * reach);
        targets.sort(java.util.Comparator.comparingDouble(p::distanceToSqr));
        int hits = 0;
        double mult = TojiQte.consumeNextHit(p);
        for (var target : targets) {
            Vec3 delta = target.position().subtract(p.position()).multiply(1, 0, 1).normalize();
            if (delta.lengthSqr() > 0.01 && direction.dot(delta) < minDot) continue;
            // 多段快刀不被原版 10 刻受击无敌帧吞掉
            target.invulnerableTime = 0;
            AttackTypes.mark(AttackTypes.UNARMED);
            if (armorIgnore > 0) TojiCombos.armorBreak(target, armorIgnore, TojiRules.ARMOR_BREAK_TICKS);
            float amount = (float) ((p.getAttributeValue(Attributes.ATTACK_DAMAGE) + bonusDamage) * mult);
            if (CombatSettings.hurt(p, target, p.damageSources().playerAttack(p), amount)) {
                if (knockback > 0) target.knockback(knockback, -direction.x, -direction.z);
                if (stunTicks > 0) TojiQte.stun(p, target, stunTicks);
                boolean hasBlade = holdingBlade(p);
                p.serverLevel().sendParticles(heavy ? (hasBlade ? ParticleTypes.SWEEP_ATTACK : ParticleTypes.CLOUD) : ParticleTypes.CRIT,
                    target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(),
                    heavy ? (hasBlade ? 10 : 16) : 12, 0.35, 0.3, 0.35, heavy ? (hasBlade ? 0.05 : 0.12) : 0.16);
                if (heavy) {
                    p.serverLevel().sendParticles(ParticleTypes.CRIT, target.getX(),
                        target.getY() + target.getBbHeight() * 0.6, target.getZ(), 22, 0.4, 0.35, 0.4, 0.2);
                }
                p.serverLevel().playSound(null, target.blockPosition(),
                    heavy ? (hasBlade ? SoundEvents.PLAYER_ATTACK_CRIT : SoundEvents.PLAYER_ATTACK_KNOCKBACK)
                        : (hasBlade ? SoundEvents.PLAYER_ATTACK_NODAMAGE : SoundEvents.PLAYER_ATTACK_KNOCKBACK),
                    SoundSource.PLAYERS, heavy ? 1.05f : 0.7f, heavy ? 0.72f : 1.35f);
                hits++;
            }
            if (hits >= maxHits) break;
        }
        return hits > 0;
    }

    /** 台阶容错突进：支持自动迈过 1 格低矮地形，不再被轻微凹凸卡死。 */
    public static Vec3 stepDash(ServerPlayer p, Vec3 direction, double distance) {
        Vec3 start = p.position(), destination = start;
        Vec3 step = direction.normalize().scale(0.25);
        int count = Math.max(1, (int) Math.ceil(distance * 4.0));
        for (int i = 0; i < count; i++) {
            Vec3 next = destination.add(step);
            if (canOccupy(p, start, next)) {
                destination = next;
                continue;
            }
            // 尝试向上迈半格或 1 格台阶
            Vec3 stepUp = next.add(0, 1.05, 0);
            if (canOccupy(p, start, stepUp)) {
                destination = stepUp;
                continue;
            }
            break;
        }
        return destination;
    }

    private static boolean canOccupy(ServerPlayer p, Vec3 origin, Vec3 pos) {
        var box = p.getBoundingBox().move(pos.subtract(origin));
        return p.serverLevel().hasChunkAt(BlockPos.containing(pos))
            && p.level().getWorldBorder().isWithinBounds(box)
            && p.level().noCollision(MaidBridge.body(p), box);
    }

    private static void spendStamina(ServerPlayer p, int kind, int cooldownTicks) {
        Curse.data(p).putDouble("TojiStamina", stamina(p) - TojiRules.cost(kind));
        Curse.status(p, "TojiCooldown", cooldownTicks);
        Curse.status(p, "TojiRecoveryDelay", TojiRules.RECOVERY_DELAY_TICKS);
        CharacterPackets.sync(p, false);
    }

    private static Vec3 horizontalLook(ServerPlayer p) {
        Vec3 dir = p.getLookAngle().multiply(1, 0, 1);
        if (dir.lengthSqr() < 0.01) {
            return new Vec3(-Math.sin(Math.toRadians(p.getYRot())), 0, Math.cos(Math.toRadians(p.getYRot())));
        }
        return dir.normalize();
    }

    private static void syncMotion(ServerPlayer p) {
        p.hurtMarked = true;
        if (!(p instanceof net.minecraftforge.common.util.FakePlayer)) {
            p.connection.send(new ClientboundSetEntityMotionPacket(p));
        }
    }

    private static void spawnDashTrail(ServerLevel level, Vec3 start, Vec3 dest) {
        int count = Math.max(2, (int) (dest.distanceTo(start) * 5));
        for (int i = 0; i <= count; i++) {
            Vec3 at = start.lerp(dest, i / (double) count);
            level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.65, at.z, 2, 0.12, 0.18, 0.12, 0.015);
        }
    }

    // ── 特效广播工具（复用 TojiFx 485..489）────────────────
    public static void broadcastPose(ServerPlayer p, int poseId, int life) {
        Network.send(p.serverLevel(), new Network.Effect(TojiFx.POSE, p.getId(), p.position(),
            p.getLookAngle(), poseId, life, 0));
    }

    public static void broadcastSlash(ServerPlayer p, Vec3 at, Vec3 dir, int style, int life, double radius) {
        int resolved = styleForWeapon(p, style);
        Network.send(p.serverLevel(), new Network.Effect(TojiFx.SLASH, p.getId(), at, dir,
            resolved, life, Math.round(radius * 100.0)));
    }

    public static void broadcastWindup(ServerPlayer p, Vec3 at, Vec3 dir, int style, int life, int power) {
        Network.send(p.serverLevel(), new Network.Effect(TojiFx.WINDUP, p.getId(), at, dir,
            style, life, power));
    }

    public static void broadcastFeint(ServerPlayer p, Vec3 origin, Vec3 dir, double dist, int life) {
        Network.send(p.serverLevel(), new Network.Effect(TojiFx.FEINT, p.getId(), origin, dir,
            (float) dist, life, 0));
    }

    public static void syncHud(ServerPlayer p, int op, int life, int value) {
        if (p instanceof net.minecraftforge.common.util.FakePlayer) return;
        Network.sendTo(p, new Network.Effect(TojiFx.HUD_SYNC, p.getId(), p.position(), Vec3.ZERO,
            op, life, value));
    }

    // ── 每刻主驱动：时间轴 / 蓄势 / 输入缓冲 / 平滑体术回复 ──
    private static void runDueSteps(ServerPlayer p, Timeline tl, long elapsed) {
        for (Step step : tl.steps) {
            if (!step.fired && elapsed >= step.atTick) {
                step.fired = true;
                step.action.accept(p);
            }
        }
    }

    private static void tickActionState(ServerPlayer p, long now) {
        UUID id = p.getUUID();
        if (!allowed(p)) {
            TIMELINES.remove(id);
            if (CHARGES.remove(id) != null) syncHud(p, TojiFx.HUD_CHARGE_END, 1, 0);
            return;
        }
        // 1. 推进延迟动作时间轴
        Timeline tl = TIMELINES.get(id);
        if (tl != null) {
            long elapsed = now - tl.startTick;
            runDueSteps(p, tl, elapsed);
            // 可能在 step 内部被新时间轴替换或被取消，核对引用后再清理
            if (TIMELINES.get(id) == tl && elapsed >= tl.totalTicks) {
                TIMELINES.remove(id);
            }
        }
        // 2. 推进自由控时慢刀蓄势
        ChargeState charge = CHARGES.get(id);
        if (charge != null) {
            int held = (int) (now - charge.startTick);
            int pct = Math.min(100, (int) (held * 100.0 / TojiRules.SLOW_FULL_CHARGE));
            if (held % 2 == 0) syncHud(p, TojiFx.HUD_CHARGE_UPDATE, 6, pct);
            if (!charge.flashedFull && held >= TojiRules.SLOW_FULL_CHARGE) {
                charge.flashedFull = true;
                broadcastWindup(p, p.position().add(0, 1.15, 0), horizontalLook(p),
                    TojiFx.WINDUP_FULL_FLASH, 6, 100);
                p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.TRIDENT_RETURN,
                    SoundSource.PLAYERS, 0.9f, 1.75f);
                p.displayClientMessage(Component.literal("满蓄就绪！松手爆发「天与绝断斩」/ 空格·J 虚晃变招")
                    .withStyle(ChatFormatting.RED), true);
            }
            if (held >= TojiRules.SLOW_MAX_CHARGE) {
                releaseCharge(p);
            }
        }
        // 3. 消费输入缓冲（冷却或上一段动作刚结束时自动顺延出招）
        CompoundTag d = Curse.data(p);
        long bufUntil = d.getLong(K_BUFFER_UNTIL);
        if (bufUntil != 0) {
            if (now > bufUntil) {
                d.remove(K_BUFFER_KIND);
                d.remove(K_BUFFER_UNTIL);
            } else if (!TIMELINES.containsKey(id) && !CHARGES.containsKey(id)) {
                int buffered = d.getInt(K_BUFFER_KIND);
                if (buffered == TojiRules.KIND_NORMAL_ATTACK) {
                    if (now >= d.getLong(K_NORMAL_LOCK)) {
                        d.remove(K_BUFFER_KIND);
                        d.remove(K_BUFFER_UNTIL);
                        normalAttack(p);
                    }
                } else if (!Curse.active(p, "TojiCooldown")) {
                    d.remove(K_BUFFER_KIND);
                    d.remove(K_BUFFER_UNTIL);
                    executeNow(p, buffered);
                }
            }
        }
    }

    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        long now = p.level().getGameTime();
        if (CharacterService.toji(p)) {
            tickBuffs(p);
            tickActionState(p, now);
            if (p.onGround() && !Curse.active(p, "TojiLeapLock")) Curse.data(p).remove("TojiAirUsed");
        }
        // 每 2 刻平滑恢复体术 + 清理到期破甲
        if (now % 2 == 0) {
            cleanupArmorBreaks(now);
            if (CharacterService.toji(p) && p.isAlive() && !Curse.active(p, "TojiRecoveryDelay")) {
                double max = maximum(p);
                double cur = stamina(p);
                if (cur < max) {
                    double next = Math.min(max, cur + TojiRules.recover(CharacterService.rank(p)) * 0.1);
                    Curse.data(p).putDouble("TojiStamina", next);
                    CharacterPackets.sync(p, false);
                }
            }
        }
        if (p.tickCount % 10 != 0) return;
        if (!(p instanceof NpcBridge.NpcActor)) attributes(p);
        if (!CharacterService.toji(p) || !p.isAlive()) return;
        CharacterPackets.sync(p, false);
    }

    @SubscribeEvent public static void fall(LivingFallEvent e) {
        if (e.getEntity() instanceof Player p && CharacterService.toji(p)) {
            e.setDistance(Math.max(0, e.getDistance() - 6 - TojiRules.rank(CharacterService.rank(p)) * 2));
        }
    }

    private TojiCombat() {}
}
