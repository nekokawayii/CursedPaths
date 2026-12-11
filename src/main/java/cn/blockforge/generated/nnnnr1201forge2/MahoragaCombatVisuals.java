package cn.blockforge.generated.nnnnr1201forge2;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;

/** 魔虚罗战斗与适应表现的**纯客户端渲染器**（事件由 {@link ClientBootstrap} 显式注册）。
 *
 *  <p>采用自绘 3D 立体几何（{@code POSITION_COLOR} + 加色混合）+ 原版粒子 + 近距柔和震屏，
 *  与服务端发来的 {@link MahoragaVisuals} 880..891 信号精准同步，无光污染且光影下稳定可见。</p> */
public final class MahoragaCombatVisuals {
    private static final class Entry {
        final Network.Effect fx;
        final long born;
        final int life;
        Entry(Network.Effect fx, long born) {
            this.fx = fx;
            this.born = born;
            this.life = Math.max(6, fx.life());
        }
    }

    private static final List<Entry> ACTIVE = new ArrayList<>();
    private static float shakeStrength;

    public static void receive(Network.Effect e) {
        if (e.kind() == MahoragaVisuals.FX_ADAPT_BANNER) {
            MahoragaHudOverlay.receive(e);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        if (ACTIVE.size() > 96) ACTIVE.remove(0);
        ACTIVE.add(new Entry(e, level.getGameTime()));

        // 近距震屏与即时爆发粒子
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double dist = cam.distanceTo(e.position());
        float prox = (float)Math.max(0.0D, 1.0D - dist / 42.0D);
        switch (e.kind()) {
            case MahoragaVisuals.FX_SLAM_WAVE -> {
                addShake(0.95F * prox);
                spawnRingParticles(level, e.position().add(0, 0.25, 0), Math.max(3.5, e.size() * 0.75), 24, ParticleTypes.CRIT);
                level.addParticle(ParticleTypes.EXPLOSION_EMITTER, e.position().x, e.position().y + 0.5, e.position().z, 0, 0, 0);
            }
            case MahoragaVisuals.FX_WHEEL_PULSE -> {
                addShake(1.15F * prox);
                spawnRingParticles(level, e.position(), Math.max(4.0, e.size() * 0.6), 32, ParticleTypes.END_ROD);
                spawnRingParticles(level, e.position(), Math.max(2.5, e.size() * 0.4), 20, ParticleTypes.SQUID_INK);
            }
            case MahoragaVisuals.FX_WORLD_SLASH -> {
                addShake(1.45F * prox);
                Vec3 from = e.position(), to = e.direction();
                for (int i = 0; i <= 18; i++) {
                    Vec3 pt = from.lerp(to, i / 18.0D);
                    level.addParticle(ParticleTypes.END_ROD, pt.x, pt.y, pt.z, 0, 0.08, 0);
                    if (i % 3 == 0) level.addParticle(ParticleTypes.EXPLOSION, pt.x, pt.y, pt.z, 0, 0, 0);
                }
            }
            case MahoragaVisuals.FX_WORLD_CHARGE -> {
                addShake(0.35F * prox);
                spawnRingParticles(level, e.position(), 2.8, 16, ParticleTypes.END_ROD);
            }
            case MahoragaVisuals.FX_SLASH_ARC -> {
                addShake(0.32F * prox);
                spawnRingParticles(level, e.position(), Math.max(1.8, e.size() * 0.55), 14, ParticleTypes.ENCHANTED_HIT);
            }
            case MahoragaVisuals.FX_THRUST_CONE -> {
                addShake(0.30F * prox);
                Vec3 dir = e.direction().lengthSqr() > 1e-4 ? e.direction().normalize() : new Vec3(0, 0, 1);
                for (int i = 1; i <= 10; i++) {
                    Vec3 pt = e.position().add(dir.scale(i * 0.55));
                    level.addParticle(ParticleTypes.END_ROD, pt.x, pt.y, pt.z, dir.x * 0.2, dir.y * 0.2, dir.z * 0.2);
                }
            }
            case MahoragaVisuals.FX_REPEL_SHIELD -> {
                if (e.seed() == 1L) {
                    addShake(0.65F * prox);
                    spawnRingParticles(level, e.position(), Math.max(2.2, e.size() * 0.55), 24, ParticleTypes.END_ROD);
                    spawnRingParticles(level, e.position(), Math.max(1.5, e.size() * 0.35), 14, ParticleTypes.SQUID_INK);
                } else {
                    spawnRingParticles(level, e.position(), Math.max(1.2, e.size() * 0.5), 14, ParticleTypes.END_ROD);
                }
            }
            case MahoragaVisuals.FX_ADAPT_SURGE -> {
                addShake((e.seed() >= 2L ? 0.65F : 0.42F) * prox);
                spawnRingParticles(level, e.position(), 2.2, 26, ParticleTypes.END_ROD);
                spawnRingParticles(level, e.position(), 1.6, 18, ParticleTypes.ELECTRIC_SPARK);
            }
            case MahoragaVisuals.FX_PARTIAL_OPEN -> {
                addShake(0.45F * prox);
                spawnRingParticles(level, e.position().add(0, 0.25, 0), 3.4, 24, ParticleTypes.SQUID_INK);
                spawnRingParticles(level, e.position().add(0, 0.4, 0), 2.8, 22, ParticleTypes.END_ROD);
            }
            case MahoragaVisuals.FX_TRUE_STRIKE -> {
                for (int i = 0; i < 16; i++) {
                    double a = i * Math.PI * 2.0 / 16.0;
                    level.addParticle(ParticleTypes.ENCHANTED_HIT, e.position().x, e.position().y, e.position().z, Math.cos(a) * 0.35, 0.15, Math.sin(a) * 0.35);
                }
            }
            case MahoragaVisuals.FX_LEAP_TAKEOFF -> {
                addShake(0.40F * prox);
                spawnRingParticles(level, e.position().add(0, 0.2, 0), 3.0, 18, ParticleTypes.CLOUD);
            }
            default -> {}
        }
    }

    private static void addShake(float amount) {
        shakeStrength = Math.min(1.6F, Math.max(shakeStrength, amount));
    }

    private static void spawnRingParticles(ClientLevel level, Vec3 center, double radius, int count, net.minecraft.core.particles.ParticleOptions type) {
        for (int i = 0; i < count; i++) {
            double a = i * Math.PI * 2.0 / count;
            double vx = Math.cos(a) * 0.22, vz = Math.sin(a) * 0.22;
            level.addParticle(type, center.x + Math.cos(a) * radius * 0.5, center.y, center.z + Math.sin(a) * radius * 0.5, vx, 0.08, vz);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) return;
        if (shakeStrength > 0.01F) shakeStrength *= 0.80F;
        else shakeStrength = 0.0F;

        long now = level.getGameTime();
        Iterator<Entry> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Entry en = it.next();
            long age = now - en.born;
            if (age > en.life) {
                it.remove();
                continue;
            }
            // 飞行剑气沿途星火拖尾
            if (en.fx.kind() == MahoragaVisuals.FX_SWORD_WAVE) {
                float t = Math.min(1.0F, age / (float)en.life);
                Vec3 pos = en.fx.position().lerp(en.fx.direction(), t);
                level.addParticle(ParticleTypes.END_ROD, pos.x, pos.y, pos.z, 0, 0.03, 0);
            } else if (en.fx.kind() == MahoragaVisuals.FX_WORLD_CHARGE && age % 2 == 0) {
                double a = age * 0.9;
                double r = Math.max(0.4, 3.2 * (1.0 - age / (float)en.life));
                Vec3 c = en.fx.position();
                level.addParticle(ParticleTypes.END_ROD, c.x + Math.cos(a) * r, c.y + Math.sin(a * 0.7) * 0.6, c.z + Math.sin(a) * r, 0, 0.02, 0);
            }
        }
    }

