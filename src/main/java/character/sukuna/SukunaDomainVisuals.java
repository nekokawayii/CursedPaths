package character.sukuna;

import cn.blockforge.generated.nnnnr1201forge2.Client;
import cn.blockforge.generated.nnnnr1201forge2.DomainWorldRenderer;
import cn.blockforge.generated.nnnnr1201forge2.Network;
import cn.blockforge.generated.nnnnr1201forge2.ObserverClient;
import cn.blockforge.generated.nnnnr1201forge2.PhotonFx;
import cn.blockforge.generated.nnnnr1201forge2.ScreenSeverance;
import cn.blockforge.generated.nnnnr1201forge2.ShrineModel;
import cn.blockforge.generated.nnnnr1201forge2.VoidBossClient;
import com.mojang.blaze3d.shaders.BlendMode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * 宿傩领域「伏魔御厨子」专属客户端演出与打击感渲染引擎。
 *
 * <p>独立维护四阶段演出时间轴（结印蓄势 → 60–80 刻暴风眼停顿 → 第 80 刻破土爆点 & 必中狂岚 → 26 刻退场崩解），
 * 全程隔离在宿傩领域状态内，绝不影响其他角色或通用领域框架。</p>
 *
 * <p>严格遵循 MC 1.20.1 {@code BlendMode.apply()} 兼容范式（自定义着色器 JSON 采用原版混合块 +
 * Java 侧 {@code OPAQUE_BLEND}/{@code VANILLA_BLEND} 预热 + {@code finally} 完整还原 OpenGL 状态）。</p>
 *
 * <p>由 {@code ClientBootstrap} 手工注册到游戏总线，禁止加 {@code @Mod.EventBusSubscriber}。</p>
 */
public final class SukunaDomainVisuals {
    // ------------------------------------------------------------ BlendMode 预热常量（防 MC-187010 暗角黑屏）
    private static final BlendMode OPAQUE_BLEND = new BlendMode();
    private static final BlendMode VANILLA_BLEND = new BlendMode(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL14.GL_FUNC_ADD);

    private static final DustParticleOptions CRIMSON_DUST = new DustParticleOptions(new Vector3f(0.86f, 0.06f, 0.12f), 1.35f);
    private static final DustParticleOptions DARK_ASH_DUST = new DustParticleOptions(new Vector3f(0.14f, 0.03f, 0.05f), 1.65f);
    private static final DustParticleOptions WHITE_SPARK_DUST = new DustParticleOptions(new Vector3f(1.00f, 0.92f, 0.88f), 0.95f);

    private static final int MAX_BLADES = 180;
    private static final int MAX_SCARS = 48;
    private static final int MAX_DOMES = 10;

    // ------------------------------------------------------------ 状态数据结构
    private static final class SealState {
        final int owner;
        Vec3 center;
        Vec3 shrineOffset;
        final long born;
        final int freezeTicks;
        final int openTicks;
        boolean stillEye;
        long stillEyeAt;
        final long flags;

        SealState(int owner, Vec3 center, Vec3 shrineOffset, long born, int freezeTicks, int openTicks, long flags) {
            this.owner = owner;
            this.center = center;
            this.shrineOffset = shrineOffset;
            this.born = born;
            this.freezeTicks = Math.max(1, freezeTicks);
            this.openTicks = Math.max(freezeTicks + 1, openTicks);
            this.flags = flags;
        }
    }

    private static final class ShrineState {
        final int owner;
        Vec3 center;
        Vec3 shrine;
        float yaw;
        float radius;
        final long born;
        long end;
        long flags;
        /** 仅真正在第 80 刻收到 DOMAIN_BURST 时记录为当前 tick，用于驱动爆发冲击与大字；中途同步为 -9999。 */
        long burstAt;

        ShrineState(int owner, Vec3 center, Vec3 shrineOffset, float radius, long born, long end, long flags, long burstAt) {
            this.owner = owner;
            this.center = center;
            this.shrine = center.add(shrineOffset);
            this.yaw = (float) Math.toDegrees(Math.atan2(-shrineOffset.x, -shrineOffset.z));
            this.radius = radius;
            this.born = born;
            this.end = end;
            this.flags = flags;
            this.burstAt = burstAt;
        }
    }

    private static final class CollapseState {
        final int owner;
        final Vec3 center;
        final Vec3 shrine;
        final float yaw;
        final float radius;
        final long born;
        final int life;
        final long flags;

        CollapseState(int owner, Vec3 center, Vec3 shrineOffset, float radius, long born, int life, long flags) {
            this.owner = owner;
            this.center = center;
            this.shrine = center.add(shrineOffset);
            this.yaw = (float) Math.toDegrees(Math.atan2(-shrineOffset.x, -shrineOffset.z));
            this.radius = radius;
            this.born = born;
            this.life = Math.max(12, life);
            this.flags = flags;
        }
    }

    private record Slash3D(Vec3 pos, Vec3 axis, Vec3 normal, float length, float width, float arcBend,
                           int rgb, long born, int life, boolean focused) {}

    private record GroundScar(Vec3 pos, float radius, float yaw, int rgb, long born, int life) {}

    private record ShockDome(Vec3 center, float maxRadius, float height, int rgb, long born, int life, boolean pillar) {}

    private record Spare(PhotonFx.Handle handle, long end) {}

    private static final Map<Integer, SealState> SEALS = new HashMap<>();
    private static final Map<Integer, ShrineState> SHRINES = new HashMap<>();
    private static final Map<Integer, CollapseState> COLLAPSES = new HashMap<>();
    private static final List<Slash3D> BLADES = new ArrayList<>();
    private static final List<GroundScar> SCARS = new ArrayList<>();
    private static final List<ShockDome> DOMES = new ArrayList<>();
    private static final List<Spare> SPARES = new ArrayList<>();

    private static final Random RNG = new Random();
    private static Object world;
    private static long tick;

    // ------------------------------------------------------------ 镜头与屏幕冲击状态
    private static long shakeUntil;
    private static float shakeAmp;
    private static int shakeDur = 1;
    private static long flashUntil;
    private static int flashDur = 1;
    private static int flashRgb = 0xFFFFFF;
    private static float flashMaxAlpha = 0.65f;
    private static long severanceUntil;
    private static int severanceDur = 7;
    private static float severanceAngle = 24f;
    private static long hitEdgeUntil;
    private static double fovCurrentOffset;
    private static double fovKick;

    // ------------------------------------------------------------ 生命周期与清理
    public static void clear() {
        SEALS.clear();
        SHRINES.clear();
        COLLAPSES.clear();
        BLADES.clear();
        SCARS.clear();
        DOMES.clear();
        for (Spare s : SPARES) PhotonFx.stop(s.handle);
        SPARES.clear();
        world = null;
        tick = 0L;
        shakeUntil = 0L;
        shakeAmp = 0f;
        shakeDur = 1;
        flashUntil = 0L;
        flashDur = 1;
        severanceUntil = 0L;
        hitEdgeUntil = 0L;
        fovCurrentOffset = 0.0;
        fovKick = 0.0;
    }

    private static void addSpare(PhotonFx.Handle h, int life) {
        if (h != null && SPARES.size() < 96) SPARES.add(new Spare(h, tick + life + 2));
    }

    public static void triggerShake(float amplitude, int ticks) {
        if (ticks <= 0 || amplitude <= 0f) return;
        float currentRemaining = tick < shakeUntil
            ? shakeAmp * Math.max(0f, (shakeUntil - tick) / (float) Math.max(1, shakeDur))
            : 0f;
        if (amplitude >= currentRemaining * 0.85f) {
            shakeAmp = Math.min(3.5f, Math.max(amplitude, currentRemaining));
            shakeDur = Math.max(1, ticks);
            shakeUntil = Math.max(shakeUntil, tick + ticks);
        }
    }

    private static void triggerFlash(int rgb, float maxAlpha, int ticks) {
        flashRgb = rgb;
        flashMaxAlpha = maxAlpha;
        flashDur = Math.max(1, ticks);
        flashUntil = tick + ticks;
    }

