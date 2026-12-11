package character.gojo;

import character.CharacterPackets;
import cn.blockforge.generated.nnnnr1201forge2.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.*;

/**
 * 五条悟 · 无下限（服务端核心）。
 *
 * <p>作用范围：外圈 {@value #RADIUS} 格开始「无限减速」，内圈 {@value #STOP} 格完全停下；
 * 覆盖投掷物（箭、三叉戟、火球等）、物理体（下落方块、点燃的 TNT、掉落物、矿车/船等）与生物（含其他玩家）。
 * 对象首次朝玩家进入范围时记录其原始速度向量；在范围内按距离趋近于 0 减速并悬停（悬停期间不受重力下落）；
 * 生物向远离玩家方向移动不受限制；对象离开范围、关闭无下限、玩家死亡或切换角色时恢复原速度并清除记录。
 */
@Mod.EventBusSubscriber(modid = "jujutsu_kaisen_cursed_paths")
public final class Infinity {
    public static final int SKILL = 9;
    /** 兼容旧版客户端同步包号（size = 等级，0 = 关闭）。 */
    public static final int SYNC_KIND = 996;
    /** 无下限外圈减速半径与内圈完全停下半径（单位：格，按碰撞箱边缘距离计算）。 */
    public static final double RADIUS = 3.5;
    public static final double STOP = 0.6;
    public static final double COST_PER_SECOND = 250;
    public static final int STACK_TICKS = 500, IMMUNE_TICKS = 300, MAX_LEVEL = 200;

    private static final double STOP_FACTOR_THRESHOLD = 0.015;
    private static final double APPROACH_DOT_EPS = 0.005;

    private static final String K_ON = "GojoInfinity", K_LEVEL = "GojoInfinityLevel",
        K_NEXT = "GojoInfinityNext", K_IMMUNE = "GojoInfinityImmune", K_SEVERED = "GojoInfinitySevered";
    private static final UUID SPEED_ID = UUID.fromString("8c11a000-0000-4a11-9c00-00000000b001");
    private static final UUID DAMAGE_ID = UUID.fromString("8c11a000-0000-4a11-9c00-00000000b002");

    private enum Kind { PROJECTILE, PHYSICS, LIVING }

    /** 被无下限捕获的对象状态：记录进入时的原速度/重力/引信/加速度与实时位置。 */
    private static final class Held {
        final Kind kind;
        Vec3 origVel;
        Vec3 origPower;      // AbstractHurtingProjectile 的加速度向量
        boolean origNoGravity;
        int origFuse = -1;
        boolean locked;
        Vec3 lockedPos;
        Vec3 lastPos;        // 用于生物径向位移限制
        Vec3 lastSyncedPos;
        Vec3 lastSyncedVel;
        boolean lastSyncedLocked;
        long lastSeenTick;

        Held(Kind kind) {
            this.kind = kind;
        }
    }

    /** 开启者 UUID -> (被捕获实体 UUID -> Held 状态)。 */
    private static final Map<UUID, Map<UUID, Held>> HELD = new HashMap<>();
    /** 玩家上一 tick 位置，用于计算玩家自身移动速度。 */
    private static final Map<UUID, Vec3> PLAYER_PREV_POS = new HashMap<>();

    public static boolean active(Player p) {
        return p != null && p.isAlive() && Curse.data(p).getBoolean(K_ON);
    }

    public static int level(Player p) {
        return p == null ? 0 : Math.max(0, Math.min(MAX_LEVEL, Curse.data(p).getInt(K_LEVEL)));
    }

    public static double cooldownMul(Player p) {
        return 1 + 0.06 * level(p);
    }

    private static boolean immune(Player p) {
        return Curse.data(p).getLong(K_IMMUNE) > p.level().getGameTime();
    }

    // ------------------------------------------------------------ 开关与生命周期