    @SubscribeEvent
    public static void onCameraShake(ViewportEvent.ComputeCameraAngles e) {
        if (shakeStrength <= 0.01F) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        double t = mc.level.getGameTime() + e.getPartialTick();
        e.setYaw(e.getYaw() + (float)(Math.sin(t * 2.9) * shakeStrength * 1.4));
        e.setPitch(e.getPitch() + (float)(Math.cos(t * 3.5) * shakeStrength * 1.1));
        e.setRoll(e.getRoll() + (float)(Math.sin(t * 2.3) * shakeStrength * 0.9));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        ACTIVE.clear();
        shakeStrength = 0.0F;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + e.getPartialTick();
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f mat = ps.last().pose();

        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        for (Entry en : ACTIVE) {
            float age = Math.max(0.0F, now - en.born);
            float t = Math.min(1.0F, age / en.life);
            float fade = 1.0F - t * t;
            if (fade <= 0.02F) continue;
            Network.Effect fx = en.fx;
            if (cam.distanceToSqr(fx.position()) > 128.0D * 128.0D) continue;
            renderOne(buf, mat, cam, fx, t, fade);
        }

        BufferUploader.drawWithShader(buf.end());

        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        ps.popPose();
    }

    private static void renderOne(BufferBuilder buf, Matrix4f mat, Vec3 cam, Network.Effect fx, float t, float fade) {
        Vec3 p = fx.position();
        Vec3 q = fx.direction();
        float size = Math.max(0.5F, fx.size());
        long seed = fx.seed();

        switch (fx.kind()) {
            case MahoragaVisuals.FX_SLASH_ARC -> {
                Vec3 fwd = q.lengthSqr() > 1e-4 ? q.normalize() : new Vec3(0, 0, 1);
                Vec3 right = perp(fwd);
                Vec3 up = right.cross(fwd).normalize();
                if (seed == 1L) {
                    // 360° 旋斩大横扫双环
                    double r = size * (0.45 + 0.65 * Math.sqrt(t));
                    drawFlatRing(buf, mat, p, r, 0.35 * fade + 0.08, 0xFFD95A, 0.90F * fade, 40);
                    drawFlatRing(buf, mat, p.add(0, 0.15, 0), r * 0.82, 0.18 * fade + 0.05, 0xFFF9DC, 0.85F * fade, 36);
                } else {
                    // 弯月刀弧：0=竖劈, 2=黑金左爪, 3=反手斜劈
                    Vec3 axisA = seed == 0L ? up : (seed == 2L ? right.add(up.scale(0.35)).normalize() : right.subtract(up.scale(0.65)).normalize());
                    Vec3 axisB = fwd;
                    int outerCol = seed == 2L ? 0xD89B28 : 0xFFE066;
                    int coreCol = seed == 2L ? 0xFFE6A8 : 0xFFFFFF;
                    drawCrescentArc(buf, mat, p, axisB, axisA, size * (0.75 + 0.35 * t), 0.55 * fade + 0.12, outerCol, 0.88F * fade);
                    drawCrescentArc(buf, mat, p, axisB, axisA, size * (0.72 + 0.32 * t), 0.24 * fade + 0.06, coreCol, 0.95F * fade);
                }
            }
            case MahoragaVisuals.FX_THRUST_CONE -> {
                Vec3 dir = q.lengthSqr() > 1e-4 ? q.normalize() : new Vec3(0, 0, 1);
                Vec3 tip = p.add(dir.scale(size * (0.35 + 0.75 * Math.sqrt(t))));
                drawRibbon(buf, mat, p, tip, cam, 0.42 * fade, 0xFFE270, 0.88F * fade);
                drawRibbon(buf, mat, p, tip, cam, 0.18 * fade, 0xFFFFFF, 0.96F * fade);
                for (int i = 1; i <= 3; i++) {
                    Vec3 c = p.lerp(tip, i * 0.28);
                    drawOrientedRing(buf, mat, c, dir, (0.45 + i * 0.32) * (1.0 - t * 0.3), 0.10 * fade + 0.03, 0xFFF2B2, 0.80F * fade, 24);
                }
            }
            case MahoragaVisuals.FX_SLAM_WAVE -> {
                double r1 = size * (0.20 + 0.90 * Math.sqrt(t));
                double r2 = size * (0.12 + 0.62 * t);
                drawFlatRing(buf, mat, p.add(0, 0.22, 0), r1, 0.48 * fade + 0.10, 0xFFD448, 0.94F * fade, 44);
                drawFlatRing(buf, mat, p.add(0, 0.28, 0), r2, 0.32 * fade + 0.08, 0xFFF6D2, 0.90F * fade, 36);
                for (int i = 0; i < 8; i++) {
                    double ang = i * Math.PI * 0.25 + seed * 0.4;
                    Vec3 rim = p.add(Math.cos(ang) * r1, 0.20, Math.sin(ang) * r1);
                    drawRibbon(buf, mat, p.add(0, 0.20, 0), rim, cam, 0.18 * fade, 0xFFE888, 0.75F * fade);
                }
            }
            case MahoragaVisuals.FX_SWORD_WAVE -> {
                // 高速飞行的立体弯月正能量剑气
                Vec3 delta = q.subtract(p);
                Vec3 fwd = delta.lengthSqr() > 1e-4 ? delta.normalize() : new Vec3(0, 0, 1);
                Vec3 cur = p.lerp(q, t);
                Vec3 right = perp(fwd);
                Vec3 up = right.cross(fwd).normalize();
                Vec3 span = switch ((int)seed) {
                    case 1 -> right.scale(0.8).add(up.scale(0.6)).normalize();
                    case 2 -> right.scale(0.8).subtract(up.scale(0.6)).normalize();
                    case 3 -> up;
                    default -> right;
                };
                drawCrescentArc(buf, mat, cur, fwd, span, size * 1.15, 0.65 * fade + 0.18, 0xFFD852, 0.92F * fade);
                drawCrescentArc(buf, mat, cur, fwd, span, size * 1.05, 0.28 * fade + 0.08, 0xFFFFFF, 0.98F * fade);
                // 拖尾光丝
                Vec3 tail = p.lerp(q, Math.max(0.0F, t - 0.22F));
                drawRibbon(buf, mat, tail, cur, cam, 0.26 * fade, 0xFFF0A6, 0.65F * fade);
            }
            case MahoragaVisuals.FX_WHEEL_PULSE -> {
                double r = size * (0.18 + 0.95 * Math.sqrt(t));
                drawFlatRing(buf, mat, p, r, 0.55 * fade + 0.12, 0xFFD54A, 0.95F * fade, 48);
                drawFlatRing(buf, mat, p.add(0, 0.5 + t * 2.2, 0), r * 0.72, 0.26 * fade + 0.06, 0xFFF8DE, 0.88F * fade, 40);
                // 八握剑八道辐条光柱
                for (int i = 0; i < 8; i++) {
                    double ang = i * Math.PI * 0.25 + t * 1.4;
                    Vec3 rim = p.add(Math.cos(ang) * r, 0.0, Math.sin(ang) * r);
                    drawRibbon(buf, mat, p, rim, cam, 0.22 * fade, 0xFFE27A, 0.86F * fade);
                    Vec3 pillarTop = rim.add(0, 4.5 * (1.0 - t * 0.4), 0);
                    drawRibbon(buf, mat, rim, pillarTop, cam, 0.20 * fade, 0xFFF4C8, 0.72F * fade);
                }
            }
            case MahoragaVisuals.FX_WORLD_CHARGE -> {
                // 断界裂斩蓄力预警：空间收束金环 + 细锐预警线
                Vec3 dir = q.lengthSqr() > 1e-4 ? q.normalize() : new Vec3(0, 0, 1);
                double shrink = size * (1.15 - 0.85 * t);
                float alpha = Math.min(1.0F, 0.35F + 0.65F * t);
                drawOrientedRing(buf, mat, p, dir, shrink, 0.16, 0xFFE47A, 0.85F * alpha, 32);
                drawOrientedRing(buf, mat, p, dir, shrink * 0.58, 0.10, 0xFFFFFF, 0.95F * alpha, 28);
                drawFlatRing(buf, mat, p.subtract(0, 2.2, 0), shrink * 0.9, 0.14, 0xFFD040, 0.75F * alpha, 32);
                Vec3 warnEnd = p.add(dir.scale(26.0 * t));
                drawRibbon(buf, mat, p, warnEnd, cam, 0.08 + 0.08 * t, 0xFFF6CC, 0.55F * alpha);
            }
            case MahoragaVisuals.FX_WORLD_SLASH -> {
                // 适应·断界裂斩：贯穿白金空间裂隙 + 垂直切痕环
                Vec3 delta = q.subtract(p);
                Vec3 dir = delta.lengthSqr() > 1e-4 ? delta.normalize() : new Vec3(0, 0, 1);
                double reach = Math.min(1.0D, t * 3.8D);
                Vec3 head = p.lerp(q, reach);
                drawRibbon(buf, mat, p, head, cam, 1.35 * fade + 0.18, 0xFFD858, 0.88F * fade);
                drawRibbon(buf, mat, p, head, cam, 0.58 * fade + 0.10, 0xFFFFFF, 0.98F * fade);
                for (int i = 1; i <= 6; i++) {
                    double frac = i / 6.5D;
                    if (frac > reach) break;
                    Vec3 pt = p.lerp(q, frac);
                    drawOrientedRing(buf, mat, pt, dir, (1.4 + t * 2.4), 0.16 * fade + 0.04, 0xFFF5CC, 0.82F * fade, 24);
                }
            }
            case MahoragaVisuals.FX_RUSH_TRAIL -> {
                drawRibbon(buf, mat, p, q, cam, 0.52 * fade, 0xC89428, 0.78F * fade);
                drawRibbon(buf, mat, p, q, cam, 0.20 * fade, 0xFFF2BC, 0.90F * fade);
                drawFlatRing(buf, mat, p.subtract(0, 1.4, 0), 1.6 + t * 1.4, 0.14 * fade, 0xFFD24A, 0.75F * fade, 24);
            }
            case MahoragaVisuals.FX_REPEL_SHIELD -> {
                double r = size * (0.42 + 0.78 * Math.sqrt(t));
                int col = seed == 1L ? 0xFFE266 : (seed == 2L ? 0x9BE8FF : 0xFFD24A);
                drawFlatRing(buf, mat, p, r, (seed == 1L ? 0.34 : 0.22) * fade + 0.05, col, 0.92F * fade, 6); // 六边形金纹弹反盾
                drawFlatRing(buf, mat, p.add(0, 0.35, 0), r * 0.85, 0.14 * fade + 0.04, 0xFFFFFF, 0.85F * fade, 24);
                if (seed == 1L) {
                    // 不完全显现·法轮反震：额外 8 道斥力辐条光柱
                    for (int i = 0; i < 8; i++) {
                        double ang = i * Math.PI * 0.25 + t * 1.1;
                        Vec3 rim = p.add(Math.cos(ang) * r, 0.0, Math.sin(ang) * r);
                        drawRibbon(buf, mat, p, rim, cam, 0.14 * fade, 0xFFF2B2, 0.85F * fade);
                    }
                }
            }
            case MahoragaVisuals.FX_ADAPT_SURGE -> {
                // 转轮特效：高速旋转 45° 的八道金色辐条星芒 + 双层光环 + 冲天短神柱
                boolean major = seed >= 2L;
                double r = size * (0.65 + (major ? 1.55 : 1.15) * Math.sqrt(t));
                int mainCol = major ? 0xFFF2AA : 0xFFD852;
                drawFlatRing(buf, mat, p, r, (major ? 0.36 : 0.26) * fade + 0.06, mainCol, 0.96F * fade, 40);
                drawFlatRing(buf, mat, p.add(0, t * 1.6, 0), r * 0.68, 0.18 * fade + 0.04, 0xFFFFFF, 0.92F * fade, 32);
                double spin = t * (Math.PI * 0.5); // 顺时针急转 90° 扫过
                for (int i = 0; i < 8; i++) {
                    double ang = i * Math.PI * 0.25 + spin;
                    Vec3 rim = p.add(Math.cos(ang) * r * 1.12, 0.0, Math.sin(ang) * r * 1.12);
                    drawRibbon(buf, mat, p, rim, cam, (major ? 0.18 : 0.12) * fade, 0xFFF6CC, 0.92F * fade);
                    if (major) {
                        drawRibbon(buf, mat, rim, rim.add(0, 3.2 * (1.0 - t * 0.35), 0), cam, 0.14 * fade, 0xFFE478, 0.78F * fade);
                    }
                }
                drawRibbon(buf, mat, p.subtract(0, 0.6, 0), p.add(0, (major ? 5.5 : 3.2) * (0.4 + 0.6 * t), 0), cam, (major ? 0.38 : 0.22) * fade, 0xFFF8DE, 0.75F * fade);
            }
            case MahoragaVisuals.FX_PARTIAL_OPEN -> {
                // 不完全显现开启：脚下八芒黑金法阵 + 8 道影金辐条 + 凝聚升腾光环
                double r = Math.max(3.6, size) * (0.35 + 0.75 * Math.sqrt(t));
                drawFlatRing(buf, mat, p.add(0, 0.14, 0), r, 0.30 * fade + 0.06, 0xD8A8FF, 0.82F * fade, 36);
                drawFlatRing(buf, mat, p.add(0, 0.18, 0), r * 0.72, 0.22 * fade + 0.05, 0xFFD95A, 0.94F * fade, 32);
                drawFlatRing(buf, mat, p.add(0, 0.4 + t * 2.2, 0), r * 0.46, 0.16 * fade + 0.04, 0xFFF6D0, 0.90F * fade, 28);
                for (int i = 0; i < 8; i++) {
                    double ang = i * Math.PI * 0.25 + t * 0.9;
                    Vec3 rim = p.add(Math.cos(ang) * r, 0.16, Math.sin(ang) * r);
                    drawRibbon(buf, mat, p.add(0, 0.16, 0), rim, cam, 0.14 * fade, 0xFFE078, 0.84F * fade);
                }
            }
            case MahoragaVisuals.FX_TRUE_STRIKE -> {
                double len = size * (0.65 + 0.65 * t);
                Vec3 a1 = p.add(-len, -len * 0.7, 0), a2 = p.add(len, len * 0.7, 0);
                Vec3 b1 = p.add(-len, len * 0.7, 0), b2 = p.add(len, -len * 0.7, 0);
                drawRibbon(buf, mat, a1, a2, cam, 0.22 * fade, 0xFFE266, 0.95F * fade);
                drawRibbon(buf, mat, b1, b2, cam, 0.22 * fade, 0xFFFFFF, 0.95F * fade);
                drawFlatRing(buf, mat, p, size * (0.4 + 0.7 * t), 0.14 * fade + 0.03, 0xD89B28, 0.82F * fade, 24);
            }
            case MahoragaVisuals.FX_LEAP_TAKEOFF -> {
                double r = size * (0.30 + 0.85 * Math.sqrt(t));
                drawFlatRing(buf, mat, p.add(0, 0.2, 0), r, 0.30 * fade + 0.06, 0xFFE078, 0.85F * fade, 32);
                drawRibbon(buf, mat, p, p.add(0, 3.8 * t, 0), cam, 0.32 * fade, 0xFFF6D4, 0.70F * fade);
            }
            default -> {}
        }
    }