    /** 兼容旧 kind=1 心跳同步（中途进入领域的玩家也能看到 360° 着色器天幕与地面斩痕，但不会误播开场爆发动画）。 */
    public static void syncFromKind1(Network.Effect e) {
        if (DomainWorldRenderer.clashing(e.owner())) return;
        ShrineState cur = SHRINES.get(e.owner());
        long flags = e.seed() < 0 ? SukunaDomainFx.FLAG_SOUL : 0L;
        if (VoidBossClient.shrine(e.owner())) flags |= SukunaDomainFx.FLAG_VOID;
        if (VoidBossClient.blue(e.owner())) flags |= SukunaDomainFx.FLAG_BLUE_VOID;
        if (cur == null) {
            SHRINES.put(e.owner(), new ShrineState(
                e.owner(), e.position(), e.direction(), e.size(),
                tick - 80L, tick + e.life(), flags, -9999L
            ));
        } else {
            cur.end = tick + e.life();
            cur.radius = e.size();
            cur.flags |= flags;
        }
    }

    public static void markBurning(int ownerId) {
        ShrineState s = SHRINES.get(ownerId);
        if (s != null) s.flags |= SukunaDomainFx.FLAG_BURNING;
    }

    public static void onLegacyClose(int ownerId) {
        SHRINES.remove(ownerId);
        SEALS.remove(ownerId);
    }

    // ------------------------------------------------------------ 收包入口（由 Client.receive 分派 860–865）
    public static void receive(Network.Effect e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var player = mc.player;

        switch (e.kind()) {
            case SukunaDomainFx.SEAL_START -> {
                COLLAPSES.remove(e.owner());
                SEALS.put(e.owner(), new SealState(
                    e.owner(), e.position(), e.direction(), tick,
                    Math.max(20, (int) e.size()), Math.max(40, e.life()), e.seed()
                ));
                if (player != null && player.position().distanceToSqr(e.position()) <= 96.0 * 96.0) {
                    triggerShake(0.45f, 8);
                    if (PhotonFx.ready()) {
                        addSpare(PhotonFx.ring(e.position().add(0, 0.15, 0), 3.4, 0.18, 0xCC99091A, 0xFF55040E, 36, 16, 20), 26);
                    }
                }
            }
            case SukunaDomainFx.SEAL_STILL_EYE -> {
                SealState seal = SEALS.get(e.owner());
                if (seal != null) {
                    seal.center = e.position();
                    seal.shrineOffset = e.direction();
                    seal.stillEye = true;
                    seal.stillEyeAt = tick;
                }
                Vec3 shrineSpot = e.position().add(e.direction());
                addScar(shrineSpot, 9.5f, 0f, 0xFFCC1424, 24);
                if (player != null && player.position().distanceToSqr(e.position()) <= 128.0 * 128.0) {
                    triggerShake(0.55f, 10);
                    if (PhotonFx.ready()) {
                        addSpare(PhotonFx.ring(shrineSpot.add(0, 0.2, 0), 7.5, 0.22, 0xEEFF2638, 0xFF7A0610, 64, 18, 18), 26);
                        addSpare(PhotonFx.blobsSoft(e.position().add(0, 1.2, 0), 9.0, 0.25, 0.55, 0xAA3A0208, -2.4, 0, 28, 14, 10), 24);
                    }
                }
            }
            case SukunaDomainFx.SEAL_CANCEL -> {
                SEALS.remove(e.owner());
            }
            case SukunaDomainFx.DOMAIN_BURST -> {
                SEALS.remove(e.owner());
                COLLAPSES.remove(e.owner());
                if (DomainWorldRenderer.clashing(e.owner())) return;
                ShrineState st = new ShrineState(
                    e.owner(), e.position(), e.direction(), e.size(),
                    tick, tick + e.life(), e.seed(), tick
                );
                SHRINES.put(e.owner(), st);
                onEruptionVisuals(mc, st);
            }
            case SukunaDomainFx.DOMAIN_HIT_FOCUS -> {
                onFocusedHit(mc, e);
            }
            case SukunaDomainFx.DOMAIN_CLOSE -> {
                SEALS.remove(e.owner());
                ShrineState old = SHRINES.remove(e.owner());
                Vec3 center = old != null ? old.center : e.position();
                Vec3 offset = old != null ? old.shrine.subtract(old.center) : e.direction();
                float radius = old != null ? old.radius : Math.max(20f, e.size());
                long flags = old != null ? old.flags : e.seed();
                COLLAPSES.put(e.owner(), new CollapseState(e.owner(), center, offset, radius, tick, Math.max(20, e.life()), flags));
                if (player != null && player.position().distanceToSqr(center) <= (radius + 32.0) * (radius + 32.0)) {
                    triggerShake(0.85f, 12);
                    if (PhotonFx.ready()) {
                        Vec3 shrine = center.add(offset);
                        addSpare(PhotonFx.sphere(shrine.add(0, 4.5, 0), 6.0, 1.8, 0xCCFF2A3A, 0xFF660410,
                            "textures/effect/glow.png", true, 12, 18, 48, 0.6), 30);
                    }
                }
            }
            default -> {}
        }
    }

    private static void onEruptionVisuals(Minecraft mc, ShrineState st) {
        var player = mc.player;
        boolean inRange = player != null && player.position().distanceToSqr(st.center) <= (st.radius + 48.0) * (st.radius + 48.0);
        int mainRgb = accentRgb(st.flags);

        // ① 3D 着色器破土冲击穹壳 + 神龛贯天血色光柱
        addDome(st.shrine.add(0, 0.3, 0), 42f, 26f, mainRgb, 26, false);
        addDome(st.center.add(0, 0.3, 0), 68f, 18f, 0xFFFF2436, 30, false);
        addDome(st.shrine.add(0, 0.2, 0), 6.2f, 96f, mainRgb, 36, true);

        // ② 神龛与施术者周边刻下初始血纹地裂
        addScar(st.shrine, 13.0f, st.yaw, mainRgb, 52);
        addScar(st.center, 10.5f, st.yaw + 45f, 0xFFE61A2E, 44);
        for (int i = 0; i < 10; i++) {
            double a = i * Math.PI * 2.0 / 10.0 + RNG.nextDouble() * 0.35;
            double dist = 7.0 + RNG.nextDouble() * 20.0;
            Vec3 p = st.center.add(Math.cos(a) * dist, 0, Math.sin(a) * dist);
            addScar(p, 3.8f + RNG.nextFloat() * 3.5f, (float) Math.toDegrees(a), mainRgb, 36 + RNG.nextInt(18));
        }

        // ③ 展开瞬间的 3D 乱刃初爆（围绕施术者与神龛四散劈开）
        for (int i = 0; i < 24; i++) {
            double a = RNG.nextDouble() * Math.PI * 2.0;
            double r = 4.0 + RNG.nextDouble() * 24.0;
            Vec3 p = st.center.add(Math.cos(a) * r, 0.8 + RNG.nextDouble() * 11.0, Math.sin(a) * r);
            spawnBlade(p, 7.5f + RNG.nextFloat() * 14.0f, 0.28f + RNG.nextFloat() * 0.38f,
                i % 3 == 0 ? 0xFFFFF4EE : mainRgb, 11 + RNG.nextInt(6), false);
        }

        if (!inRange) return;

        // ④ 镜头重冲击：地震级多轴震屏 + FOV 弹性弹开 + 白红闪屏 + 1 次全屏斜切撕裂
        triggerShake(2.65f, 24);
        fovKick = 17.5;
        triggerFlash(0xFFFFD8D4, 0.62f, 9);
        severanceDur = 7;
        severanceUntil = tick + severanceDur;
        severanceAngle = 18f + RNG.nextFloat() * 28f;

        // ⑤ Photon 多层破土冲击波与放射碎屑丝线
        if (PhotonFx.ready()) {
            addSpare(PhotonFx.shockwave(st.shrine.add(0, 0.8, 0), 0xFFFFF2EE, 26f, 18), 26);
            addSpare(PhotonFx.shockwave(st.shrine.add(0, 1.2, 0), 0xEEFF2034, 52f, 26), 34);
            addSpare(PhotonFx.shockwave(st.center.add(0, 0.9, 0), 0xCC990818, 72f, 32), 40);
            addSpare(PhotonFx.lines(st.shrine.add(0, 2.5, 0), 6.0, 0.06, 3.2, 0xFFFF3040, 0xFF70040E, 5.2, 0.08, 120, 8, 16, false), 26);
            addSpare(PhotonFx.sphere(st.shrine.add(0, 2.0, 0), 8.5, 2.4, 0xCC240208, 0xFF6A0510,
                "textures/effect/dust.png", false, 8, 22, 65, 0.25), 32);
        }
    }

