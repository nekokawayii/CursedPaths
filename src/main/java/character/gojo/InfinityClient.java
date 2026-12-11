package character.gojo;

import character.CharacterPackets;
import cn.blockforge.generated.nnnnr1201forge2.Network;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/**
 * 五条悟 · 无下限（客户端专用）。
 *
 * <p>由 {@code CharacterClient.install()} 显式接线，不加 {@code @Mod.EventBusSubscriber}，
 * 专用服务端绝不会加载本类。负责：
 * <ol>
 *   <li>多人同步：维护维度内所有开启无下限的玩家状态；</li>
 *   <li>实体防抖动：接收服务端 {@code InfinityHeld} 状态，锁定客户端实体插值位置；</li>
 *   <li>客户端特效减速与恢复：实时拦截原版粒子与 Photon（含 {@code fx/*.fx}）粒子，无限减速至停下，离开范围后恢复原方向原速度；</li>
 *   <li>周身特效：环绕粒子 + 3D 半透明空间屏障球壳（{@code gojo_infinity_barrier}）+ 屏幕空间折射扭曲（{@code gojo_infinity_distortion}）。</li>
 * </ol>
 */
public final class InfinityClient {
    private static final float VISUAL_BARRIER_RADIUS = 1.45f;
    private static final int MAX_DISTORTION_FIELDS = 4;
    private static final int MAX_PARTICLE_HOLD_TICKS = 600;
    private static final DustParticleOptions AURA_DUST_CYAN = new DustParticleOptions(new Vector3f(0.45f, 0.85f, 1.0f), 0.72f);
    private static final DustParticleOptions AURA_DUST_WHITE = new DustParticleOptions(new Vector3f(0.88f, 0.96f, 1.0f), 0.52f);

    private record FieldState(int level, double radius, double stopRadius) {}

    private static final class HeldEntityState {
        boolean locked;
        double x, y, z;
        double vx, vy, vz;
        boolean origNoGravity;
        boolean recordedGravity;
    }

    private static final class VanillaParticleState {
        double origXd, origYd, origZd;
        float origGravity;
        boolean locked;
        double lockX, lockY, lockZ;
        int savedAge;
        int holdTicks;
        boolean seenThisTick;
    }

    private static final class PhotonParticleState {
        float origVx, origVy, origVz;
        boolean locked;
        float lockLx, lockLy, lockLz;
        int savedAge;
        int holdTicks;
        boolean seenThisTick;
    }

    private static boolean installed;
    private static Object currentWorld;
    private static long clientTick;

    /** playerId -> 活跃无下限状态（多人支持）。 */
    private static final Map<Integer, FieldState> FIELDS = new HashMap<>();
    /** entityId -> 客户端防抖动同步状态。 */
    private static final Map<Integer, HeldEntityState> HELD_ENTITIES = new HashMap<>();
    /** 被减速/悬停的原版粒子（IdentityHashMap，每 tick 清理 removed）。 */
    private static final IdentityHashMap<Particle, VanillaParticleState> HELD_VANILLA = new IdentityHashMap<>();
    /** 被减速/悬停的 Photon TileParticle。 */
    private static final IdentityHashMap<Object, PhotonParticleState> HELD_PHOTON = new IdentityHashMap<>();
    /** 无下限自身生成的周身环绕粒子，避免被自己停住。 */
    private static final Set<Particle> OWN_PARTICLES = Collections.newSetFromMap(new IdentityHashMap<>());

    // 着色器与后处理 FBO
    private static ShaderInstance barrierShader;
    private static ShaderInstance distortionShader;
    private static TextureTarget sceneTarget;
    private static Matrix4f worldView;
    private static Matrix4f worldProjection;
    private static boolean shaderWarned;
    private static boolean externalFboNoted;

    // 反射缓存（原版粒子引擎与 Photon）
    private static boolean vanillaInit;
    private static Field fEngineParticles;
    private static Field fX, fY, fZ, fXo, fYo, fZo, fXd, fYd, fZd, fGravity, fAge, fLifetime, fRemoved;

    private static boolean photonInit;
    private static Class<?> cPhotonEmitter;
    private static Method mEmitterGetParticles;
    private static Class<?> cTileParticle;
    private static Method mTpWorldPos, mTpLocalPos, mTpSetLocalPos, mTpGetInternalVel, mTpSetInternalVel, mTpGetRealVel, mTpGetAge, mTpSetAge, mTpIsRemoved;

    private InfinityClient() {}

    // ------------------------------------------------------------ 接线与生命周期

    public static void install() {
        if (installed) return;
        installed = true;
        CharacterPackets.infinityStateReceiver = InfinityClient::onStatePacket;
        CharacterPackets.infinityHeldReceiver = InfinityClient::onHeldPacket;

        var modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(InfinityClient::registerShaders);

        var gameBus = MinecraftForge.EVENT_BUS;
        gameBus.addListener(InfinityClient::onClientTick);
        gameBus.addListener(InfinityClient::onRenderTick);
        gameBus.addListener(EventPriority.LOWEST, InfinityClient::onRenderLevel);
        gameBus.addListener(InfinityClient::onLogout);
    }