    // ---- 几何绘制原语 ----

    private static void drawFlatRing(BufferBuilder buf, Matrix4f mat, Vec3 center, double radius, double halfWidth, int rgb, float alpha, int segs) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int aOut = clampA(alpha), aIn = clampA(alpha * 0.28F);
        double rIn = Math.max(0.05, radius - halfWidth), rOut = radius + halfWidth;
        for (int i = 0; i < segs; i++) {
            double a0 = i * Math.PI * 2.0 / segs, a1 = (i + 1) * Math.PI * 2.0 / segs;
            float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
            float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
            vtx(buf, mat, (float)(center.x + c0 * rIn), (float)center.y, (float)(center.z + s0 * rIn), r, g, b, aIn);
            vtx(buf, mat, (float)(center.x + c1 * rIn), (float)center.y, (float)(center.z + s1 * rIn), r, g, b, aIn);
            vtx(buf, mat, (float)(center.x + c1 * rOut), (float)center.y, (float)(center.z + s1 * rOut), r, g, b, aOut);
            vtx(buf, mat, (float)(center.x + c0 * rOut), (float)center.y, (float)(center.z + s0 * rOut), r, g, b, aOut);
        }
    }

    private static void drawOrientedRing(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 normal, double radius, double halfWidth, int rgb, float alpha, int segs) {
        Vec3 n = normal.lengthSqr() > 1e-4 ? normal.normalize() : new Vec3(0, 1, 0);
        Vec3 u = perp(n), v = n.cross(u).normalize();
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int aOut = clampA(alpha), aIn = clampA(alpha * 0.25F);
        double rIn = Math.max(0.05, radius - halfWidth), rOut = radius + halfWidth;
        for (int i = 0; i < segs; i++) {
            double a0 = i * Math.PI * 2.0 / segs, a1 = (i + 1) * Math.PI * 2.0 / segs;
            Vec3 d0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0)));
            Vec3 d1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1)));
            vtx(buf, mat, center.add(d0.scale(rIn)), r, g, b, aIn);
            vtx(buf, mat, center.add(d1.scale(rIn)), r, g, b, aIn);
            vtx(buf, mat, center.add(d1.scale(rOut)), r, g, b, aOut);
            vtx(buf, mat, center.add(d0.scale(rOut)), r, g, b, aOut);
        }
    }

    /** 弯月弧形刀光（沿 fwd 凸出、沿 span 展开 140°）。 */
    private static void drawCrescentArc(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 fwd, Vec3 span, double radius, double thickness, int rgb, float alpha) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int segs = 16;
        double startAng = -Math.PI * 0.42, endAng = Math.PI * 0.42;
        for (int i = 0; i < segs; i++) {
            double f0 = i / (double)segs, f1 = (i + 1) / (double)segs;
            double a0 = startAng + (endAng - startAng) * f0;
            double a1 = startAng + (endAng - startAng) * f1;
            double taper0 = Math.sin(f0 * Math.PI), taper1 = Math.sin(f1 * Math.PI);
            Vec3 d0 = fwd.scale(Math.cos(a0)).add(span.scale(Math.sin(a0)));
            Vec3 d1 = fwd.scale(Math.cos(a1)).add(span.scale(Math.sin(a1)));
            double in0 = Math.max(0.1, radius - thickness * taper0);
            double in1 = Math.max(0.1, radius - thickness * taper1);
            int al0 = clampA(alpha * (float)taper0), al1 = clampA(alpha * (float)taper1);
            vtx(buf, mat, center.add(d0.scale(in0)), r, g, b, al0 / 3);
            vtx(buf, mat, center.add(d1.scale(in1)), r, g, b, al1 / 3);
            vtx(buf, mat, center.add(d1.scale(radius)), r, g, b, al1);
            vtx(buf, mat, center.add(d0.scale(radius)), r, g, b, al0);
        }
    }

    private static void drawRibbon(BufferBuilder buf, Matrix4f mat, Vec3 from, Vec3 to, Vec3 cam, double halfWidth, int rgb, float alpha) {
        Vec3 dir = to.subtract(from);
        if (dir.lengthSqr() < 1e-6) return;
        Vec3 mid = from.add(to).scale(0.5);
        Vec3 view = cam.subtract(mid);
        Vec3 side = dir.cross(view);
        if (side.lengthSqr() < 1e-6) side = perp(dir);
        side = side.normalize().scale(halfWidth);
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255, a = clampA(alpha);
        vtx(buf, mat, from.subtract(side), r, g, b, a);
        vtx(buf, mat, to.subtract(side), r, g, b, a);
        vtx(buf, mat, to.add(side), r, g, b, a);
        vtx(buf, mat, from.add(side), r, g, b, a);
    }

    private static Vec3 perp(Vec3 v) {
        Vec3 ref = Math.abs(v.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 p = v.cross(ref);
        return p.lengthSqr() > 1e-6 ? p.normalize() : new Vec3(1, 0, 0);
    }

    private static int clampA(float alpha) {
        return Math.max(0, Math.min(255, (int)(alpha * 255.0F)));
    }

    private static void vtx(BufferBuilder buf, Matrix4f mat, Vec3 p, int r, int g, int b, int a) {
        vtx(buf, mat, (float)p.x, (float)p.y, (float)p.z, r, g, b, a);
    }

    private static void vtx(BufferBuilder buf, Matrix4f mat, float x, float y, float z, int r, int g, int b, int a) {
        buf.vertex(mat, x, y, z).color(r, g, b, a).endVertex();
    }

    private MahoragaCombatVisuals() {}
}