    private static void onFocusedHit(Minecraft mc, Network.Effect e) {
        var level = mc.level;
        var player = mc.player;
        if (level == null) return;

        int targetId = (int) (e.seed() & 0xFFFFFFFFL);
        boolean red = (e.seed() & (1L << 32)) != 0L;
        boolean killed = (e.seed() & (1L << 33)) != 0L;

        Entity target = level.getEntity(targetId);
        Vec3 center = target != null ? target.getBoundingBox().getCenter() : e.position();
        float h = Math.max(1.2f, e.size());

        // ① 聚焦目标身的 3D 乱刀交错斩（解·苍白炽刃 + 捌·猩红裂刃）
        int cuts = killed ? 7 : 4;
        for (int i = 0; i < cuts; i++) {
            double spread = Math.min(1.1, h * 0.45);
            Vec3 p = center.add(
                (RNG.nextDouble() - 0.5) * spread,
                (RNG.nextDouble() - 0.5) * spread,
                (RNG.nextDouble() - 0.5) * spread
            );
            boolean isCleave = red || killed || (i % 2 == 0);
            int rgb = isCleave ? (i == 0 ? 0xFFFF3644 : 0xFFDC1226) : 0xFFFFF4EE;
            float len = Math.max(2.6f, h * (killed ? 2.5f : 1.75f)) * (0.75f + RNG.nextFloat() * 0.55f);
            float wid = (isCleave ? 0.22f : 0.14f) * (killed ? 1.35f : 1.0f);
            spawnBlade(p, len, wid, rgb, killed ? 12 : 8, true);
        }

        // ② 命中点红白火星与血雾飞溅 + 脚下地面斩痕刻蚀
        int sparkCount = killed ? 18 : 8;
        for (int i = 0; i < sparkCount; i++) {
            double vx = (RNG.nextDouble() - 0.5) * (killed ? 0.65 : 0.42);
            double vy = 0.05 + RNG.nextDouble() * (killed ? 0.36 : 0.22);
            double vz = (RNG.nextDouble() - 0.5) * (killed ? 0.65 : 0.42);
            level.addParticle(i % 3 == 0 ? WHITE_SPARK_DUST : CRIMSON_DUST,
                center.x, center.y, center.z, vx, vy, vz);
        }
        level.addParticle(ParticleTypes.CRIT, center.x, center.y, center.z,
            e.direction().x * 0.45, 0.18, e.direction().z * 0.45);
        if (killed) {
            level.addParticle(ParticleTypes.FLASH, center.x, center.y, center.z, 0, 0, 0);
            addScar(center, Math.max(2.8f, h * 1.6f), RNG.nextFloat() * 360f, 0xFFFF2436, 40);
            if (PhotonFx.ready()) {
                addSpare(PhotonFx.shockwave(center, 0xEEFF2638, Math.max(3.0, h * 2.2), 10), 14);
            }
        } else if (RNG.nextInt(3) == 0) {
            addScar(center, Math.max(1.9f, h * 1.15f), RNG.nextFloat() * 360f, 0xFFD01628, 28);
        }

        // ③ 近距离镜头微震与屏幕红边脉动（施术者或 28 格内旁观者可清晰感受打击力度）
        if (player != null) {
            double d2 = player.position().distanceToSqr(center);
            boolean selfCaster = e.owner() == player.getId();
            if (killed && (selfCaster || d2 <= 40.0 * 40.0)) {
                triggerShake(1.35f, 9);
                hitEdgeUntil = Math.max(hitEdgeUntil, tick + 8);
                fovKick = Math.max(fovKick, 3.2);
            } else if (selfCaster && d2 <= 64.0 * 64.0 || d2 <= 24.0 * 24.0) {
                triggerShake(0.62f, 5);
                hitEdgeUntil = Math.max(hitEdgeUntil, tick + 4);
            }
        }
    }