    /** 兼容旧版 Client.java 的单玩家同步入口。 */
    public static void set(int value) {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        onStatePacket(new CharacterPackets.InfinityState(mc.player.getId(), value, (float) Infinity.RADIUS, (float) Infinity.STOP));
    }

    public static boolean active() {
        var mc = Minecraft.getInstance();
        return mc.player != null && FIELDS.containsKey(mc.player.getId());
    }

    /** 兼容旧版 Client.java 钩子：透传网络特效包，交由客户端粒子引擎实时减速与恢复。 */
    public static Network.Effect deflect(Network.Effect e) {
        return e;
    }

    public static void clear() {
        releaseAllParticles();
        FIELDS.clear();
        HELD_ENTITIES.clear();
        OWN_PARTICLES.clear();
        currentWorld = null;
        worldView = null;
        worldProjection = null;
        externalFboNoted = false;
        if (sceneTarget != null) {
            sceneTarget.destroyBuffers();
            sceneTarget = null;
        }
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        clear();
    }

    private static void onStatePacket(CharacterPackets.InfinityState pkt) {
        if (pkt.level() <= 0) {
            FIELDS.remove(pkt.playerId());
            if (FIELDS.isEmpty()) {
                releaseAllParticles();
            }
        } else {
            double r = pkt.radius() > 0.1f ? pkt.radius() : Infinity.RADIUS;
            double stop = pkt.stopRadius() > 0.05f ? pkt.stopRadius() : Infinity.STOP;
            FIELDS.put(pkt.playerId(), new FieldState(pkt.level(), r, stop));
        }
    }

    private static void onHeldPacket(CharacterPackets.InfinityHeld pkt) {
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (!pkt.active()) {
            HeldEntityState prev = HELD_ENTITIES.remove(pkt.entityId());
            if (level != null) {
                Entity entity = level.getEntity(pkt.entityId());
                if (entity != null) {
                    if (prev != null && prev.recordedGravity) {
                        entity.setNoGravity(prev.origNoGravity);
                    }
                    entity.setDeltaMovement(pkt.vx(), pkt.vy(), pkt.vz());
                }
            }
            return;
        }
        HeldEntityState state = HELD_ENTITIES.computeIfAbsent(pkt.entityId(), k -> new HeldEntityState());
        if (!state.recordedGravity && level != null) {
            Entity entity = level.getEntity(pkt.entityId());
            if (entity != null) {
                state.origNoGravity = entity.isNoGravity();
                state.recordedGravity = true;
            }
        }
        state.locked = pkt.locked();
        state.x = pkt.x();
        state.y = pkt.y();
        state.z = pkt.z();
        state.vx = pkt.vx();
        state.vy = pkt.vy();
        state.vz = pkt.vz();
        if (level != null) {
            Entity entity = level.getEntity(pkt.entityId());
            if (entity != null) applyHeldEntity(entity, state);
        }
    }

    // ------------------------------------------------------------ 客户端 Tick

    private static void onClientTick(TickEvent.ClientTickEvent e) {
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != currentWorld) {
            clear();
            currentWorld = level;
        }
        if (level == null || mc.isPaused()) return;

        // 无论 START / END，都保持被停住实体的客户端位置与速度同步，消除抖动与回弹
        tickHeldEntities(level);

        if (e.phase != TickEvent.Phase.END) return;
        clientTick++;

        // 清理已移除或死亡的开启者
        List<ActiveOwner> owners = collectActiveOwners(level);
        if (owners.isEmpty()) {
            if (!HELD_VANILLA.isEmpty() || !HELD_PHOTON.isEmpty()) {
                releaseAllParticles();
            }
            OWN_PARTICLES.clear();
            return;
        }

        // 1. 生成周身环绕粒子
        for (ActiveOwner owner : owners) {
            spawnAuraParticles(level, owner.player);
        }