    public static void toggle(ServerPlayer p) {
        if (!GojoPlayer.unlocked(p)) {
            p.displayClientMessage(Component.literal("尚未觉醒六眼"), true);
            return;
        }
        var data = Curse.data(p);
        boolean on = !data.getBoolean(K_ON);
        if (on && data.getLong(K_SEVERED) > p.level().getGameTime()) {
            p.displayClientMessage(Component.literal("无下限已被斩断，暂无法展开"), true);
            return;
        }
        data.putBoolean(K_ON, on);
        data.putLong(K_IMMUNE, 0);
        if (on) {
            if (!immune(p)) data.putInt(K_LEVEL, Math.max(1, data.getInt(K_LEVEL)));
            data.putLong(K_NEXT, p.level().getGameTime() + STACK_TICKS);
            PLAYER_PREV_POS.put(p.getUUID(), p.position());
            p.displayClientMessage(Component.literal("无下限：展开（半径 " + RADIUS + " 格 · 每秒 250 咒力）"), true);
            p.level().playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.1f, 1.85f);
            applyDebuff(p);
            sync(p);
        } else {
            shutdown(p, "无下限：收起");
        }
    }

    private static void shutdown(ServerPlayer p, String message) {
        Curse.data(p).putBoolean(K_ON, false);
        restoreAll(p);
        PLAYER_PREV_POS.remove(p.getUUID());
        applyDebuff(p);
        sync(p);
        if (message != null) p.displayClientMessage(Component.literal(message), true);
    }

    /** 反转术式解除：清空混乱的思绪等级并给 15 秒免疫。 */
    public static void onReverse(ServerPlayer p) {
        var data = Curse.data(p);
        data.putInt(K_LEVEL, 0);
        data.putLong(K_IMMUNE, p.level().getGameTime() + IMMUNE_TICKS);
        data.putLong(K_NEXT, p.level().getGameTime() + STACK_TICKS);
        applyDebuff(p);
        sync(p);
        p.displayClientMessage(Component.literal("反转术式：混乱的思绪已清除，15 秒内不再积累"), true);
    }

    /** 天逆鉾 / 来栖华：无下限强制关闭 3 秒。 */
    public static void sever(ServerPlayer p) {
        Curse.data(p).putLong(K_SEVERED, p.level().getGameTime() + 60);
        if (active(p)) shutdown(p, "天逆鉾：无下限被斩断（3 秒）");
    }

    /** 切换角色或外部重置时调用：彻底关闭并释放所有被停住的对象。 */
    public static void clear(ServerPlayer p) {
        if (p == null) return;
        Curse.data(p).putBoolean(K_ON, false);
        Curse.data(p).putInt(K_LEVEL, 0);
        restoreAll(p);
        PLAYER_PREV_POS.remove(p.getUUID());
        applyDebuff(p);
        sync(p);
    }

    /** 向同维度全体客户端同步某位玩家的无下限状态（含多人联机支持）。 */
    private static void sync(ServerPlayer p) {
        if (p == null || p instanceof net.minecraftforge.common.util.FakePlayer) return;
        int lv = active(p) ? Math.max(1, level(p)) : 0;
        var pkt = new CharacterPackets.InfinityState(p.getId(), lv, (float) RADIUS, (float) STOP);
        Network.CHANNEL.send(PacketDistributor.DIMENSION.with(() -> p.serverLevel().dimension()), pkt);
        // 兼容旧版 Client.receive(SYNC_KIND)
        Network.sendTo(p, new Network.Effect(SYNC_KIND, p.getId(), p.position(), Vec3.ZERO, lv, 0, 0));
    }

    private static void syncTo(ServerPlayer viewer, ServerPlayer owner) {
        if (viewer == null || owner == null || viewer instanceof net.minecraftforge.common.util.FakePlayer) return;
        int lv = active(owner) ? Math.max(1, level(owner)) : 0;
        var pkt = new CharacterPackets.InfinityState(owner.getId(), lv, (float) RADIUS, (float) STOP);
        Network.CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), pkt);
    }

    private static void syncHeld(Entity entity, boolean active, boolean locked, Vec3 pos, Vec3 vel) {
        if (!(entity.level() instanceof ServerLevel)) return;
        var pkt = new CharacterPackets.InfinityHeld(
            entity.getId(), active, locked,
            pos.x, pos.y, pos.z,
            vel.x, vel.y, vel.z
        );
        Network.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), pkt);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && (active(p) || HELD.containsKey(p.getUUID()))) {
            shutdown(p, null);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            restoreAll(p);
            PLAYER_PREV_POS.remove(p.getUUID());
            // 通知同维度其他玩家移除该玩家的无下限状态
            var pkt = new CharacterPackets.InfinityState(p.getId(), 0, (float) RADIUS, (float) STOP);
            Network.CHANNEL.send(PacketDistributor.DIMENSION.with(() -> p.serverLevel().dimension()), pkt);
        }
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            if (active(p) || HELD.containsKey(p.getUUID())) {
                shutdown(p, "切换维度：无下限已收起");
            }
            for (ServerPlayer other : p.serverLevel().players()) {
                if (active(other)) syncTo(p, other);
            }
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            if (active(p)) sync(p);
            for (ServerPlayer other : p.serverLevel().players()) {
                if (other != p && active(other)) syncTo(p, other);
            }
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking e) {
        if (e.getEntity() instanceof ServerPlayer viewer && e.getTarget() instanceof ServerPlayer target) {
            if (active(target)) syncTo(viewer, target);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent e) {
        HELD.clear();
        PLAYER_PREV_POS.clear();
    }

    // ------------------------------------------------------------ 主循环

    /** 实体 tick 之前先行减速/定格，防止高速投掷物或物理体穿透命中。 */
    @SubscribeEvent
    public static void levelTickStart(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.START || !(e.level instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        for (ServerPlayer p : level.players()) {
            if (active(p)) {
                zone(p, now, true);
            }
        }
    }

    /** 实体 tick 之后执行后置锁位、扣咒力、状态同步与过期清理。 */
    @SubscribeEvent
    public static void serverTickEnd(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || e.getServer() == null) return;
        long now = e.getServer().overworld().getGameTime();
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            boolean on = active(p);
            if (!on) {
                if (HELD.containsKey(p.getUUID())) restoreAll(p);
                PLAYER_PREV_POS.remove(p.getUUID());
                continue;
            }
            if (Curse.data(p).getLong(K_SEVERED) > now) {
                shutdown(p, null);
                continue;
            }
            if (!Curse.spend(p, COST_PER_SECOND / 20.0)) {
                shutdown(p, "咒力耗尽：无下限解除");
                continue;
            }
            // 混乱的思绪：每 25 秒 +1 级
            if (!immune(p) && Curse.data(p).getLong(K_NEXT) <= now) {
                int lv = Math.min(MAX_LEVEL, level(p) + 1);
                Curse.data(p).putInt(K_LEVEL, lv);
                Curse.data(p).putLong(K_NEXT, now + STACK_TICKS);
                applyDebuff(p);
                p.displayClientMessage(Component.literal("混乱的思绪 " + lv + " 级：伤害/移速下降，冷却变长"), true);
                sync(p);
            }
            zone(p, now, false);
            PLAYER_PREV_POS.put(p.getUUID(), p.position());
            if (now % 20 == 0) sync(p);
        }
        // 清理已下线玩家的残留映射，防止内存泄漏
        HELD.keySet().removeIf(id -> e.getServer().getPlayerList().getPlayer(id) == null);
        PLAYER_PREV_POS.keySet().removeIf(id -> e.getServer().getPlayerList().getPlayer(id) == null);
    }

    /** 兜底：防止极高速投掷物在单 tick 内直接触发命中。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onProjectileImpact(ProjectileImpactEvent e) {
        Projectile proj = e.getProjectile();
        if (!(proj.level() instanceof ServerLevel level) || level.isClientSide) return;
        for (ServerPlayer p : level.players()) {
            if (!active(p)) continue;
            if (p.equals(proj.getOwner())) continue;
            if (edge(p.getBoundingBox(), proj.getBoundingBox()) > RADIUS + 0.5) continue;
            e.setCanceled(true);
            Map<UUID, Held> held = HELD.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
            Held h = held.computeIfAbsent(proj.getUUID(), k -> capture(proj, Kind.PROJECTILE, level.getGameTime()));
            h.locked = true;
            h.lockedPos = proj.position();
            h.lastSeenTick = level.getGameTime();
            applyHardStop(proj, h);
            return;
        }
    }

    // ------------------------------------------------------------ 范围物理计算

    private static void zone(ServerPlayer p, long now, boolean preTick) {
        ServerLevel level = p.serverLevel();
        AABB pBox = p.getBoundingBox();
        Vec3 pCenter = pBox.getCenter();
        Vec3 pPrev = PLAYER_PREV_POS.getOrDefault(p.getUUID(), p.position());
        Vec3 pVel = p.position().subtract(pPrev);

        Map<UUID, Held> held = HELD.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        Set<UUID> seen = new HashSet<>();

        // 扫描略大于 RADIUS 的区域，以便提前捕获高速投掷物防止穿透
        AABB scan = pBox.inflate(RADIUS + 3.5);
        List<Entity> candidates = level.getEntities(p, scan, t ->
            t.isAlive() && !t.isRemoved() && t != p && !t.isSpectator()
        );

        for (Entity entity : candidates) {
            if (shouldIgnore(p, entity)) continue;

            Kind kind = classify(entity);
            AABB eBox = entity.getBoundingBox();
            double dist = edge(pBox, eBox);
            Held state = held.get(entity.getUUID());

            // 高速投掷物防穿透：本 tick 轨迹会穿过 RADIUS 球面时提前捕获
            if (dist > RADIUS) {
                if (state == null && kind == Kind.PROJECTILE && preTick && willEnterSphere(entity, pCenter, RADIUS + pBox.getXsize() * 0.5)) {
                    dist = RADIUS;
                } else {
                    continue;
                }
            }

            Vec3 eCenter = eBox.getCenter();
            Vec3 toPlayer = pCenter.subtract(eCenter);
            double toLen = toPlayer.length();
            Vec3 dirToPlayer = toLen > 1e-6 ? toPlayer.scale(1.0 / toLen) : new Vec3(0, 1, 0);
            Vec3 vel = entity.getDeltaMovement();

            if (kind == Kind.LIVING) {
                handleLiving(p, (LivingEntity) entity, held, seen, state, dist, dirToPlayer, vel, now, preTick);
            } else {
                handleNonLiving(p, entity, kind, held, seen, state, dist, pCenter, eCenter, dirToPlayer, vel, pVel, now, preTick);
            }
        }

        // 仅在后置阶段（或每轮扫描后）释放离开范围或已失效的实体
        if (!preTick) {
            Iterator<Map.Entry<UUID, Held>> it = held.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, Held> entry = it.next();
                if (seen.contains(entry.getKey())) continue;
                Entity entity = level.getEntity(entry.getKey());
                if (entity != null && entity.isAlive() && !entity.isRemoved()) {
                    restore(entity, entry.getValue());
                }
                it.remove();
            }
        }
    }

    private static boolean shouldIgnore(ServerPlayer owner, Entity entity) {
        if (entity instanceof ExperienceOrb) return true;
        if (entity instanceof AreaEffectCloud) return true;
        // 排除玩家自己发射的投掷物
        if (entity instanceof Projectile proj) {
            if (owner.equals(proj.getOwner())) return true;
            if (proj instanceof AbstractArrow arrow && arrow.onGround() && arrow.getDeltaMovement().lengthSqr() < 1e-4) return true;
        }
        return false;
    }

    private static Kind classify(Entity entity) {
        if (entity instanceof Projectile) return Kind.PROJECTILE;
        if (entity instanceof LivingEntity) return Kind.LIVING;
        return Kind.PHYSICS;
    }

    /** 处理投掷物与物理体（下落方块、点燃 TNT、掉落物、矿车、船等）。 */
    private static void handleNonLiving(
        ServerPlayer p, Entity entity, Kind kind,
        Map<UUID, Held> held, Set<UUID> seen, Held state,
        double dist, Vec3 pCenter, Vec3 eCenter, Vec3 dirToPlayer,
        Vec3 vel, Vec3 pVel, long now, boolean preTick
    ) {
        // 首次进入范围：仅捕获朝玩家方向运动的对象（含头顶正上方正在下落的方块/TNT）
        if (state == null) {
            Vec3 relVel = vel.subtract(pVel);
            boolean approaching = relVel.dot(dirToPlayer) > APPROACH_DOT_EPS || vel.dot(dirToPlayer) > APPROACH_DOT_EPS;
            boolean fallingAbove = kind == Kind.PHYSICS && !entity.isNoGravity()
                && eCenter.y > pCenter.y - 0.1
                && (entity instanceof FallingBlockEntity || entity instanceof PrimedTnt || vel.y < -0.01);
            if (!approaching && !fallingAbove) return;
            state = capture(entity, kind, now);
            held.put(entity.getUUID(), state);
        }

        seen.add(entity.getUUID());
        state.lastSeenTick = now;

        // 防止下落方块在悬停期间因存活超时自动破碎
        if (entity instanceof FallingBlockEntity fb && fb.time > 20) {
            fb.time = 20;
        }
        // 冻结点燃 TNT 的引信倒计时
        if (entity instanceof PrimedTnt tnt && state.origFuse > 0) {
            tnt.setFuse(state.origFuse);
        }

        double factor = slowFactor(dist, 3.0);
        boolean shouldStop = dist <= STOP || factor < STOP_FACTOR_THRESHOLD;

        if (shouldStop) {
            if (!state.locked) {
                state.locked = true;
                state.lockedPos = entity.position();
            }
            applyHardStop(entity, state);
            return;
        }

        // 逐渐减速阶段（STOP < dist <= RADIUS）：解除锁位，按 factor 缩放原速度
        state.locked = false;
        state.lockedPos = null;
        entity.setNoGravity(true);
        entity.fallDistance = 0;

        Vec3 baseVel = state.origVel;
        // 刚生成的下落方块/TNT 初始速度可能接近 0，为其保留向下的重力趋近速度以便呈现减速过程
        if (kind == Kind.PHYSICS && !state.origNoGravity && baseVel.lengthSqr() < 0.0025) {
            baseVel = new Vec3(baseVel.x, -0.35, baseVel.z);
            state.origVel = baseVel;
        }

        Vec3 targetVel = baseVel.scale(factor);
        entity.setDeltaMovement(targetVel);
        if (entity instanceof AbstractHurtingProjectile hp && state.origPower != null) {
            hp.xPower = state.origPower.x * factor;
            hp.yPower = state.origPower.y * factor;
            hp.zPower = state.origPower.z * factor;
        }

        if (!preTick) {
            maybeSyncHeld(entity, state, false, entity.position(), targetVel);
        }
    }

    /** 处理生物（Mob / LivingEntity / 其他玩家）：仅阻止朝向玩家靠近，向远离方向移动完全不受限制。 */
    private static void handleLiving(
        ServerPlayer p, LivingEntity living,
        Map<UUID, Held> held, Set<UUID> seen, Held state,
        double dist, Vec3 dirToPlayer, Vec3 vel, long now, boolean preTick
    ) {
        if (living instanceof Creeper creeper) {
            creeper.setSwellDir(-1);
        }

        Vec3 curPos = living.position();
        double vIn = vel.dot(dirToPlayer);
        double stepIn = state != null && state.lastPos != null
            ? curPos.subtract(state.lastPos).dot(dirToPlayer)
            : 0.0;

        boolean movingAway = vIn < -0.01 && stepIn <= 0.002;

        if (state == null) {
            // 仅当生物朝玩家靠近或已贴近停止圈时才记录
            if (vIn <= APPROACH_DOT_EPS && dist > STOP + 0.15) return;
            state = capture(living, Kind.LIVING, now);
            state.lastPos = curPos;
            held.put(living.getUUID(), state);
        }

        seen.add(living.getUUID());
        state.lastSeenTick = now;

        // 生物向远离玩家方向移动：不限制，允许自由离开
        if (movingAway) {
            state.locked = false;
            state.lastPos = curPos;
            if (!preTick && state.lastSyncedLocked) {
                state.lastSyncedLocked = false;
                syncHeld(living, false, false, curPos, vel);
            }
            return;
        }

        double factor = slowFactor(dist, 2.5);
        boolean atStop = dist <= STOP || factor < STOP_FACTOR_THRESHOLD;

        // 1) 速度层面：只衰减朝向玩家的径向速度分量，保留切向与远离分量
        Vec3 adjustedVel = vel;
        if (vIn > 0) {
            double remove = atStop ? vIn : vIn * (1.0 - factor);
            adjustedVel = vel.subtract(dirToPlayer.scale(remove));
            living.setDeltaMovement(adjustedVel);
            living.hurtMarked = true;
        }

        // 2) 位置层面（对抗 Mob AI 寻路步进）：在后置 tick 检查实际靠近步长，超出允许比例则退回径向多余位移
        if (!preTick && state.lastPos != null && stepIn > 0.001) {
            double allowedStep = atStop ? 0.0 : stepIn * factor;
            double excess = stepIn - allowedStep;
            if (excess > 0.001) {
                Vec3 corrected = curPos.subtract(dirToPlayer.scale(excess));
                if (living instanceof ServerPlayer other) {
                    // 其他玩家：平滑约束速度与水平位置，避免镜头剧烈闪烁
                    other.setDeltaMovement(adjustedVel);
                    other.hurtMarked = true;
                    if (atStop) {
                        other.teleportTo(other.serverLevel(), corrected.x, curPos.y, corrected.z, other.getYRot(), other.getXRot());
                    }
                } else {
                    living.setPos(corrected.x, corrected.y, corrected.z);
                    living.setDeltaMovement(adjustedVel);
                    living.hurtMarked = true;
                }
                curPos = living.position();
            }
        }

        // 空中扑向玩家的生物到达停下圈时，防止直接坠落到玩家身上
        if (atStop && !living.onGround() && !(living instanceof Player) && vIn >= -0.001) {
            living.setNoGravity(true);
            living.fallDistance = 0;
            living.setDeltaMovement(Vec3.ZERO);
            state.locked = true;
            state.lockedPos = curPos;
            if (!preTick) maybeSyncHeld(living, state, true, curPos, Vec3.ZERO);
        } else {
            if (state.locked) {
                living.setNoGravity(state.origNoGravity);
                state.locked = false;
            }
            if (!preTick && state.lastSyncedLocked) {
                state.lastSyncedLocked = false;
                syncHeld(living, false, false, curPos, living.getDeltaMovement());
            }
        }

        state.lastPos = curPos;
    }

    private static Held capture(Entity entity, Kind kind, long now) {
        Held h = new Held(kind);
        h.origVel = entity.getDeltaMovement();
        h.origNoGravity = entity.isNoGravity();
        h.lastPos = entity.position();
        h.lastSeenTick = now;
        if (entity instanceof AbstractHurtingProjectile hp) {
            h.origPower = new Vec3(hp.xPower, hp.yPower, hp.zPower);
        }
        if (entity instanceof PrimedTnt tnt) {
            h.origFuse = tnt.getFuse();
        }
        return h;
    }

    private static void applyHardStop(Entity entity, Held state) {
        Vec3 pos = state.lockedPos != null ? state.lockedPos : entity.position();
        entity.setNoGravity(true);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.fallDistance = 0;
        if (entity instanceof AbstractHurtingProjectile hp) {
            hp.xPower = 0;
            hp.yPower = 0;
            hp.zPower = 0;
        }
        if (entity.position().distanceToSqr(pos) > 1e-8) {
            entity.setPos(pos.x, pos.y, pos.z);
        }
        maybeSyncHeld(entity, state, true, pos, Vec3.ZERO);
    }

    private static void maybeSyncHeld(Entity entity, Held state, boolean locked, Vec3 pos, Vec3 vel) {
        boolean changed = state.lastSyncedPos == null
            || state.lastSyncedLocked != locked
            || state.lastSyncedPos.distanceToSqr(pos) > 1e-4
            || state.lastSyncedVel.distanceToSqr(vel) > 1e-4;
        if (changed) {
            state.lastSyncedPos = pos;
            state.lastSyncedVel = vel;
            state.lastSyncedLocked = locked;
            syncHeld(entity, true, locked, pos, vel);
        }
    }

    /** 对象离开范围或技能关闭：恢复原始速度/重力/加速度/引信并通知客户端释放。 */
    private static void restore(Entity entity, Held state) {
        entity.setNoGravity(state.origNoGravity);
        if (entity instanceof AbstractHurtingProjectile hp && state.origPower != null) {
            hp.xPower = state.origPower.x;
            hp.yPower = state.origPower.y;
            hp.zPower = state.origPower.z;
        }
        if (entity instanceof PrimedTnt tnt && state.origFuse > 0) {
            tnt.setFuse(state.origFuse);
        }
        Vec3 restoreVel = state.origVel != null ? state.origVel : Vec3.ZERO;
        if (state.kind == Kind.LIVING) {
            // 生物：如果之前被空中悬停，恢复原速度；地面步行生物恢复正常移动，不强行弹飞
            if (state.locked && restoreVel.lengthSqr() > 1e-4) {
                entity.setDeltaMovement(restoreVel);
                entity.hurtMarked = true;
            }
        } else {
            entity.setDeltaMovement(restoreVel);
            entity.hasImpulse = true;
            if (entity.level() instanceof ServerLevel sl) {
                sl.getChunkSource().broadcastAndSend(entity, new ClientboundSetEntityMotionPacket(entity));
            }
        }
        syncHeld(entity, false, false, entity.position(), entity.getDeltaMovement());
    }

    private static void restoreAll(ServerPlayer p) {
        Map<UUID, Held> held = HELD.remove(p.getUUID());
        if (held == null || held.isEmpty()) return;
        ServerLevel level = p.serverLevel();
        for (var entry : held.entrySet()) {
            Entity entity = level.getEntity(entry.getKey());
            if (entity != null && entity.isAlive() && !entity.isRemoved()) {
                restore(entity, entry.getValue());
            }
        }
    }

    /** 无限减速曲线：dist = RADIUS 时返回 1，dist <= STOP 时返回 0，越靠近衰减越剧烈。 */
    public static double slowFactor(double dist, double power) {
        if (dist <= STOP) return 0.0;
        if (dist >= RADIUS) return 1.0;
        double u = (dist - STOP) / (RADIUS - STOP);
        return Math.pow(u, power);
    }

    /** 线段与球体相交检测：防止高速箭/弹道单 tick 穿透无下限。 */
    private static boolean willEnterSphere(Entity entity, Vec3 center, double radius) {
        Vec3 start = entity.position();
        Vec3 vel = entity.getDeltaMovement();
        double lenSq = vel.lengthSqr();
        if (lenSq < 1e-6) return false;
        Vec3 toCenter = center.subtract(start);
        double t = Math.max(0.0, Math.min(1.0, toCenter.dot(vel) / lenSq));
        Vec3 closest = start.add(vel.scale(t));
        return closest.distanceToSqr(center) <= radius * radius;
    }

    // ------------------------------------------------------------ 伤害拦截

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hurt(LivingAttackEvent e) {
        if (e.getEntity().level().isClientSide || !(e.getEntity() instanceof ServerPlayer p)) return;
        if (blocked(p, e.getSource())) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hurtLate(LivingHurtEvent e) {
        if (e.getEntity().level().isClientSide || !(e.getEntity() instanceof ServerPlayer p)) return;
        if (e.getAmount() <= 0) return;
        if (blocked(p, e.getSource())) e.setCanceled(true);
    }

    private static boolean blocked(ServerPlayer p, DamageSource source) {
        if (!active(p)) return false;
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE) || source.is(net.minecraft.tags.DamageTypeTags.IS_FREEZING)) {
            return shieldFeedback(p, null);
        }
        if (p.getPersistentData().getBoolean("SukunaWorldSlashHit")) return false;
        LivingEntity attacker = source.getEntity() instanceof LivingEntity living ? living : null;
        if (attacker != null && isTenka(attacker)) {
            sever(p);
            p.level().playSound(null, p.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.2f, .6f);
            return false;
        }
        if (attacker != null && DomainAmplification.active(attacker)) return false;
        Vec3 center = p.getBoundingBox().getCenter();
        boolean melee = attacker != null && source.getDirectEntity() == attacker;
        if (melee) {
            if (bodyDist(attacker, center) > 6.0) return false;
            return shieldFeedback(p, attacker);
        }
        if (attacker != null) {
            if (bodyDist(attacker, center) <= 6.0) return shieldFeedback(p, attacker);
            if (source.is(DamageTypes.MAGIC)
                || source.is(DamageTypes.INDIRECT_MAGIC)
                || source.is(DamageTypes.SONIC_BOOM)
                || source.is(DamageTypes.WITHER)
                || source.is(DamageTypes.DRAGON_BREATH)) {
                return shieldFeedback(p, attacker);
            }
            return false;
        }
        Vec3 at = source.getSourcePosition();
        if (at != null) {
            if (edge(p.getBoundingBox(), point(at)) > RADIUS + 1.0) return false;
            return shieldFeedback(p, null);
        }
        if (source.is(DamageTypes.STARVE) || source.is(DamageTypes.FELL_OUT_OF_WORLD)) return false;
        return shieldFeedback(p, null);
    }

    private static boolean shieldFeedback(ServerPlayer p, LivingEntity attacker) {
        p.level().playSound(null, p.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.8f, 1.35f);
        if (attacker instanceof ServerPlayer other) {
            other.displayClientMessage(Component.literal("无下限：攻击被无限减速挡下（需要领域展延）"), true);
        }
        return true;
    }

    // ------------------------------------------------------------ 混乱的思绪

    private static void applyDebuff(ServerPlayer p) {
        int lv = active(p) ? level(p) : 0;
        AttributeInstance move = p.getAttribute(Attributes.MOVEMENT_SPEED);
        AttributeInstance damage = p.getAttribute(Attributes.ATTACK_DAMAGE);
        if (move != null) {
            if (move.getModifier(SPEED_ID) != null) move.removeModifier(SPEED_ID);
            if (lv > 0) move.addTransientModifier(new AttributeModifier(SPEED_ID, "混乱的思绪", 1.0 / (1 + .06 * lv) - 1, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        if (damage != null) {
            if (damage.getModifier(DAMAGE_ID) != null) damage.removeModifier(DAMAGE_ID);
            if (lv > 0) damage.addTransientModifier(new AttributeModifier(DAMAGE_ID, "混乱的思绪", 1.0 / (1 + .08 * lv) - 1, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }

    private static boolean isTenka(LivingEntity entity) {
        for (var hand : net.minecraft.world.InteractionHand.values()) {
            var stack = entity.getItemInHand(hand);
            if (stack.isEmpty()) continue;
            var key = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (key == null) continue;
            String id = key.getPath();
            if (id.equals("tenka_spear") || id.equals("tenka")) return true;
        }
        return false;
    }

    // ------------------------------------------------------------ 兼容 Network.send 钩子

    /**
     * 保留给 {@link Network#send} / {@link Network#sendTo} 的兼容钩子。
     * 特效粒子减速与恢复已统一交给客户端实时引擎处理，这里直接透传以便客户端能看到特效进入、减速并离开恢复。
     */
    public static Network.Effect deflect(ServerLevel level, Network.Effect effect) {
        return effect;
    }

    // ------------------------------------------------------------ 几何工具

    private static AABB point(Vec3 v) { return new AABB(v, v).inflate(.05); }

    public static double bodyDist(LivingEntity e, Vec3 at) {
        double half = e.getBbWidth() * 0.5;
        double bottom = e.getY() + half;
        double top = e.getY() + e.getBbHeight() - half;
        if (top < bottom) top = bottom;
        double y = Math.max(bottom, Math.min(top, at.y));
        double dx = at.x - e.getX(), dy = at.y - y, dz = at.z - e.getZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz) - half;
    }

    public static double edge(AABB a, AABB b) {
        double dx = Math.max(0, Math.max(a.minX - b.maxX, b.minX - a.maxX));
        double dy = Math.max(0, Math.max(a.minY - b.maxY, b.minY - a.maxY));
        double dz = Math.max(0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private Infinity() {}
}