    /** 供 SlashImpactClient 在领域内命中时调用：补充额外斩击火花与微震，不改变非领域打击。 */
    public static void onSlashImpact(Vec3 center, boolean killed) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (!inActiveShrine(center)) return;
        if (mc.player.position().distanceToSqr(center) <= 36.0 * 36.0) {
            triggerShake(killed ? 1.30f : 0.58f, killed ? 8 : 5);
            hitEdgeUntil = Math.max(hitEdgeUntil, tick + (killed ? 7 : 3));
        }
        for (int i = 0; i < (killed ? 10 : 4); i++) {
            mc.level.addParticle(i % 2 == 0 ? ParticleTypes.CRIT : WHITE_SPARK_DUST,
                center.x + (RNG.nextDouble() - 0.5) * 0.6,
                center.y + (RNG.nextDouble() - 0.5) * 0.6,
                center.z + (RNG.nextDouble() - 0.5) * 0.6,
                (RNG.nextDouble() - 0.5) * 0.45, 0.1 + RNG.nextDouble() * 0.25, (RNG.nextDouble() - 0.5) * 0.45);
        }
    }

    /** 供 Client.hud 使用：大字与顶部电影黑边展示期间隐藏顶部小字，避免重影在黑边里。 */
    public static boolean showingCinematicTitle() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        Vec3 pos = mc.player.position();
        for (SealState seal : SEALS.values()) {
            if (pos.distanceToSqr(seal.center) <= 72.0 * 72.0) return true;
        }
        for (ShrineState st : SHRINES.values()) {
            if (DomainWorldRenderer.clashing(st.owner) || st.burstAt < 0) continue;
            if (pos.distanceToSqr(st.center) <= (double) st.radius * st.radius && tick - st.burstAt < 68L) return true;
        }
        return false;
    }

    public static boolean inActiveShrine(Vec3 pos) {
        for (ShrineState st : SHRINES.values()) {
            if (DomainWorldRenderer.clashing(st.owner)) continue;
            if (pos.distanceToSqr(st.center) <= (double) st.radius * st.radius) return true;
        }
        return false;
    }

    /** 供 Client.java 使用：神龛破土而出的爆发缓出曲线（前 18 刻疾冲而出 + 沉重顿挫落定）。 */
    public static double shrineRise(int ownerId, double age) {
        double t = Math.max(0.0, Math.min(1.0, age / 18.0));
        double ease = 1.0 - Math.pow(1.0 - t, 4.0);
        // 第 14~24 刻给一点极克制的破土顿挫微弹（约 +0.18 格再压实回 1.0）
        double settle = age > 12.0 && age < 26.0
            ? Math.sin((age - 12.0) / 14.0 * Math.PI) * 0.036
            : 0.0;
        return ease + settle;
    }

    /** 供 CastHands.java 使用：结印蓄势期间与展开瞬间的双手微颤幅度（仅技能 5）。 */
    public static double sealHandTremor(int ownerId, float partial) {
        SealState seal = SEALS.get(ownerId);
        if (seal != null) {
            double age = Math.max(0.0, tick - seal.born + partial);
            double progress = Math.min(1.0, age / seal.openTicks);
            double base = progress * progress * 0.018;
            if (seal.stillEye) base *= 1.65; // 60–80 刻暴风眼临爆前高频微颤
            return Math.sin((tick + partial) * 3.7) * base;
        }
        ShrineState st = SHRINES.get(ownerId);
        if (st != null && st.burstAt >= 0) {
            double since = tick - st.burstAt + partial;
            if (since >= 0.0 && since < 14.0) {
                return Math.sin(since * 4.5) * 0.032 * (1.0 - since / 14.0);
            }
        }
        return 0.0;
    }

    private static void spawnBlade(Vec3 pos, float length, float width, int rgb, int life, boolean focused) {
        if (BLADES.size() >= MAX_BLADES) {
            int idx = -1;
            for (int i = 0; i < BLADES.size(); i++) {
                if (!BLADES.get(i).focused) { idx = i; break; }
            }
            BLADES.remove(idx >= 0 ? idx : 0);
        }
        double y = RNG.nextDouble() * 2.0 - 1.0;
        double a = RNG.nextDouble() * Math.PI * 2.0;
        double f = Math.sqrt(Math.max(0.0, 1.0 - y * y));
        Vec3 axis = new Vec3(Math.cos(a) * f, y, Math.sin(a) * f).normalize();
        Vec3 ref = Math.abs(axis.y) < 0.85 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 normal = axis.cross(ref).normalize();
        double roll = RNG.nextDouble() * Math.PI * 2.0;
        Vec3 binorm = axis.cross(normal).normalize();
        Vec3 rotNormal = normal.scale(Math.cos(roll)).add(binorm.scale(Math.sin(roll))).normalize();
        float bend = (RNG.nextFloat() - 0.5f) * (focused ? 0.55f : 0.35f);
        BLADES.add(new Slash3D(pos, axis, rotNormal, length, width, bend, rgb, tick, life, focused));
    }

    private static void addScar(Vec3 approxPos, float radius, float yaw, int rgb, int life) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        double y = approxPos.y;
        BlockPos bp = BlockPos.containing(approxPos.x, approxPos.y, approxPos.z);
        if (mc.level.hasChunkAt(bp)) {
            int surf = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bp.getX(), bp.getZ());
            if (Math.abs(surf - approxPos.y) <= 10.0) y = surf + 0.06;
            else y = Math.floor(approxPos.y) + 0.06;
        }
        if (SCARS.size() >= MAX_SCARS) SCARS.remove(0);
        SCARS.add(new GroundScar(new Vec3(approxPos.x, y, approxPos.z), radius, yaw, rgb, tick, life));
    }

    private static void addDome(Vec3 center, float maxRadius, float height, int rgb, int life, boolean pillar) {
        if (DOMES.size() >= MAX_DOMES) DOMES.remove(0);
        DOMES.add(new ShockDome(center, maxRadius, height, rgb, tick, life, pillar));
    }

    private static int accentRgb(long flags) {
        if ((flags & SukunaDomainFx.FLAG_BLUE_VOID) != 0L) return 0xFF42C4FF;
        if ((flags & SukunaDomainFx.FLAG_SOUL) != 0L) return 0xFF56D2FF;
        if ((flags & SukunaDomainFx.FLAG_BURNING) != 0L) return 0xFFFF4E1C;
        return 0xFFFF1E34;
    }

    private static float styleMode(long flags) {
        if ((flags & SukunaDomainFx.FLAG_VOID) != 0L) return 3.0f;
        if ((flags & SukunaDomainFx.FLAG_SOUL) != 0L) return 2.0f;
        if ((flags & SukunaDomainFx.FLAG_BURNING) != 0L) return 1.0f;
        return 0.0f;
    }

    // ------------------------------------------------------------ 每刻更新
    @SubscribeEvent
    public static void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (world != mc.level) {
            clear();
            world = mc.level;
        }
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        tick++;

        // 清理过期对象
        SPARES.removeIf(s -> {
            if (tick >= s.end) {
                PhotonFx.stop(s.handle);
                return true;
            }
            return false;
        });
        SEALS.values().removeIf(s -> tick - s.born > s.openTicks + 25);
        SHRINES.values().removeIf(s -> tick >= s.end);
        COLLAPSES.values().removeIf(c -> tick - c.born >= c.life);
        BLADES.removeIf(b -> tick - b.born >= b.life);
        SCARS.removeIf(s -> tick - s.born >= s.life);
        DOMES.removeIf(d -> tick - d.born >= d.life);

        var player = mc.player;

        // ① 结印期渐进粒子与微震（0..80 刻）
        double desiredFovOffset = 0.0;
        for (SealState seal : SEALS.values()) {
            Entity caster = mc.level.getEntity(seal.owner);
            if (caster != null) seal.center = caster.position();
            long age = tick - seal.born;
            double p = Math.min(1.0, age / (double) seal.openTicks);
            boolean near = player.position().distanceToSqr(seal.center) <= 64.0 * 64.0;
            if (near) {
                // FOV 渐进压缩：前 60 刻压 -11%，60–80 刻暴风眼压至 -15%
                double compress = seal.stillEye ? -14.5 : -10.5 * (p * p);
                desiredFovOffset = Math.min(desiredFovOffset, compress);
                if (age >= 36 && age % 8 == 0) {
                    triggerShake((float) (0.18 + 0.32 * p), 6);
                }
            }
            // 聚能血红气流向施术者脚底收束
            int dustN = seal.stillEye ? 10 : 5;
            double ringR = seal.stillEye ? 2.2 + (1.0 - Math.min(1.0, (tick - seal.stillEyeAt) / 20.0)) * 5.0 : 5.5 - p * 3.2;
            for (int i = 0; i < dustN; i++) {
                double a = tick * 0.28 + i * (Math.PI * 2.0 / dustN) + RNG.nextDouble() * 0.3;
                double x = seal.center.x + Math.cos(a) * ringR;
                double y = seal.center.y + 0.2 + RNG.nextDouble() * 2.4;
                double z = seal.center.z + Math.sin(a) * ringR;
                Vec3 inward = seal.center.add(0, 1.1, 0).subtract(x, y, z).scale(0.10);
                mc.level.addParticle(i % 3 == 0 ? DARK_ASH_DUST : CRIMSON_DUST, x, y, z, inward.x, inward.y + 0.03, inward.z);
            }
            if (seal.stillEye && tick % 4 == 0) {
                Vec3 shrinePos = seal.center.add(seal.shrineOffset);
                for (int i = 0; i < 6; i++) {
                    double a = RNG.nextDouble() * Math.PI * 2.0;
                    double rr = 1.5 + RNG.nextDouble() * 6.5;
                    mc.level.addParticle(DARK_ASH_DUST,
                        shrinePos.x + Math.cos(a) * rr, shrinePos.y + 0.2, shrinePos.z + Math.sin(a) * rr,
                        0, 0.22 + RNG.nextDouble() * 0.16, 0);
                }
            }
        }

        // ② 活跃领域：近身 3D 狂岚刀阵 + 视觉地面斩痕刻蚀与扬尘
        for (ShrineState st : SHRINES.values()) {
            if (DomainWorldRenderer.clashing(st.owner)) continue;
            if (player.position().distanceToSqr(st.center) > (st.radius + 48.0) * (st.radius + 48.0)) continue;

            // 每刻在玩家视野周边补 2~3 道高对比度 3D 斩刃（绝不贴脸糊屏，保持 5~32 格纵深）
            int mainRgb = accentRgb(st.flags);
            for (int i = 0; i < 3; i++) {
                double a = RNG.nextDouble() * Math.PI * 2.0;
                double dist = 5.5 + RNG.nextDouble() * 26.5;
                Vec3 pos = player.position().add(Math.cos(a) * dist, -1.5 + RNG.nextDouble() * 14.0, Math.sin(a) * dist);
                if (pos.distanceToSqr(st.center) > (double) st.radius * st.radius) continue;
                boolean white = RNG.nextInt(3) == 0;
                spawnBlade(pos, 5.5f + RNG.nextFloat() * 13.5f, white ? 0.14f : 0.22f,
                    white ? 0xFFFFF4EE : mainRgb, 7 + RNG.nextInt(5), false);
            }

            // 每 5 刻在地面刷出视觉斩痕刻蚀 + 碎尘烟雾（纯视觉，不改方块）
            if (tick % 5 == 0) {
                double a = RNG.nextDouble() * Math.PI * 2.0;
                double dist = 4.0 + RNG.nextDouble() * 22.0;
                Vec3 spot = player.position().add(Math.cos(a) * dist, 0, Math.sin(a) * dist);
                if (spot.distanceToSqr(st.center) <= (double) st.radius * st.radius) {
                    addScar(spot, 2.2f + RNG.nextFloat() * 3.4f, RNG.nextFloat() * 360f, mainRgb, 34 + RNG.nextInt(16));
                    mc.level.addParticle(ParticleTypes.ASH, spot.x, spot.y + 0.4, spot.z, 0, 0.08, 0);
                    mc.level.addParticle(DARK_ASH_DUST, spot.x, spot.y + 0.25, spot.z,
                        (RNG.nextDouble() - 0.5) * 0.14, 0.12 + RNG.nextDouble() * 0.12, (RNG.nextDouble() - 0.5) * 0.14);
                }
            }
        }

        // ③ 收尾崩解期：神龛四周飘散余烬碎屑
        for (CollapseState c : COLLAPSES.values()) {
            if (tick % 2 != 0) continue;
            for (int i = 0; i < 6; i++) {
                double a = RNG.nextDouble() * Math.PI * 2.0;
                double r = 1.0 + RNG.nextDouble() * 6.5;
                mc.level.addParticle(i % 2 == 0 ? CRIMSON_DUST : ParticleTypes.ASH,
                    c.shrine.x + Math.cos(a) * r, c.shrine.y + 0.5 + RNG.nextDouble() * 5.0, c.shrine.z + Math.sin(a) * r,
                    (RNG.nextDouble() - 0.5) * 0.18, 0.14 + RNG.nextDouble() * 0.15, (RNG.nextDouble() - 0.5) * 0.18);
            }
        }

        // 平滑推进 FOV 偏移与弹性弹开衰减
        fovCurrentOffset += (desiredFovOffset - fovCurrentOffset) * 0.18;
        fovKick *= 0.80;
        if (Math.abs(fovCurrentOffset) < 0.02) fovCurrentOffset = 0.0;
        if (Math.abs(fovKick) < 0.02) fovKick = 0.0;
    }

    // ------------------------------------------------------------ 镜头 / FOV / 雾色接入（由 Client.java 委托）
    public static void applyCamera(ViewportEvent.ComputeCameraAngles e) {
        if (tick >= shakeUntil || shakeAmp <= 0.001f) return;
        float rem = Math.max(0f, (shakeUntil - tick - (float) e.getPartialTick()) / Math.max(1f, shakeDur));
        float env = rem * rem; // 指数衰减：初击刚猛、收尾利落不晕
        double phase = tick + e.getPartialTick();
        float roll = (float) (Math.sin(phase * 2.85) * 1.05 + Math.cos(phase * 4.3) * 0.42) * shakeAmp * env;
        float pitch = (float) (Math.cos(phase * 2.35) * 0.78 + Math.sin(phase * 3.9) * 0.30) * shakeAmp * env;
        float yaw = (float) (Math.sin(phase * 3.15) * 0.48) * shakeAmp * env;
        e.setRoll(e.getRoll() + roll);
        e.setPitch(e.getPitch() + pitch);
        e.setYaw(e.getYaw() + yaw);
    }

    public static void applyFov(ViewportEvent.ComputeFov e) {
        if (!e.usedConfiguredFov()) return;
        double delta = fovCurrentOffset + fovKick;
        if (Math.abs(delta) < 0.05) return;
        double next = Math.max(30.0, Math.min(135.0, e.getFOV() + delta));
        e.setFOV(next);
    }

    /** 结印/活跃/收尾期间的统一血雾权重（0 = 无影响，1 = 领域全开）。 */
    private static class AtmosSample {
        float weight;
        float style;
        float burst;
        boolean insideActive;
    }

    private static AtmosSample sampleAtmos(float partial) {
        AtmosSample out = new AtmosSample();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return out;
        Vec3 pos = mc.player.position();

        for (ShrineState st : SHRINES.values()) {
            if (DomainWorldRenderer.clashing(st.owner)) continue;
            if (pos.distanceToSqr(st.center) <= (double) st.radius * st.radius) {
                out.weight = 1.0f;
                out.style = styleMode(st.flags);
                out.insideActive = true;
                if (st.burstAt >= 0) {
                    float since = (float) (tick - st.burstAt + partial);
                    if (since >= 0f && since < 28f) out.burst = 1.0f - since / 28f;
                }
                return out;
            }
        }
        for (SealState seal : SEALS.values()) {
            if (pos.distanceToSqr(seal.center) <= 72.0 * 72.0) {
                float p = Math.min(1.0f, Math.max(0f, (float) (tick - seal.born + partial) / seal.openTicks));
                float w = seal.stillEye ? (0.42f + 0.16f * Math.min(1f, (float) (tick - seal.stillEyeAt + partial) / 20f))
                    : (p * p * 0.42f);
                if (w > out.weight) {
                    out.weight = w;
                    out.style = styleMode(seal.flags);
                }
            }
        }
        for (CollapseState c : COLLAPSES.values()) {
            if (pos.distanceToSqr(c.center) <= (double) c.radius * c.radius) {
                float w = Math.max(0f, 1.0f - (float) (tick - c.born + partial) / c.life);
                w = w * w;
                if (w > out.weight) {
                    out.weight = w;
                    out.style = styleMode(c.flags);
                }
            }
        }
        return out;
    }

    /** 仅在宿傩结印/展开/收尾范围内接管雾色，完全不影响其他领域。 */
    public static boolean applyFogColor(ViewportEvent.ComputeFogColor e) {
        if (ObserverClient.white()) return false;
        if (SEALS.isEmpty() && SHRINES.isEmpty() && COLLAPSES.isEmpty()) return false;
        AtmosSample s = sampleAtmos((float) e.getPartialTick());
        if (s.weight <= 0.01f) return false;
        float tr = s.style >= 2.5f ? 0.17f : (s.style >= 0.5f && s.style < 1.5f ? 0.30f : 0.25f);
        float tg = s.style >= 0.5f && s.style < 1.5f ? 0.032f : 0.014f;
        float tb = s.style >= 1.5f && s.style < 2.5f ? 0.048f : 0.026f;
        if (s.burst > 0.01f) {
            tr = Math.min(1f, tr + s.burst * 0.32f);
            tg = Math.min(1f, tg + s.burst * 0.06f);
            tb = Math.min(1f, tb + s.burst * 0.06f);
        }
        float w = s.weight;
        e.setRed(e.getRed() * (1f - w) + tr * w);
        e.setGreen(e.getGreen() * (1f - w) + tg * w);
        e.setBlue(e.getBlue() * (1f - w) + tb * w);
        return true;
    }

    /** 平滑收缩/恢复雾距：领域内 54 格保证神龛剪影与 3D 刀阵的宏大纵深，同时自然隐去 200 格边界。 */
    public static boolean applyFogDistance(ViewportEvent.RenderFog e) {
        if (ObserverClient.white() || e.getType() != net.minecraft.world.level.material.FogType.NONE) return false;
        if (SEALS.isEmpty() && SHRINES.isEmpty() && COLLAPSES.isEmpty()) return false;
        AtmosSample s = sampleAtmos((float) e.getPartialTick());
        if (s.weight <= 0.01f) return false;
        float targetFar = s.style >= 2.5f ? 38f : 54f;
        float far = targetFar + (1f - s.weight) * 165f;
        float near = 1.6f + (1f - s.weight) * 10f;
        e.setNearPlaneDistance(near);
        e.setFarPlaneDistance(far);
        e.setCanceled(true);
        return true;
    }

    // ------------------------------------------------------------ 360° 血色炼狱穹顶着色器渲染（由 Client.java 在 AFTER_SKY 调用）
    public static boolean renderSky(RenderLevelStageEvent e) {
        if (SEALS.isEmpty() && SHRINES.isEmpty() && COLLAPSES.isEmpty()) return false;
        AtmosSample s = sampleAtmos(e.getPartialTick());
        if (s.weight <= 0.01f) return false;
        ShaderInstance shader = SukunaDomainShaders.sky;
        if (shader == null) return false;

        PoseStack ps = e.getPoseStack();
        float timeSec = (tick + e.getPartialTick()) * 0.05f;

        boolean prevDepth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int prevSrcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int prevDstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int prevSrcA = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int prevDstA = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        ShaderInstance prevShader = RenderSystem.getShader();

        ps.pushPose();
        try {
            OPAQUE_BLEND.apply();
            VANILLA_BLEND.apply();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            setUniform(shader, "ShrineTime", timeSec);
            setUniform(shader, "ShrineExpand", s.weight);
            setUniform(shader, "ShrineStyle", s.style);
            setUniform(shader, "ShrineBurst", s.burst);

            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
            Matrix4f mat = ps.last().pose();
            int rings = 16, segs = 32;
            float r = 150f;
            for (int i = 0; i < rings; i++) {
                double lat0 = Math.PI * (-0.5 + (double) i / rings);
                double lat1 = Math.PI * (-0.5 + (double) (i + 1) / rings);
                float y0 = (float) (Math.sin(lat0) * r);
                float y1 = (float) (Math.sin(lat1) * r);
                float rr0 = (float) (Math.cos(lat0) * r);
                float rr1 = (float) (Math.cos(lat1) * r);
                float v0 = (float) i / rings;
                float v1 = (float) (i + 1) / rings;
                for (int j = 0; j < segs; j++) {
                    double a0 = 2.0 * Math.PI * j / segs;
                    double a1 = 2.0 * Math.PI * (j + 1) / segs;
                    float u0 = (float) j / segs;
                    float u1 = (float) (j + 1) / segs;
                    float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
                    float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                    b.vertex(mat, c0 * rr0, y0, s0 * rr0).color(255, 255, 255, 255).uv(u0, v0).endVertex();
                    b.vertex(mat, c1 * rr0, y0, s1 * rr0).color(255, 255, 255, 255).uv(u1, v0).endVertex();
                    b.vertex(mat, c1 * rr1, y1, s1 * rr1).color(255, 255, 255, 255).uv(u1, v1).endVertex();
                    b.vertex(mat, c0 * rr1, y1, s0 * rr1).color(255, 255, 255, 255).uv(u0, v1).endVertex();
                }
            }
            BufferUploader.drawWithShader(b.end());
            return true;
        } finally {
            ps.popPose();
            restoreGl(prevDepth, prevBlend, prevCull, prevDepthMask, prevSrcRgb, prevDstRgb, prevSrcA, prevDstA, prevShader);
        }
    }

    // ------------------------------------------------------------ 3D 世界特效渲染（立体锋刃 + 地面斩痕 + 冲击穹壳 + 退场下沉神龛）
    @SubscribeEvent
    public static void renderWorld(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (BLADES.isEmpty() && SCARS.isEmpty() && DOMES.isEmpty() && COLLAPSES.isEmpty() && SEALS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        PoseStack ps = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        float partial = e.getPartialTick();

        // ① 退场崩解中的神龛（26 刻沉降回大地，告别 1 帧蒸发）
        if (!COLLAPSES.isEmpty()) {
            MultiBufferSource.BufferSource source = mc.renderBuffers().bufferSource();
            ps.pushPose();
            ps.translate(-cam.x, -cam.y, -cam.z);
            for (CollapseState c : COLLAPSES.values()) {
                float p = Math.min(1f, (tick - c.born + partial) / c.life);
                double sink = p * p * 6.8;
                ps.pushPose();
                ps.translate(c.shrine.x, c.shrine.y + 0.1 - sink, c.shrine.z);
                ps.mulPose(Axis.YP.rotationDegrees(c.yaw));
                boolean burning = (c.flags & SukunaDomainFx.FLAG_BURNING) != 0L;
                boolean soul = (c.flags & SukunaDomainFx.FLAG_SOUL) != 0L;
                if ((c.flags & SukunaDomainFx.FLAG_VOID) != 0L) {
                    VoidBossClient.renderShrine(ps, source, 40f + p * 20f, c.owner);
                } else {
                    ShrineModel.render(ps, source, burning, soul, 60f + p * 60f);
                }
                ps.popPose();
            }
            source.endBatch();
            ps.popPose();
        }

        if (BLADES.isEmpty() && SCARS.isEmpty() && DOMES.isEmpty() && SEALS.isEmpty()) return;

        boolean prevDepth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int prevSrcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int prevDstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int prevSrcA = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int prevDstA = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        ShaderInstance prevShader = RenderSystem.getShader();

        ShaderInstance shader = SukunaDomainShaders.slash;
        float timeSec = (tick + partial) * 0.05f;

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        try {
            OPAQUE_BLEND.apply();
            VANILLA_BLEND.apply();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.enableBlend();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

            // ② 地面斩痕刻蚀与结印血阵预兆（Mode 1，加法辉光）
            if (!SCARS.isEmpty() || !SEALS.isEmpty()) {
                RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
                if (shader != null) {
                    RenderSystem.setShader(() -> shader);
                    setUniform(shader, "EffectTime", timeSec);
                    setUniform(shader, "EffectProgress", 0.5f);
                    setUniform(shader, "EffectMode", 1.0f);
                } else {
                    RenderSystem.setShader(GameRenderer::getPositionColorShader);
                }
                BufferBuilder b = Tesselator.getInstance().getBuilder();
                b.begin(VertexFormat.Mode.QUADS, shader != null ? DefaultVertexFormat.POSITION_COLOR_TEX : DefaultVertexFormat.POSITION_COLOR);
                Matrix4f mat = ps.last().pose();
                for (GroundScar sc : SCARS) {
                    float age = tick - sc.born + partial;
                    float fade = Math.max(0f, 1f - age / sc.life);
                    float alpha = Math.min(1f, age / 2.5f) * fade * 0.85f;
                    drawGroundDisc(b, mat, sc.pos, sc.radius, sc.yaw, sc.rgb, alpha, shader != null);
                }
                for (SealState seal : SEALS.values()) {
                    float age = tick - seal.born + partial;
                    float p = Math.min(1f, age / seal.openTicks);
                    int rgb = accentRgb(seal.flags);
                    drawGroundDisc(b, mat, seal.center.add(0, 0.08, 0), 2.5f + p * 5.5f, age * 4.0f, rgb, 0.35f + p * 0.55f, shader != null);
                    if (seal.stillEye) {
                        float sp = Math.min(1f, (tick - seal.stillEyeAt + partial) / 20f);
                        drawGroundDisc(b, mat, seal.center.add(seal.shrineOffset).add(0, 0.09, 0),
                            4.0f + sp * 7.5f, -age * 6.0f, 0xFFFF2436, 0.55f + sp * 0.40f, shader != null);
                    }
                }
                BufferUploader.drawWithShader(b.end());
            }

            // ③ 3D 凌厉斩刃（Mode 0：实心暗红黑边 + 炽白刀脊，保留明暗冲击对比）
            if (!BLADES.isEmpty()) {
                RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
                if (shader != null) {
                    RenderSystem.setShader(() -> shader);
                    setUniform(shader, "EffectTime", timeSec);
                    setUniform(shader, "EffectProgress", 0.25f);
                    setUniform(shader, "EffectMode", 0.0f);
                } else {
                    RenderSystem.setShader(GameRenderer::getPositionColorShader);
                }
                BufferBuilder b = Tesselator.getInstance().getBuilder();
                b.begin(VertexFormat.Mode.QUADS, shader != null ? DefaultVertexFormat.POSITION_COLOR_TEX : DefaultVertexFormat.POSITION_COLOR);
                Matrix4f mat = ps.last().pose();
                for (Slash3D sl : BLADES) {
                    float age = tick - sl.born + partial;
                    float prog = Math.max(0f, Math.min(1f, age / sl.life));
                    // 极速 1.8 刻斩出 → 短暂高能滞留 → 锐利收束消散
                    float sweep = Math.min(1f, age / 1.8f);
                    float fade = prog < 0.25f ? 1.0f : (1.0f - (prog - 0.25f) / 0.75f);
                    fade = fade * fade;
                    drawCurvedBlade3D(b, mat, sl, sweep, fade, cam, shader != null);
                }
                BufferUploader.drawWithShader(b.end());
            }

            // ④ 领域破土冲击穹壳与贯天血柱（Mode 2，加法高能）
            if (!DOMES.isEmpty()) {
                RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
                if (shader != null) {
                    RenderSystem.setShader(() -> shader);
                    setUniform(shader, "EffectTime", timeSec);
                    setUniform(shader, "EffectProgress", 0.5f);
                    setUniform(shader, "EffectMode", 2.0f);
                } else {
                    RenderSystem.setShader(GameRenderer::getPositionColorShader);
                }
                BufferBuilder b = Tesselator.getInstance().getBuilder();
                b.begin(VertexFormat.Mode.QUADS, shader != null ? DefaultVertexFormat.POSITION_COLOR_TEX : DefaultVertexFormat.POSITION_COLOR);
                Matrix4f mat = ps.last().pose();
                for (ShockDome d : DOMES) {
                    float age = tick - d.born + partial;
                    float prog = Math.max(0f, Math.min(1f, age / d.life));
                    float ease = 1f - (float) Math.pow(1f - prog, 3.0);
                    float alpha = (1f - prog) * (1f - prog);
                    if (d.pillar) {
                        drawEnergyCylinder(b, mat, d.center, d.maxRadius * (1.25f - 0.55f * prog), d.height * Math.min(1f, prog * 3.0f), d.rgb, alpha * 0.78f, shader != null);
                    } else {
                        drawShockShell(b, mat, d.center, Math.max(1.2f, d.maxRadius * ease), d.height * (0.4f + 0.6f * ease), d.rgb, alpha * 0.72f, shader != null);
                    }
                }
                BufferUploader.drawWithShader(b.end());
            }
        } finally {
            ps.popPose();
            restoreGl(prevDepth, prevBlend, prevCull, prevDepthMask, prevSrcRgb, prevDstRgb, prevSrcA, prevDstA, prevShader);
        }
    }

    private static void drawGroundDisc(BufferBuilder b, Matrix4f mat, Vec3 center, float radius, float yawDeg, int rgb, float alpha, boolean hasUv) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, bl = rgb & 255;
        int a = Math.max(0, Math.min(255, (int) (alpha * 255f)));
        if (a <= 2) return;
        double rad = Math.toRadians(yawDeg);
        double cs = Math.cos(rad) * radius, sn = Math.sin(rad) * radius;
        float x0 = (float) (center.x - cs + sn), z0 = (float) (center.z - sn - cs);
        float x1 = (float) (center.x + cs + sn), z1 = (float) (center.z + sn - cs);
        float x2 = (float) (center.x + cs - sn), z2 = (float) (center.z + sn + cs);
        float x3 = (float) (center.x - cs - sn), z3 = (float) (center.z - sn + cs);
        float y = (float) center.y;
        putVert(b, mat, x0, y, z0, r, g, bl, a, 0f, 0f, hasUv);
        putVert(b, mat, x1, y, z1, r, g, bl, a, 1f, 0f, hasUv);
        putVert(b, mat, x2, y, z2, r, g, bl, a, 1f, 1f, hasUv);
        putVert(b, mat, x3, y, z3, r, g, bl, a, 0f, 1f, hasUv);
    }

    /** 6 段立体弯曲斩刃（双交叉面，任何视角都能看清刀身厚度与锋利弧度）。 */
    private static void drawCurvedBlade3D(BufferBuilder b, Matrix4f mat, Slash3D sl, float sweep, float alpha, Vec3 cam, boolean hasUv) {
        int a = Math.max(0, Math.min(255, (int) (alpha * 255f)));
        if (a <= 3 || sweep <= 0.02f) return;
        int r = (sl.rgb >> 16) & 255, g = (sl.rgb >> 8) & 255, bl = sl.rgb & 255;
        Vec3 camSide = sl.axis.cross(cam.subtract(sl.pos));
        if (camSide.lengthSqr() < 1e-6) camSide = sl.normal;
        else camSide = camSide.normalize();
        Vec3 crossSide = sl.axis.cross(camSide).normalize();

        double halfLen = sl.length * 0.5 * sweep;
        int segs = 6;
        // 画主刀面（朝向相机兼立体微弯）+ 交叉刀脊面（强化 3D 体积感）
        for (int plane = 0; plane < 2; plane++) {
            Vec3 wDir = plane == 0 ? camSide : crossSide;
            double wScale = plane == 0 ? sl.width : sl.width * 0.55;
            int pa = plane == 0 ? a : (int) (a * 0.72f);
            for (int i = 0; i < segs; i++) {
                float u0 = (float) i / segs;
                float u1 = (float) (i + 1) / segs;
                double s0 = (u0 * 2.0 - 1.0) * halfLen;
                double s1 = (u1 * 2.0 - 1.0) * halfLen;
                double b0 = (1.0 - (u0 * 2.0 - 1.0) * (u0 * 2.0 - 1.0)) * sl.arcBend * sl.length * 0.14;
                double b1 = (1.0 - (u1 * 2.0 - 1.0) * (u1 * 2.0 - 1.0)) * sl.arcBend * sl.length * 0.14;
                Vec3 p0 = sl.pos.add(sl.axis.scale(s0)).add(sl.normal.scale(b0));
                Vec3 p1 = sl.pos.add(sl.axis.scale(s1)).add(sl.normal.scale(b1));
                Vec3 off = wDir.scale(wScale);
                putVert(b, mat, (float) (p0.x - off.x), (float) (p0.y - off.y), (float) (p0.z - off.z), r, g, bl, pa, u0, 0f, hasUv);
                putVert(b, mat, (float) (p1.x - off.x), (float) (p1.y - off.y), (float) (p1.z - off.z), r, g, bl, pa, u1, 0f, hasUv);
                putVert(b, mat, (float) (p1.x + off.x), (float) (p1.y + off.y), (float) (p1.z + off.z), r, g, bl, pa, u1, 1f, hasUv);
                putVert(b, mat, (float) (p0.x + off.x), (float) (p0.y + off.y), (float) (p0.z + off.z), r, g, bl, pa, u0, 1f, hasUv);
            }
        }
    }

    private static void drawShockShell(BufferBuilder b, Matrix4f mat, Vec3 center, float radius, float height, int rgb, float alpha, boolean hasUv) {
        int a = Math.max(0, Math.min(255, (int) (alpha * 255f)));
        if (a <= 3) return;
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, bl = rgb & 255;
        int segs = 28, bands = 6;
        for (int bi = 0; bi < bands; bi++) {
            float v0 = (float) bi / bands;
            float v1 = (float) (bi + 1) / bands;
            double e0 = v0 * Math.PI * 0.48;
            double e1 = v1 * Math.PI * 0.48;
            float rr0 = (float) (Math.cos(e0) * radius), y0 = (float) (center.y + Math.sin(e0) * height);
            float rr1 = (float) (Math.cos(e1) * radius), y1 = (float) (center.y + Math.sin(e1) * height);
            for (int si = 0; si < segs; si++) {
                float u0 = (float) si / segs, u1 = (float) (si + 1) / segs;
                double a0 = u0 * Math.PI * 2.0, a1 = u1 * Math.PI * 2.0;
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
                float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                putVert(b, mat, (float) center.x + c0 * rr0, y0, (float) center.z + s0 * rr0, r, g, bl, a, u0, v0, hasUv);
                putVert(b, mat, (float) center.x + c1 * rr0, y0, (float) center.z + s1 * rr0, r, g, bl, a, u1, v0, hasUv);
                putVert(b, mat, (float) center.x + c1 * rr1, y1, (float) center.z + s1 * rr1, r, g, bl, a, u1, v1, hasUv);
                putVert(b, mat, (float) center.x + c0 * rr1, y1, (float) center.z + s0 * rr1, r, g, bl, a, u0, v1, hasUv);
            }
        }
    }

    private static void drawEnergyCylinder(BufferBuilder b, Matrix4f mat, Vec3 base, float radius, float height, int rgb, float alpha, boolean hasUv) {
        int a = Math.max(0, Math.min(255, (int) (alpha * 255f)));
        if (a <= 3 || height < 0.5f) return;
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, bl = rgb & 255;
        int segs = 20;
        for (int si = 0; si < segs; si++) {
            float u0 = (float) si / segs, u1 = (float) (si + 1) / segs;
            double a0 = u0 * Math.PI * 2.0, a1 = u1 * Math.PI * 2.0;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float y0 = (float) base.y, y1 = (float) (base.y + height);
            float rTop = radius * 1.45f;
            putVert(b, mat, (float) base.x + c0 * radius, y0, (float) base.z + s0 * radius, r, g, bl, a, u0, 0f, hasUv);
            putVert(b, mat, (float) base.x + c1 * radius, y0, (float) base.z + s1 * radius, r, g, bl, a, u1, 0f, hasUv);
            putVert(b, mat, (float) base.x + c1 * rTop, y1, (float) base.z + s1 * rTop, r, g, bl, a, u1, 1f, hasUv);
            putVert(b, mat, (float) base.x + c0 * rTop, y1, (float) base.z + s0 * rTop, r, g, bl, a, u0, 1f, hasUv);
        }
    }

    private static void putVert(BufferBuilder b, Matrix4f mat, float x, float y, float z,
                                int r, int g, int bl, int a, float u, float v, boolean hasUv) {
        if (hasUv) b.vertex(mat, x, y, z).color(r, g, bl, a).uv(u, v).endVertex();
        else b.vertex(mat, x, y, z).color(r, g, bl, a).endVertex();
    }

    // ------------------------------------------------------------ HUD 电影级演出与屏幕撕裂
    @SubscribeEvent
    public static void renderGuiPre(RenderGuiEvent.Pre e) {
        if (ObserverClient.active()) return;
        if (tick < severanceUntil) {
            float rem = Math.max(0f, (severanceUntil - tick - e.getPartialTick()) / Math.max(1f, severanceDur));
            if (rem > 0.01f) {
                ScreenSeverance.draw(e.getGuiGraphics(), severanceAngle, rem);
            }
        }
    }

    @SubscribeEvent
    public static void renderGuiPost(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || ObserverClient.active()) return;
        if (SEALS.isEmpty() && SHRINES.isEmpty() && tick >= flashUntil && tick >= hitEdgeUntil) return;

        GuiGraphics g = e.getGuiGraphics();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        float partial = e.getPartialTick();
        Vec3 pos = mc.player.position();

        // ① 结印蓄势期：电影上下黑边渐入 + 暗红压迫暗角 + 临爆静默闪暗
        SealState nearSeal = null;
        for (SealState seal : SEALS.values()) {
            if (pos.distanceToSqr(seal.center) <= 72.0 * 72.0) { nearSeal = seal; break; }
        }
        if (nearSeal != null) {
            float age = tick - nearSeal.born + partial;
            float p = Math.min(1f, Math.max(0f, age / nearSeal.openTicks));
            float barFrac = 0.075f * Math.min(1f, p * 1.4f);
            int barH = (int) (h * barFrac);
            int barAlpha = (int) (205 * Math.min(1f, p * 1.3f));
            if (barH > 0) {
                g.fill(0, 0, w, barH, (barAlpha << 24) | 0x050103);
                g.fill(0, h - barH, w, h, (barAlpha << 24) | 0x050103);
            }
            // 心跳血色暗角
            float beat = (float) (0.5 + 0.5 * Math.sin(age * (nearSeal.stillEye ? 0.55 : 0.30)));
            int vigBase = (int) ((32 + 74 * p + 26 * beat * p));
            drawCrimsonVignette(g, w, h, vigBase, 0x8C0414);

            // 第 76~79 刻：爆发前 0.2 秒极短压暗（强对比“蓄力深呼吸”）
            if (age >= nearSeal.openTicks - 4f) {
                float snap = Math.min(1f, (age - (nearSeal.openTicks - 4f)) / 4f);
                g.fill(0, 0, w, h, ((int) (95 * snap) << 24) | 0x080002);
            }
            if (age >= 36f) {
                float ta = Math.min(1f, (age - 36f) / 14f);
                int col = ((int) (230 * ta) << 24) | 0xFFF0EA;
                int shadowCol = ((int) (210 * ta) << 24) | 0x6E0410;
                int chantY = (int) (h * 0.28f) + 4;
                var pose = g.pose();
                pose.pushPose();
                pose.translate(w * 0.5f, chantY, 0f);
                float sc = nearSeal.stillEye ? 1.38f : 1.18f;
                pose.scale(sc, sc, 1f);
                String text = nearSeal.stillEye ? "领  域  展  开  ·  临  界" : "领  域  展  开  ……";
                g.drawCenteredString(mc.font, text, 1, 1, shadowCol);
                g.drawCenteredString(mc.font, text, 0, 0, col);
                pose.popPose();
            }
        }

        // ② 领域成形大字演出（0..74 刻）：猛然砸入放大标题 + 横贯血色刀线 + 收束电影黑边
        ShrineState active = null;
        for (ShrineState st : SHRINES.values()) {
            if (DomainWorldRenderer.clashing(st.owner)) continue;
            if (pos.distanceToSqr(st.center) <= (double) st.radius * st.radius) { active = st; break; }
        }
        if (active != null && active.burstAt >= 0) {
            float since = tick - active.burstAt + partial;
            if (since >= 0f && since < 74f) {
                // 黑边滞留至第 46 刻后丝滑收回
                float barEnv = since < 46f ? 1f : Math.max(0f, 1f - (since - 46f) / 24f);
                int barH = (int) (h * 0.082f * barEnv);
                if (barH > 0) {
                    int ba = (int) (215 * barEnv);
                    g.fill(0, 0, w, barH, (ba << 24) | 0x060103);
                    g.fill(0, h - barH, w, h, (ba << 24) | 0x060103);
                }

                int titleY = (int) (h * 0.26f);
                // 横贯屏幕的锋利猩红刀光（0..28 刻），精准落在主标题与副标题之间
                if (since < 28f) {
                    float lp = since / 28f;
                    int halfW = (int) (w * 0.44f * Math.min(1f, since / 4.5f));
                    int la = (int) (235 * (1f - lp * lp));
                    int cy = titleY + 23;
                    g.fill(w / 2 - halfW, cy - 1, w / 2 + halfW, cy + 2, (la << 24) | 0xD91026);
                    g.fill(w / 2 - (int) (halfW * 0.72f), cy, w / 2 + (int) (halfW * 0.72f), cy + 1, (la << 24) | 0xFFF2EE);
                }

                // 缩放主标题与副标题
                float alpha = since < 5f ? (since / 5f) : (since > 52f ? Math.max(0f, 1f - (since - 52f) / 22f) : 1f);
                if (alpha > 0.02f) {
                    float slam = since < 7f ? (3.1f - 0.85f * (since / 7f)) : 2.25f;
                    int ta = Math.max(4, Math.min(255, (int) (alpha * 255f)));
                    boolean blue = (active.flags & SukunaDomainFx.FLAG_BLUE_VOID) != 0L;
                    int titleRgb = blue ? 0xCCF4FF : 0xFFF3EE;
                    int shadowRgb = blue ? 0x083E80 : 0x8F0516;
                    String sub = domainTitle(active.flags);

                    var pose = g.pose();
                    pose.pushPose();
                    pose.translate(w * 0.5f, titleY, 0f);
                    pose.scale(slam, slam, 1f);
                    g.drawCenteredString(mc.font, "领  域  展  开", 1, 1, (ta << 24) | shadowRgb);
                    g.drawCenteredString(mc.font, "领  域  展  开", 0, 0, (ta << 24) | titleRgb);
                    pose.popPose();

                    if (since >= 6f) {
                        float subAlpha = Math.min(1f, (since - 6f) / 6f) * alpha;
                        int sa = Math.max(4, Math.min(255, (int) (subAlpha * 255f)));
                        pose.pushPose();
                        pose.translate(w * 0.5f, titleY + 29f, 0f);
                        pose.scale(1.32f, 1.32f, 1f);
                        g.drawCenteredString(mc.font, "—  " + sub + "  —", 0, 0, (sa << 24) | (blue ? 0x6FD8FF : 0xFF5A68));
                        pose.popPose();
                    }
                }
            }
        }

        // ③ 领域内命中斩击时的猩红边脉动（强化连斩节奏感）
        if (tick < hitEdgeUntil) {
            float hp = Math.max(0f, (hitEdgeUntil - tick - partial) / 8f);
            drawCrimsonVignette(g, w, h, (int) (68 * hp), 0xB8081C);
        }

        // ④ 爆发瞬间白红反差闪屏
        if (tick < flashUntil) {
            float fp = Math.max(0f, (flashUntil - tick - partial) / Math.max(1f, flashDur));
            int fa = (int) (255 * flashMaxAlpha * fp * fp);
            if (fa > 3) g.fill(0, 0, w, h, (fa << 24) | (flashRgb & 0xFFFFFF));
        }
    }

    private static String domainTitle(long flags) {
        if ((flags & SukunaDomainFx.FLAG_BLUE_VOID) != 0L) return "虚 空 御 厨 子 · 净 土";
        if ((flags & SukunaDomainFx.FLAG_VOID) != 0L) return "虚 空 御 厨 子";
        if ((flags & SukunaDomainFx.FLAG_SOUL) != 0L) return "灵 魂 御 厨 子";
        if ((flags & SukunaDomainFx.FLAG_BURNING) != 0L) return "燃 烧 御 厨 子";
        return "伏 魔 御 厨 子";
    }

    private static void drawCrimsonVignette(GuiGraphics g, int w, int h, int maxAlpha, int rgb) {
        int layers = 6;
        int thickX = Math.max(4, w / 28);
        int thickY = Math.max(3, h / 24);
        for (int i = 0; i < layers; i++) {
            float k = 1f - (float) i / layers;
            int a = Math.max(0, Math.min(220, (int) (maxAlpha * k * k)));
            if (a <= 1) continue;
            int c = (a << 24) | (rgb & 0xFFFFFF);
            int px = i * thickX / 2;
            int py = i * thickY / 2;
            g.fill(0, py, w, py + thickY / 2 + 1, c);
            g.fill(0, h - py - thickY / 2 - 1, w, h - py, c);
            g.fill(px, 0, px + thickX / 2 + 1, h, c);
            g.fill(w - px - thickX / 2 - 1, 0, w - px, h, c);
        }
    }

    private static void setUniform(ShaderInstance shader, String name, float val) {
        var u = shader.getUniform(name);
        if (u != null) u.set(val);
    }

    private static void restoreGl(boolean prevDepth, boolean prevBlend, boolean prevCull, boolean prevDepthMask,
                                  int prevSrcRgb, int prevDstRgb, int prevSrcA, int prevDstA, ShaderInstance prevShader) {
        OPAQUE_BLEND.apply();
        VANILLA_BLEND.apply();
        RenderSystem.blendFuncSeparate(prevSrcRgb, prevDstRgb, prevSrcA, prevDstA);
        if (prevBlend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        if (prevDepth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        if (prevCull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        RenderSystem.depthMask(prevDepthMask);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        if (prevShader != null) RenderSystem.setShader(() -> prevShader);
    }

    private SukunaDomainVisuals() {}
}