        // 2. 扫描并更新原版粒子与 Photon（fx/*.fx）粒子
        tickParticles(owners);
    }

    private record ActiveOwner(LivingEntity player, AABB box, Vec3 center, double radius, double stop) {}

    private static List<ActiveOwner> collectActiveOwners(ClientLevel level) {
        if (FIELDS.isEmpty()) return List.of();
        List<ActiveOwner> list = new ArrayList<>(FIELDS.size());
        Iterator<Map.Entry<Integer, FieldState>> it = FIELDS.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            Entity ent = level.getEntity(entry.getKey());
            if (ent instanceof LivingEntity p && p.isAlive() && !p.isRemoved()) {
                AABB box = p.getBoundingBox();
                list.add(new ActiveOwner(p, box, box.getCenter(), entry.getValue().radius(), entry.getValue().stopRadius()));
            }
        }
        return list;
    }

    private static void tickHeldEntities(ClientLevel level) {
        if (HELD_ENTITIES.isEmpty()) return;
        Iterator<Map.Entry<Integer, HeldEntityState>> it = HELD_ENTITIES.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            Entity entity = level.getEntity(entry.getKey());
            if (entity == null || !entity.isAlive() || entity.isRemoved()) {
                it.remove();
                continue;
            }
            applyHeldEntity(entity, entry.getValue());
        }
    }

    private static void applyHeldEntity(Entity entity, HeldEntityState state) {
        entity.setNoGravity(true);
        if (state.locked) {
            entity.setDeltaMovement(Vec3.ZERO);
            entity.setPos(state.x, state.y, state.z);
            entity.xo = state.x;
            entity.yo = state.y;
            entity.zo = state.z;
            entity.xOld = state.x;
            entity.yOld = state.y;
            entity.zOld = state.z;
            entity.fallDistance = 0;
        } else {
            entity.setDeltaMovement(state.vx, state.vy, state.vz);
            double dx = entity.getX() - state.x;
            double dy = entity.getY() - state.y;
            double dz = entity.getZ() - state.z;
            if (dx * dx + dy * dy + dz * dz > 0.16) {
                entity.setPos(state.x, state.y, state.z);
            }
        }
    }

    // ------------------------------------------------------------ 周身环绕粒子

    private static void spawnAuraParticles(ClientLevel level, LivingEntity player) {
        var mc = Minecraft.getInstance();
        ParticleEngine engine = mc.particleEngine;
        Vec3 center = player.getBoundingBox().getCenter();
        double baseAngle = (clientTick * 0.14) + (player.getId() * 1.7);

        // 两条交错倾角的轨道光点，围绕玩家柔和环绕
        for (int i = 0; i < 2; i++) {
            double angle = baseAngle + i * Math.PI;
            double r = VISUAL_BARRIER_RADIUS * (0.86 + 0.14 * Math.sin(clientTick * 0.08 + i * 2.1));
            double tilt = (i == 0 ? 0.45 : -0.45);
            double ox = Math.cos(angle) * r;
            double oz = Math.sin(angle) * r;
            double oy = Math.sin(angle + i * 1.3) * r * tilt;

            // 切向微速度，呈环绕流光
            double vx = -Math.sin(angle) * 0.035;
            double vz = Math.cos(angle) * 0.035;
            double vy = Math.cos(angle + i * 1.3) * 0.015 * tilt;

            Particle pt = engine.createParticle(
                i == 0 ? AURA_DUST_CYAN : AURA_DUST_WHITE,
                center.x + ox, center.y + oy, center.z + oz,
                vx, vy, vz
            );
            if (pt != null) OWN_PARTICLES.add(pt);
        }

        // 每 3 tick 点缀一颗晶白星芒粒子
        if ((clientTick + player.getId()) % 3 == 0) {
            double theta = level.random.nextDouble() * Math.PI * 2.0;
            double phi = (level.random.nextDouble() - 0.5) * Math.PI * 0.85;
            double r = VISUAL_BARRIER_RADIUS * (0.92 + level.random.nextDouble() * 0.14);
            double ox = Math.cos(theta) * Math.cos(phi) * r;
            double oy = Math.sin(phi) * r;
            double oz = Math.sin(theta) * Math.cos(phi) * r;
            Particle spark = engine.createParticle(
                ParticleTypes.END_ROD,
                center.x + ox, center.y + oy, center.z + oz,
                -Math.sin(theta) * 0.018, 0.008, Math.cos(theta) * 0.018
            );
            if (spark != null) {
                spark.setLifetime(14);
                OWN_PARTICLES.add(spark);
            }
        }
    }

    // ------------------------------------------------------------ 原版粒子 + Photon 粒子减速与恢复

    @SuppressWarnings("unchecked")
    private static void tickParticles(List<ActiveOwner> owners) {
        initVanillaReflection();
        if (fEngineParticles == null || fX == null || fXd == null) return;
        initPhotonReflection();

        // 标记所有已跟踪粒子为本 tick 未见到
        for (VanillaParticleState s : HELD_VANILLA.values()) s.seenThisTick = false;
        for (PhotonParticleState s : HELD_PHOTON.values()) s.seenThisTick = false;

        Map<ParticleRenderType, Queue<Particle>> map;
        try {
            map = (Map<ParticleRenderType, Queue<Particle>>) fEngineParticles.get(Minecraft.getInstance().particleEngine);
        } catch (Throwable t) {
            return;
        }
        if (map == null || map.isEmpty()) return;

        for (Queue<Particle> queue : map.values()) {
            if (queue == null || queue.isEmpty()) continue;
            for (Particle p : queue) {
                if (p == null || OWN_PARTICLES.contains(p)) continue;
                if (cPhotonEmitter != null && cPhotonEmitter.isInstance(p)) {
                    processPhotonEmitter(p, owners);
                } else {
                    processVanillaParticle(p, owners);
                }
            }
        }

        // 释放离开范围的原版粒子，恢复原速度与重力
        Iterator<Map.Entry<Particle, VanillaParticleState>> vit = HELD_VANILLA.entrySet().iterator();
        while (vit.hasNext()) {
            var entry = vit.next();
            Particle p = entry.getKey();
            VanillaParticleState st = entry.getValue();
            if (isVanillaRemoved(p)) {
                vit.remove();
                continue;
            }
            if (!st.seenThisTick) {
                restoreVanillaParticle(p, st);
                vit.remove();
            }
        }

        // 释放离开范围的 Photon 粒子，恢复原速度
        Iterator<Map.Entry<Object, PhotonParticleState>> pit = HELD_PHOTON.entrySet().iterator();
        while (pit.hasNext()) {
            var entry = pit.next();
            Object tp = entry.getKey();
            PhotonParticleState st = entry.getValue();
            if (isPhotonRemoved(tp)) {
                pit.remove();
                continue;
            }
            if (!st.seenThisTick) {
                restorePhotonParticle(tp, st);
                pit.remove();
            }
        }

        // 定期清理已消失的自有环绕粒子，防止内存泄漏
        if ((clientTick & 31) == 0 && !OWN_PARTICLES.isEmpty()) {
            OWN_PARTICLES.removeIf(InfinityClient::isVanillaRemoved);
        }
    }

    private static void processVanillaParticle(Particle p, List<ActiveOwner> owners) {
        try {
            if (fRemoved != null && fRemoved.getBoolean(p)) return;
            double px = fX.getDouble(p);
            double py = fY.getDouble(p);
            double pz = fZ.getDouble(p);

            ActiveOwner nearest = null;
            double bestDist = Double.MAX_VALUE;
            for (ActiveOwner owner : owners) {
                double d = pointEdgeDist(owner.box, px, py, pz);
                if (d <= owner.radius && d < bestDist) {
                    bestDist = d;
                    nearest = owner;
                }
            }
            if (nearest == null) return;

            VanillaParticleState st = HELD_VANILLA.get(p);
            double vx = fXd.getDouble(p);
            double vy = fYd.getDouble(p);
            double vz = fZd.getDouble(p);
            float grav = fGravity != null ? fGravity.getFloat(p) : 0f;

            if (st == null) {
                double dx = nearest.center.x - px;
                double dy = nearest.center.y - py;
                double dz = nearest.center.z - pz;
                double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (len < 1e-6) return;
                double dot = (vx * dx + vy * dy + vz * dz) / len;
                boolean fallingAbove = grav > 0.001f && py > nearest.center.y - 0.1;
                if (dot <= 0.002 && !fallingAbove) return;

                st = new VanillaParticleState();
                st.origXd = vx;
                st.origYd = vy;
                st.origZd = vz;
                st.origGravity = grav;
                st.savedAge = fAge != null ? fAge.getInt(p) : 0;
                HELD_VANILLA.put(p, st);
            }

            st.seenThisTick = true;
            st.holdTicks++;

            double factor = slowFactor(bestDist, nearest.radius, nearest.stop);
            if (bestDist <= nearest.stop || factor < 0.015) {
                if (!st.locked) {
                    st.locked = true;
                    st.lockX = px;
                    st.lockY = py;
                    st.lockZ = pz;
                    st.savedAge = fAge != null ? fAge.getInt(p) : 0;
                }
                fX.setDouble(p, st.lockX);
                fY.setDouble(p, st.lockY);
                fZ.setDouble(p, st.lockZ);
                if (fXo != null) {
                    fXo.setDouble(p, st.lockX);
                    fYo.setDouble(p, st.lockY);
                    fZo.setDouble(p, st.lockZ);
                }
                fXd.setDouble(p, 0.0);
                fYd.setDouble(p, 0.0);
                fZd.setDouble(p, 0.0);
                if (fGravity != null) fGravity.setFloat(p, 0f);
                if (fAge != null && st.holdTicks < MAX_PARTICLE_HOLD_TICKS) {
                    fAge.setInt(p, st.savedAge);
                }
            } else {
                st.locked = false;
                fXd.setDouble(p, st.origXd * factor);
                fYd.setDouble(p, st.origYd * factor);
                fZd.setDouble(p, st.origZd * factor);
                if (fGravity != null) fGravity.setFloat(p, (float) (st.origGravity * factor));
            }
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("unchecked")
    private static void processPhotonEmitter(Particle emitter, List<ActiveOwner> owners) {
        if (mEmitterGetParticles == null || cTileParticle == null) return;
        try {
            Object raw = mEmitterGetParticles.invoke(emitter);
            if (!(raw instanceof Map<?, ?> map) || map.isEmpty()) return;
            for (Object qObj : map.values()) {
                if (!(qObj instanceof Collection<?> queue) || queue.isEmpty()) continue;
                for (Object tp : queue) {
                    if (tp == null || !cTileParticle.isInstance(tp)) continue;
                    if (isPhotonRemoved(tp)) continue;

                    Vector3f worldPos = (Vector3f) mTpWorldPos.invoke(tp);
                    if (worldPos == null) continue;

                    ActiveOwner nearest = null;
                    double bestDist = Double.MAX_VALUE;
                    for (ActiveOwner owner : owners) {
                        double d = pointEdgeDist(owner.box, worldPos.x, worldPos.y, worldPos.z);
                        if (d <= owner.radius && d < bestDist) {
                            bestDist = d;
                            nearest = owner;
                        }
                    }
                    if (nearest == null) continue;

                    PhotonParticleState st = HELD_PHOTON.get(tp);
                    if (st == null) {
                        Vector3f realVel = (Vector3f) mTpGetRealVel.invoke(tp);
                        Vector3f intVel = (Vector3f) mTpGetInternalVel.invoke(tp);
                        if (realVel == null || intVel == null) continue;
                        double dx = nearest.center.x - worldPos.x;
                        double dy = nearest.center.y - worldPos.y;
                        double dz = nearest.center.z - worldPos.z;
                        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        if (len < 1e-6) continue;
                        double dot = (realVel.x * dx + realVel.y * dy + realVel.z * dz) / len;
                        if (dot <= 0.002) continue;

                        st = new PhotonParticleState();
                        st.origVx = intVel.x;
                        st.origVy = intVel.y;
                        st.origVz = intVel.z;
                        st.savedAge = (Integer) mTpGetAge.invoke(tp);
                        HELD_PHOTON.put(tp, st);
                    }

                    st.seenThisTick = true;
                    st.holdTicks++;

                    double factor = slowFactor(bestDist, nearest.radius, nearest.stop);
                    if (bestDist <= nearest.stop || factor < 0.015) {
                        if (!st.locked) {
                            Vector3f local = (Vector3f) mTpLocalPos.invoke(tp);
                            if (local != null) {
                                st.locked = true;
                                st.lockLx = local.x;
                                st.lockLy = local.y;
                                st.lockLz = local.z;
                                st.savedAge = (Integer) mTpGetAge.invoke(tp);
                            }
                        }
                        if (st.locked) {
                            mTpSetLocalPos.invoke(tp, st.lockLx, st.lockLy, st.lockLz, true);
                        }
                        mTpSetInternalVel.invoke(tp, new Vector3f(0f, 0f, 0f));
                        if (st.holdTicks < MAX_PARTICLE_HOLD_TICKS) {
                            mTpSetAge.invoke(tp, st.savedAge);
                        }
                    } else {
                        st.locked = false;
                        mTpSetInternalVel.invoke(tp, new Vector3f(
                            (float) (st.origVx * factor),
                            (float) (st.origVy * factor),
                            (float) (st.origVz * factor)
                        ));
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void restoreVanillaParticle(Particle p, VanillaParticleState st) {
        try {
            fXd.setDouble(p, st.origXd);
            fYd.setDouble(p, st.origYd);
            fZd.setDouble(p, st.origZd);
            if (fGravity != null) fGravity.setFloat(p, st.origGravity);
        } catch (Throwable ignored) {}
    }

    private static void restorePhotonParticle(Object tp, PhotonParticleState st) {
        try {
            mTpSetInternalVel.invoke(tp, new Vector3f(st.origVx, st.origVy, st.origVz));
        } catch (Throwable ignored) {}
    }

    private static void releaseAllParticles() {
        for (var entry : HELD_VANILLA.entrySet()) {
            if (!isVanillaRemoved(entry.getKey())) restoreVanillaParticle(entry.getKey(), entry.getValue());
        }
        HELD_VANILLA.clear();

        for (var entry : HELD_PHOTON.entrySet()) {
            if (!isPhotonRemoved(entry.getKey())) restorePhotonParticle(entry.getKey(), entry.getValue());
        }
        HELD_PHOTON.clear();
    }

    private static boolean isVanillaRemoved(Particle p) {
        if (p == null) return true;
        try {
            return fRemoved != null && fRemoved.getBoolean(p);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isPhotonRemoved(Object tp) {
        if (tp == null || mTpIsRemoved == null) return true;
        try {
            return (Boolean) mTpIsRemoved.invoke(tp);
        } catch (Throwable t) {
            return true;
        }
    }

    // ------------------------------------------------------------ 周身 3D 半透明屏障与屏幕空间扭曲着色器

    private static void registerShaders(RegisterShadersEvent e) {
        barrierShader = null;
        distortionShader = null;
        shaderWarned = false;
        try {
            e.registerShader(
                new ShaderInstance(
                    e.getResourceProvider(),
                    new ResourceLocation("jujutsu_kaisen_cursed_paths", "gojo_infinity_barrier"),
                    DefaultVertexFormat.POSITION_COLOR_TEX
                ),
                s -> barrierShader = s
            );
            e.registerShader(
                new ShaderInstance(
                    e.getResourceProvider(),
                    new ResourceLocation("jujutsu_kaisen_cursed_paths", "gojo_infinity_distortion"),
                    DefaultVertexFormat.POSITION
                ),
                s -> distortionShader = s
            );
        } catch (IOException | RuntimeException ex) {
            shaderWarned = true;
            LogUtils.getLogger().warn("[无下限] 着色器加载失败，自动回退基础半透明屏障渲染", ex);
        }
    }

    private static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (e.phase == TickEvent.Phase.START) {
            worldView = null;
            worldProjection = null;
        }
    }

    private static void onRenderLevel(RenderLevelStageEvent e) {
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || FIELDS.isEmpty()) return;

        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            worldView = new Matrix4f(e.getPoseStack().last().pose());
            worldProjection = new Matrix4f(e.getProjectionMatrix());
            renderBarriers(e, level, mc);
            return;
        }

        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            renderDistortion(e, level, mc);
        }
    }

    private static void renderBarriers(RenderLevelStageEvent e, ClientLevel level, Minecraft mc) {
        List<ActiveOwner> owners = collectActiveOwners(level);
        if (owners.isEmpty()) return;

        float pt = e.getPartialTick();
        float time = (clientTick + pt) * 0.05f;
        Camera camera = e.getCamera();
        Vec3 camPos = camera.getPosition();
        PoseStack pose = e.getPoseStack();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();

        ShaderInstance shader = barrierShader;
        if (shader != null) {
            RenderSystem.setShader(() -> shader);
            var uTime = shader.getUniform("Time");
            if (uTime != null) uTime.set(time);
            var uCam = shader.getUniform("CameraDir");
            if (uCam != null) {
                var look = camera.getLookVector();
                uCam.set(look.x(), look.y(), look.z());
            }
        } else {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
        }

        for (ActiveOwner owner : owners) {
            LivingEntity p = owner.player;
            double px = Mth.lerp(pt, p.xo, p.getX());
            double py = Mth.lerp(pt, p.yo, p.getY()) + p.getBbHeight() * 0.52;
            double pz = Mth.lerp(pt, p.zo, p.getZ());
            if (camPos.distanceToSqr(px, py, pz) > 96.0 * 96.0) continue;

            boolean selfFirstPerson = p == mc.player && mc.options.getCameraType().isFirstPerson();
            float alphaMul = selfFirstPerson ? 0.34f : 0.88f;

            pose.pushPose();
            pose.translate(px - camPos.x, py - camPos.y, pz - camPos.z);
            drawBarrierSphere(pose.last().pose(), VISUAL_BARRIER_RADIUS, alphaMul, shader != null);
            pose.popPose();
        }

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void drawBarrierSphere(Matrix4f mat, float radius, float alphaMul, boolean useCustomShader) {
        final int stacks = 20;
        final int slices = 32;
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, useCustomShader ? DefaultVertexFormat.POSITION_COLOR_TEX : DefaultVertexFormat.POSITION_COLOR);

        for (int i = 0; i < stacks; i++) {
            float v0 = (float) i / stacks;
            float v1 = (float) (i + 1) / stacks;
            double phi0 = Math.PI * (v0 - 0.5);
            double phi1 = Math.PI * (v1 - 0.5);
            float y0 = (float) Math.sin(phi0);
            float y1 = (float) Math.sin(phi1);
            float c0 = (float) Math.cos(phi0);
            float c1 = (float) Math.cos(phi1);

            for (int j = 0; j < slices; j++) {
                float u0 = (float) j / slices;
                float u1 = (float) (j + 1) / slices;
                double th0 = Math.PI * 2.0 * u0;
                double th1 = Math.PI * 2.0 * u1;

                float nx00 = (float) Math.cos(th0) * c0, nz00 = (float) Math.sin(th0) * c0;
                float nx10 = (float) Math.cos(th1) * c0, nz10 = (float) Math.sin(th1) * c0;
                float nx01 = (float) Math.cos(th0) * c1, nz01 = (float) Math.sin(th0) * c1;
                float nx11 = (float) Math.cos(th1) * c1, nz11 = (float) Math.sin(th1) * c1;

                emitVertex(buf, mat, nx00, y0, nz00, radius, u0, v0, alphaMul, useCustomShader);
                emitVertex(buf, mat, nx01, y1, nz01, radius, u0, v1, alphaMul, useCustomShader);
                emitVertex(buf, mat, nx11, y1, nz11, radius, u1, v1, alphaMul, useCustomShader);

                emitVertex(buf, mat, nx00, y0, nz00, radius, u0, v0, alphaMul, useCustomShader);
                emitVertex(buf, mat, nx11, y1, nz11, radius, u1, v1, alphaMul, useCustomShader);
                emitVertex(buf, mat, nx10, y0, nz10, radius, u1, v0, alphaMul, useCustomShader);
            }
        }
        BufferUploader.drawWithShader(buf.end());
    }

    private static void emitVertex(BufferBuilder buf, Matrix4f mat, float nx, float ny, float nz, float r, float u, float v, float alphaMul, boolean custom) {
        if (custom) {
            buf.vertex(mat, nx * r, ny * r, nz * r)
                .color(nx * 0.5f + 0.5f, ny * 0.5f + 0.5f, nz * 0.5f + 0.5f, alphaMul)
                .uv(u, v)
                .endVertex();
        } else {
            buf.vertex(mat, nx * r, ny * r, nz * r)
                .color(0.45f, 0.85f, 1.0f, 0.16f * alphaMul)
                .endVertex();
        }
    }

    private static void renderDistortion(RenderLevelStageEvent e, ClientLevel level, Minecraft mc) {
        if (distortionShader == null || shaderWarned || worldView == null || worldProjection == null) return;
        var main = mc.getMainRenderTarget();
        if (main.width <= 0 || main.height <= 0) return;

        // 外部光影接管不同 FBO 时跳过屏幕后处理，保留 3D 半透明屏障与环绕粒子
        int prevRead = GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int prevDraw = GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (prevDraw != main.frameBufferId) {
            if (!externalFboNoted) {
                externalFboNoted = true;
                LogUtils.getLogger().info("[无下限] 检测到外部光影 FBO，保留 3D 半透明屏障与环绕粒子，跳过屏幕折射后处理");
            }
            return;
        }

        List<ActiveOwner> owners = collectActiveOwners(level);
        if (owners.isEmpty()) return;

        float pt = e.getPartialTick();
        Vec3 camPos = e.getCamera().getPosition();
        Matrix4f vp = new Matrix4f(worldProjection).mul(worldView);
        float projScaleY = Math.abs(worldProjection.m11());

        float[][] params = new float[MAX_DISTORTION_FIELDS][4];
        int count = 0;
        for (ActiveOwner owner : owners) {
            if (count >= MAX_DISTORTION_FIELDS) break;
            LivingEntity p = owner.player;
            boolean selfFirstPerson = p == mc.player && mc.options.getCameraType().isFirstPerson();
            if (selfFirstPerson) {
                // 第一人称下在屏幕外缘施加柔和的空间扭曲环，提示无下限已展开且不遮挡准星
                params[count][0] = 0.5f;
                params[count][1] = 0.5f;
                params[count][2] = 0.62f;
                params[count][3] = 0.45f;
                count++;
                continue;
            }
            double px = Mth.lerp(pt, p.xo, p.getX()) - camPos.x;
            double py = Mth.lerp(pt, p.yo, p.getY()) + p.getBbHeight() * 0.52 - camPos.y;
            double pz = Mth.lerp(pt, p.zo, p.getZ()) - camPos.z;
            double distSq = px * px + py * py + pz * pz;
            if (distSq > 72.0 * 72.0 || distSq < 0.04) continue;

            Vector4f clip = new Vector4f((float) px, (float) py, (float) pz, 1.0f).mul(vp);
            if (clip.w <= 0.1f) continue;
            float sx = clip.x / clip.w * 0.5f + 0.5f;
            float sy = clip.y / clip.w * 0.5f + 0.5f;
            float sr = Math.min(0.65f, (VISUAL_BARRIER_RADIUS * 1.15f * projScaleY) / (2.0f * clip.w));
            if (sr < 0.006f) continue;

            params[count][0] = sx;
            params[count][1] = sy;
            params[count][2] = sr;
            params[count][3] = 1.0f;
            count++;
        }
        if (count == 0) return;

        boolean depth = GL30.glIsEnabled(GL30.GL_DEPTH_TEST);
        boolean blend = GL30.glIsEnabled(GL30.GL_BLEND);
        boolean cull = GL30.glIsEnabled(GL30.GL_CULL_FACE);
        boolean mask = GL30.glGetBoolean(GL30.GL_DEPTH_WRITEMASK);
        ShaderInstance prevShader = RenderSystem.getShader();
        int prevTex0 = RenderSystem.getShaderTexture(0);
        int prevTex1 = RenderSystem.getShaderTexture(1);

        try {
            if (sceneTarget == null) {
                sceneTarget = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            } else if (sceneTarget.width != main.width || sceneTarget.height != main.height) {
                sceneTarget.resize(main.width, main.height, Minecraft.ON_OSX);
            }

            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, sceneTarget.frameBufferId);
            GL30.glBlitFramebuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height,
                GL30.GL_COLOR_BUFFER_BIT | GL30.GL_DEPTH_BUFFER_BIT, GL30.GL_NEAREST);
            main.bindWrite(true);

            distortionShader.safeGetUniform("FrameSize").set((float) main.width, (float) main.height);
            distortionShader.safeGetUniform("Time").set((clientTick + pt) * 0.05f);
            distortionShader.safeGetUniform("FieldCount").set(count);
            for (int i = 0; i < MAX_DISTORTION_FIELDS; i++) {
                distortionShader.safeGetUniform("Field" + i).set(params[i][0], params[i][1], params[i][2], params[i][3]);
            }

            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShader(() -> distortionShader);
            RenderSystem.setShaderTexture(0, sceneTarget.getColorTextureId());
            RenderSystem.setShaderTexture(1, sceneTarget.getDepthTextureId());

            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            b.vertex(-1, -1, 0).endVertex();
            b.vertex(1, -1, 0).endVertex();
            b.vertex(1, 1, 0).endVertex();
            b.vertex(-1, 1, 0).endVertex();
            BufferUploader.drawWithShader(b.end());
        } catch (RuntimeException ex) {
            if (!shaderWarned) {
                shaderWarned = true;
                LogUtils.getLogger().warn("[无下限] 空间扭曲后处理运行异常，保留 3D 屏障与粒子", ex);
            }
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevRead);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDraw);
            RenderSystem.depthMask(mask);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            RenderSystem.setShader(() -> prevShader);
            RenderSystem.setShaderTexture(0, prevTex0);
            RenderSystem.setShaderTexture(1, prevTex1);
        }
    }

    // ------------------------------------------------------------ 几何与反射初始化

    private static double slowFactor(double dist, double radius, double stop) {
        if (dist <= stop) return 0.0;
        if (dist >= radius) return 1.0;
        double u = (dist - stop) / (radius - stop);
        return u * u * u;
    }

    private static double pointEdgeDist(AABB box, double x, double y, double z) {
        double dx = Math.max(0.0, Math.max(box.minX - x, x - box.maxX));
        double dy = Math.max(0.0, Math.max(box.minY - y, y - box.maxY));
        double dz = Math.max(0.0, Math.max(box.minZ - z, z - box.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static Field findField(Class<?> cls, String official, String srg) {
        for (String name : new String[]{srg, official}) {
            Class<?> c = cls;
            while (c != null && c != Object.class) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f;
                } catch (NoSuchFieldException ignored) {
                    c = c.getSuperclass();
                }
            }
        }
        return null;
    }

    private static void initVanillaReflection() {
        if (vanillaInit) return;
        vanillaInit = true;
        fEngineParticles = findField(ParticleEngine.class, "particles", "f_107289_");
        fX = findField(Particle.class, "x", "f_107212_");
        fY = findField(Particle.class, "y", "f_107213_");
        fZ = findField(Particle.class, "z", "f_107214_");
        fXo = findField(Particle.class, "xo", "f_107209_");
        fYo = findField(Particle.class, "yo", "f_107210_");
        fZo = findField(Particle.class, "zo", "f_107211_");
        fXd = findField(Particle.class, "xd", "f_107215_");
        fYd = findField(Particle.class, "yd", "f_107216_");
        fZd = findField(Particle.class, "zd", "f_107217_");
        fGravity = findField(Particle.class, "gravity", "f_107226_");
        fAge = findField(Particle.class, "age", "f_107224_");
        fLifetime = findField(Particle.class, "lifetime", "f_107225_");
        fRemoved = findField(Particle.class, "removed", "f_107220_");
    }

    private static void initPhotonReflection() {
        if (photonInit) return;
        photonInit = true;
        try {
            cPhotonEmitter = Class.forName("com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter");
            mEmitterGetParticles = cPhotonEmitter.getMethod("getParticles");
            cTileParticle = Class.forName("com.lowdragmc.photon.client.gameobject.particle.TileParticle");
            mTpWorldPos = cTileParticle.getMethod("getWorldPos");
            mTpLocalPos = cTileParticle.getMethod("getLocalPos");
            mTpSetLocalPos = cTileParticle.getMethod("setLocalPos", float.class, float.class, float.class, boolean.class);
            mTpGetInternalVel = cTileParticle.getMethod("getInternalVelocity");
            mTpSetInternalVel = cTileParticle.getMethod("setInternalVelocity", Vector3f.class);
            mTpGetRealVel = cTileParticle.getMethod("getRealVelocity");
            mTpGetAge = cTileParticle.getMethod("getAge");
            mTpSetAge = cTileParticle.getMethod("setAge", int.class);
            mTpIsRemoved = cTileParticle.getMethod("isRemoved");
        } catch (Throwable ignored) {
            cPhotonEmitter = null;
            cTileParticle = null;
        }
    }
}
