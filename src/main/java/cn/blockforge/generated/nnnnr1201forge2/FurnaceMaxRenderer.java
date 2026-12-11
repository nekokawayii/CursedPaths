package cn.blockforge.generated.nnnnr1201forge2;

import com.mojang.blaze3d.shaders.BlendMode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/** 「灶 · 最大功率 · 开」专用 3D GLSL 立体渲染器（纯客户端，由 {@link ClientBootstrap} 显式注册）。
 *
 *  <p>全链路视觉演出（含完整 GL30 状态保存与还原，杜绝黑屏/光影冲突）：</p>
 *  <ol>
 *    <li><b>蓄力四阶段（手中火焰形变）</b>：掌心凝火团 → 像拉面条一样反复拉扯 3 次 → 塑形捏成火焰反曲弓 → 侧身拉满弓弦凝聚火焰长箭；</li>
 *    <li><b>阶段一 · 核爆爆发（1.5s = 30 tick）</b>：炽白金核爆穹顶 + 28 条抛物线弧形亮黄火花丝线 + 翻涌橙红火浪；</li>
 *    <li><b>阶段二 · 冲天火柱（15s = 300 tick）</b>：高 160 格、柱芯半径 14 格、底穹半径 36 格的三层嵌套 3D 核爆火柱
 *        + 10 条外扬翻卷粗橙红焰带 + 22 条交错环绕与放射穿透天空的橙金色弧形丝线。</li>
 *  </ol> */
public final class FurnaceMaxRenderer {
    public static final float PILLAR_HEIGHT = 160.0F;
    public static final float CORE_RADIUS = 14.0F;
    public static final float DOME_RADIUS = 36.0F;

    private static final BlendMode OPAQUE_BLEND = new BlendMode();
    private static final BlendMode VANILLA_BLEND = new BlendMode(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL14.GL_FUNC_ADD);
    private static ShaderInstance pillarShader;
    private static long clientTick;

    private static final class ChargeFx {
        final int owner;
        Vec3 pos;
        Vec3 dir;
        float progress;
        float prevProgress;
        long end;
        ChargeFx(int owner, Vec3 pos, Vec3 dir, float progress, long end) {
            this.owner = owner;
            this.pos = pos;
            this.dir = dir;
            this.progress = progress;
            this.prevProgress = progress;
            this.end = end;
        }
    }

    private static final class ShotFx {
        final Vec3 pos;
        final Vec3 dir;
        final long born;
        final int life;
        ShotFx(Vec3 pos, Vec3 dir, long born, int life) {
            this.pos = pos;
            this.dir = dir;
            this.born = born;
            this.life = Math.max(4, life);
        }
    }

    private static final class BlastFx {
        final Vec3 center;
        final long born;
        final int duration;
        final long seed;
        BlastFx(Vec3 center, long born, int duration, long seed) {
            this.center = center;
            this.born = born;
            this.duration = Math.max(18, duration);
            this.seed = seed;
        }
    }

    private static final class PillarFx {
        final int owner;
        final Vec3 center;
        long born;
        long end;
        final long seed;
        PillarFx(int owner, Vec3 center, long born, long end, long seed) {
            this.owner = owner;
            this.center = center;
            this.born = born;
            this.end = end;
            this.seed = seed;
        }
    }

    private static final Map<Integer, ChargeFx> CHARGES = new LinkedHashMap<>();
    private static final List<ShotFx> SHOTS = new ArrayList<>();
    private static final List<BlastFx> BLASTS = new ArrayList<>();
    private static final List<PillarFx> PILLARS = new ArrayList<>();

    public static void registerShaders(RegisterShadersEvent e) {
        pillarShader = null;
        try {
            e.registerShader(
                new ShaderInstance(
                    e.getResourceProvider(),
                    new ResourceLocation("jujutsu_kaisen_cursed_paths", "furnace_pillar"),
                    DefaultVertexFormat.POSITION_COLOR_TEX
                ),
                s -> pillarShader = s
            );
        } catch (IOException | RuntimeException ex) {
            LogUtils.getLogger().warn("[灶·最大功率] furnace_pillar 着色器加载失败，自动回退基础渲染", ex);
        }
    }

    public static void clear() {
        CHARGES.clear();
        SHOTS.clear();
        BLASTS.clear();
        PILLARS.clear();
    }

    public static void syncCharge(int owner, Vec3 pos, Vec3 dir, float progress, int remainingTicks) {
        if (remainingTicks <= 0) {
            CHARGES.remove(owner);
            return;
        }
        Vec3 normDir = (dir != null && dir.lengthSqr() > 1.0E-6) ? dir.normalize() : new Vec3(0, 0, 1);
        ChargeFx c = CHARGES.get(owner);
        if (c == null) {
            CHARGES.put(owner, new ChargeFx(owner, pos, normDir, Mth.clamp(progress, 0.0F, 1.0F), clientTick + remainingTicks + 8));
        } else {
            c.prevProgress = c.progress;
            c.pos = pos;
            c.dir = normDir;
            c.progress = Mth.clamp(progress, 0.0F, 1.0F);
            c.end = clientTick + remainingTicks + 8;
        }
    }

    public static void stopCharge(int owner) {
        CHARGES.remove(owner);
    }

    public static void addShot(Vec3 pos, Vec3 dir) {
        if (SHOTS.size() > 16) SHOTS.remove(0);
        Vec3 norm = (dir != null && dir.lengthSqr() > 1.0E-6) ? dir.normalize() : new Vec3(0, 0, 1);
        SHOTS.add(new ShotFx(pos, norm, clientTick, 6));
    }

    public static void addBlast(Vec3 center, int durationTicks, long seed) {
        if (BLASTS.size() > 8) BLASTS.remove(0);
        long s = seed == 0L ? (clientTick * 31L + (long)(center.x * 13.0) + (long)(center.z * 29.0)) : seed;
        BLASTS.add(new BlastFx(center, clientTick, durationTicks > 0 ? durationTicks : FurnaceMax.BLAST_PHASE_TICKS, s));
    }

    public static void syncPillar(int owner, Vec3 center, int remainingTicks, long seed) {
        if (remainingTicks <= 0) {
            PILLARS.removeIf(p -> p.owner == owner && p.center.distanceToSqr(center) < 16.0D);
            return;
        }
        int clamped = Math.min(FurnaceMax.PILLAR_TICKS, remainingTicks);
        for (PillarFx p : PILLARS) {
            if (p.owner == owner && p.center.distanceToSqr(center) < 16.0D) {
                p.end = Math.max(p.end, clientTick + clamped);
                return;
            }
        }
        long elapsed = Math.max(0, FurnaceMax.PILLAR_TICKS - clamped);
        long s = seed == 0L ? (clientTick * 17L + owner * 131L) : seed;
        PILLARS.add(new PillarFx(owner, center, clientTick - elapsed, clientTick + clamped, s));
    }

    public static void removePillar(int owner, Vec3 center) {
        PILLARS.removeIf(p -> p.owner == owner && p.center.distanceToSqr(center) < 16.0D);
    }

    /** 给雾色提供的近距深红金辉氛围强度（0..1，克制不糊屏）。 */
    public static double atmosphereIntensity(Vec3 playerPos) {
        if (playerPos == null) return 0.0D;
        double k = 0.0D;
        for (BlastFx b : BLASTS) {
            double d = playerPos.distanceTo(b.center);
            if (d < 140.0D) {
                float t = Math.min(1.0F, Math.max(0.0F, (clientTick - b.born) / (float)b.duration));
                k = Math.max(k, (1.0 - d / 140.0) * (1.0 - 0.35 * t) * 0.72);
            }
        }
        for (PillarFx p : PILLARS) {
            double d = playerPos.distanceTo(p.center);
            if (d < 160.0D) {
                float rem = Math.max(0.0F, (p.end - clientTick) / (float)FurnaceMax.PILLAR_TICKS);
                float fade = rem < 0.16F ? rem / 0.16F : 1.0F;
                k = Math.max(k, (1.0 - d / 160.0) * fade * 0.56);
            }
        }
        return k;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        clientTick++;
        for (Iterator<ChargeFx> it = CHARGES.values().iterator(); it.hasNext(); ) {
            ChargeFx c = it.next();
            c.prevProgress = c.progress;
            c.progress = Math.min(1.0F, c.progress + 1.0F / FurnaceMax.CHARGE_TICKS);
            if (clientTick > c.end) it.remove();
        }
        for (Iterator<ShotFx> it = SHOTS.iterator(); it.hasNext(); ) {
            ShotFx s = it.next();
            if (clientTick > s.born + s.life) it.remove();
        }
        for (Iterator<BlastFx> it = BLASTS.iterator(); it.hasNext(); ) {
            BlastFx b = it.next();
            if (clientTick > b.born + b.duration + 6) it.remove();
        }
        for (Iterator<PillarFx> it = PILLARS.iterator(); it.hasNext(); ) {
            PillarFx p = it.next();
            if (clientTick > p.end) it.remove();
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        clear();
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (CHARGES.isEmpty() && SHOTS.isEmpty() && BLASTS.isEmpty() && PILLARS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        float pt = e.getPartialTick();
        float now = clientTick + pt;
        float timeSec = now * 0.05F;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();

        // 完整保存 GL 状态，避免与 Embeddium / Oculus / 原版管线冲突
        boolean depth = GL30.glIsEnabled(GL30.GL_DEPTH_TEST);
        boolean blend = GL30.glIsEnabled(GL30.GL_BLEND);
        boolean cull = GL30.glIsEnabled(GL30.GL_CULL_FACE);
        boolean mask = GL30.glGetBoolean(GL30.GL_DEPTH_WRITEMASK);
        int srcRgb = GL30.glGetInteger(GL30.GL_BLEND_SRC_RGB);
        int dstRgb = GL30.glGetInteger(GL30.GL_BLEND_DST_RGB);
        int srcAlpha = GL30.glGetInteger(GL30.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL30.glGetInteger(GL30.GL_BLEND_DST_ALPHA);
        int prevTex0 = RenderSystem.getShaderTexture(0);
        ShaderInstance prevShader = RenderSystem.getShader();
        float[] prevColor = RenderSystem.getShaderColor().clone();

        // 同步 BlendMode.lastApplied 为原版标准混合，彻底规避 Minecraft 1.20.1 BlendMode 缓存缺陷导致的 Gui.renderVignette 黑屏
        OPAQUE_BLEND.apply();
        VANILLA_BLEND.apply();

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f mat = ps.last().pose();

        try {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

            boolean custom = pillarShader != null;
            VertexFormat fmt = custom ? DefaultVertexFormat.POSITION_COLOR_TEX : DefaultVertexFormat.POSITION_COLOR;
            BufferBuilder buf = Tesselator.getInstance().getBuilder();

            // Pass 0：主火柱三层嵌套立体柱体 + 爆发核心穹顶 + 蓄力掌心火球（EffectMode = 0）
            beginPass(custom, timeSec, 0.0F);
            buf.begin(VertexFormat.Mode.QUADS, fmt);
            boolean drew0 = false;
            for (ChargeFx c : CHARGES.values()) {
                if (renderChargeOrb(buf, mat, c, pt, timeSec, custom)) drew0 = true;
            }
            for (BlastFx b : BLASTS) {
                if (cam.distanceToSqr(b.center) > 360.0D * 360.0D) continue;
                renderBlastCore(buf, mat, b, now, custom);
                drew0 = true;
            }
            for (PillarFx p : PILLARS) {
                if (cam.distanceToSqr(p.center) > 360.0D * 360.0D) continue;
                renderPillarBody(buf, mat, p, now, timeSec, custom);
                drew0 = true;
            }
            finishPass(buf, drew0);

            // Pass 1：粗壮橙红翻卷焰带 / 爆发橙红火浪 / 蓄力拉面条火绳与火焰弓身（EffectMode = 1）
            beginPass(custom, timeSec, 1.0F);
            buf.begin(VertexFormat.Mode.QUADS, fmt);
            boolean drew1 = false;
            for (ChargeFx c : CHARGES.values()) {
                if (renderChargeFlameBody(buf, mat, cam, c, pt, timeSec, custom)) drew1 = true;
            }
            for (ShotFx s : SHOTS) {
                renderShotArrow(buf, mat, cam, s, now, custom);
                drew1 = true;
            }
            for (BlastFx b : BLASTS) {
                if (cam.distanceToSqr(b.center) > 360.0D * 360.0D) continue;
                renderBlastWaves(buf, mat, cam, b, now, custom);
                drew1 = true;
            }
            for (PillarFx p : PILLARS) {
                if (cam.distanceToSqr(p.center) > 360.0D * 360.0D) continue;
                renderPillarFlameRibbons(buf, mat, cam, p, now, timeSec, custom);
                drew1 = true;
            }
            finishPass(buf, drew1);

            // Pass 2：爆发抛物线火花丝线 + 火柱 22 条橙金色丝线 + 蓄力弓弦/拉丝火星/箭簇星芒（EffectMode = 2）
            beginPass(custom, timeSec, 2.0F);
            buf.begin(VertexFormat.Mode.QUADS, fmt);
            boolean drew2 = false;
            for (ChargeFx c : CHARGES.values()) {
                if (renderChargeThreads(buf, mat, cam, c, pt, timeSec, custom)) drew2 = true;
            }
            for (BlastFx b : BLASTS) {
                if (cam.distanceToSqr(b.center) > 360.0D * 360.0D) continue;
                renderBlastSparkThreads(buf, mat, cam, b, now, custom);
                drew2 = true;
            }
            for (PillarFx p : PILLARS) {
                if (cam.distanceToSqr(p.center) > 360.0D * 360.0D) continue;
                renderPillarOrangeThreads(buf, mat, cam, p, now, timeSec, custom);
                drew2 = true;
            }
            finishPass(buf, drew2);
        } finally {
            ps.popPose();
            OPAQUE_BLEND.apply();
            VANILLA_BLEND.apply();
            RenderSystem.depthMask(mask);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            RenderSystem.setShaderTexture(0, prevTex0);
            RenderSystem.setShader(() -> prevShader);
            RenderSystem.setShaderColor(prevColor[0], prevColor[1], prevColor[2], prevColor[3]);
        }
    }

    private static void beginPass(boolean custom, float timeSec, float mode) {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
        RenderSystem.depthMask(false);
        if (custom) {
            RenderSystem.setShader(() -> pillarShader);
            var uTime = pillarShader.getUniform("EffectTime");
            if (uTime != null) uTime.set(timeSec);
            var uMode = pillarShader.getUniform("EffectMode");
            if (uMode != null) uMode.set(mode);
        } else {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
        }
    }

    private static void finishPass(BufferBuilder buf, boolean hasVerts) {
        var rendered = buf.end();
        if (hasVerts) {
            BufferUploader.drawWithShader(rendered);
        } else {
            rendered.release();
        }
    }

    // ==================== 蓄力四阶段：掌心凝火 → 拉面条拉伸 → 捏成火焰弓 → 侧身拉弓射出 ====================

    private record HandFrame(Vec3 chest, Vec3 fwd, Vec3 right, Vec3 up, float progress) {}

    private static HandFrame sampleCaster(ChargeFx c, float pt) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 pos = c.pos;
        Vec3 fwd = c.dir;
        if (mc.level != null) {
            Entity ent = mc.level.getEntity(c.owner);
            if (ent instanceof LivingEntity le && le.isAlive()) {
                pos = le.getPosition(pt);
                fwd = le.getViewVector(pt);
            }
        }
        if (fwd.lengthSqr() < 1.0E-6) fwd = new Vec3(0, 0, 1);
        fwd = fwd.normalize();
        Vec3 right = fwd.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1.0E-4) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = right.cross(fwd).normalize();
        Vec3 chest = pos.add(0, 1.32, 0);
        float prog = Mth.clamp(Mth.lerp(pt, c.prevProgress, c.progress), 0.0F, 1.0F);
        return new HandFrame(chest, fwd, right, up, prog);
    }

    /** 计算拉面条阶段左右手掌坐标（与 FurnaceMaxPoseClient 手势严格对齐）。 */
    private static Vec3[] noodleHands(HandFrame f, float timeSec) {
        float u = Mth.clamp((f.progress - 0.18F) / 0.38F, 0.0F, 1.0F);
        int cycle = Math.min(2, (int)(u * 3.0F));
        float local = (u * 3.0F) - cycle;
        float pull = (float)Math.sin(local * Math.PI);
        if (cycle == 2 && local > 0.5F) pull = 1.0F;
        double halfSpan = 0.24 + 0.88 * pull; // 0.48 格 → 拉开至 2.24 格！
        double tilt = (cycle == 0) ? 0.36 : (cycle == 1 ? -0.36 : 0.10);
        double forward = 0.72 - 0.10 * pull;
        Vec3 center = f.chest.add(f.fwd.scale(forward));
        Vec3 offset = f.right.scale(halfSpan).add(f.up.scale(tilt * pull));
        Vec3 handL = center.subtract(offset);
        Vec3 handR = center.add(offset);
        return new Vec3[]{handL, handR, new Vec3(pull, cycle, Math.sin(timeSec * 8.0))};
    }

    /** 阶段 1（掌心凝火团）：在双手中央绘制鲜活跳动的炽白金橙双层火球。 */
    private static boolean renderChargeOrb(BufferBuilder buf, Matrix4f mat, ChargeFx c, float pt, float timeSec, boolean tex) {
        HandFrame f = sampleCaster(c, pt);
        if (f.progress >= 0.24F) return false;
        float grow = smooth01(Math.min(1.0F, f.progress / 0.16F));
        float fadeOut = f.progress > 0.18F ? (1.0F - (f.progress - 0.18F) / 0.06F) : 1.0F;
        float pulse = 1.0F + 0.08F * (float)Math.sin(timeSec * 12.0F);
        float rOuter = (0.16F + 0.30F * grow) * pulse;
        float rInner = rOuter * 0.56F;
        Vec3 center = f.chest.add(f.fwd.scale(0.68));
        drawFullSphere(buf, mat, center, rOuter, 0xFF6B14, 0.82F * fadeOut, 16, 10, tex);
        drawFullSphere(buf, mat, center, rInner, 0xFFFCE0, 0.96F * fadeOut, 14, 8, tex);
        return true;
    }

    /** 阶段 2（拉面条火焰长绳）、阶段 3（捏弯塑形为火焰长弓）、阶段 4（侧身托起反曲火焰大弓与火焰长箭）。 */
    private static boolean renderChargeFlameBody(BufferBuilder buf, Matrix4f mat, Vec3 cam, ChargeFx c, float pt, float timeSec, boolean tex) {
        HandFrame f = sampleCaster(c, pt);
        if (f.progress < 0.17F) return false;

        if (f.progress < 0.56F) {
            // 阶段 2：像拉面条一样反复拉扯 3 次的弹性火焰粗绳！
            Vec3[] nh = noodleHands(f, timeSec);
            Vec3 handL = nh[0], handR = nh[1];
            double pull = nh[2].x;
            // 拉得越长中间越细亮，收拢时越粗壮
            double midSag = 0.10 + 0.26 * (1.0 - pull * 0.55) + 0.05 * Math.sin(timeSec * 14.0);
            Vec3 mid = handL.lerp(handR, 0.5).subtract(f.up.scale(midSag)).add(f.fwd.scale(0.08 * Math.sin(timeSec * 9.0)));
            double thickness = 0.36 - 0.14 * pull;
            // 外焰橙红粗面条 + 内芯炽白金拉丝
            drawQuadraticRibbon(buf, mat, cam, handL, mid, handR, thickness, thickness, 0xFF6A14, 0.90F, 16, tex);
            drawQuadraticRibbon(buf, mat, cam, handL, mid, handR, thickness * 0.48, thickness * 0.48, 0xFFFBE0, 0.98F, 16, tex);
            return true;
        }

        // 阶段 3（0.56..0.76 捏成火焰弓）& 阶段 4（0.76..1.00 侧身拉满火焰大弓 + 火焰箭）
        float morph = f.progress < 0.76F ? smooth01((f.progress - 0.56F) / 0.20F) : 1.0F;
        float draw = f.progress >= 0.76F ? smooth01((f.progress - 0.76F) / 0.24F) : 0.0F;

        // 弓身基准：握把稳稳落在玩家前伸左手处（正对准星方向）
        double bowHeight = Mth.lerp(morph, 2.25, 2.75);
        double bowDepth = (0.52 + 0.14 * draw) * morph; // 拉满时弓臂微弯蓄力！
        Vec3 grip = f.chest.add(f.fwd.scale(Mth.lerp(morph, 0.72, 1.05))).add(f.up.scale(0.06));
        Vec3 topTip = grip.add(f.up.scale(bowHeight * 0.5)).subtract(f.fwd.scale(bowDepth));
        Vec3 botTip = grip.subtract(f.up.scale(bowHeight * 0.5)).subtract(f.fwd.scale(bowDepth));
        // 上下反曲弓臂控制点（先从横拉面条竖转，再捏出优美反曲弧）
        Vec3 noodleStartL = f.chest.add(f.fwd.scale(0.66)).subtract(f.right.scale(1.05));
        Vec3 noodleStartR = f.chest.add(f.fwd.scale(0.66)).add(f.right.scale(1.05));
        Vec3 curTop = noodleStartL.lerp(topTip, morph);
        Vec3 curBot = noodleStartR.lerp(botTip, morph);
        Vec3 ctrlTop = grip.add(f.up.scale(bowHeight * 0.30)).add(f.fwd.scale(0.28 * morph));
        Vec3 ctrlBot = grip.subtract(f.up.scale(bowHeight * 0.30)).add(f.fwd.scale(0.28 * morph));

        // 火焰反曲大弓主体（外焰炽橙 + 内芯白金，清晰立体不挡视野）
        drawQuadraticRibbon(buf, mat, cam, curTop, ctrlTop, grip, 0.14, 0.26, 0xFF6814, 0.92F, 14, tex);
        drawQuadraticRibbon(buf, mat, cam, curTop, ctrlTop, grip, 0.06, 0.12, 0xFFFCE0, 0.98F, 14, tex);
        drawQuadraticRibbon(buf, mat, cam, grip, ctrlBot, curBot, 0.26, 0.14, 0xFF6814, 0.92F, 14, tex);
        drawQuadraticRibbon(buf, mat, cam, grip, ctrlBot, curBot, 0.12, 0.06, 0xFFFCE0, 0.98F, 14, tex);

        // 阶段 4：搭在弦上的炽白金橙立体火焰长箭！
        if (draw > 0.02F) {
            Vec3 restNock = curTop.lerp(curBot, 0.5);
            Vec3 nock = restNock.subtract(f.fwd.scale(0.82 * draw));
            Vec3 arrowTip = nock.add(f.fwd.scale(1.75 + 0.55 * draw));
            Vec3 mid = nock.lerp(arrowTip, 0.5);
            drawQuadraticRibbon(buf, mat, cam, nock, mid, arrowTip, 0.16, 0.24, 0xFF8418, 0.92F, 8, tex);
            drawQuadraticRibbon(buf, mat, cam, nock, mid, arrowTip, 0.07, 0.11, 0xFFFFFF, 0.99F, 8, tex);
        }
        return true;
    }

    /** 蓄力丝线层：阶段 1/2 缠绕拉丝火星、阶段 3/4 发光弓弦与满蓄力箭尖十字星芒！ */
    private static boolean renderChargeThreads(BufferBuilder buf, Matrix4f mat, Vec3 cam, ChargeFx c, float pt, float timeSec, boolean tex) {
        HandFrame f = sampleCaster(c, pt);
        if (f.progress < 0.18F) {
            // 阶段 1：掌心凝火的 3 条细小缠绕橙金火丝
            Vec3 center = f.chest.add(f.fwd.scale(0.68));
            for (int i = 0; i < 3; i++) {
                double a = timeSec * 4.2 + i * Math.PI * 2.0 / 3.0;
                Vec3 p0 = center.add(f.right.scale(Math.cos(a) * 0.55)).add(f.up.scale(Math.sin(a) * 0.55));
                Vec3 p1 = center.add(f.fwd.scale(0.25 * Math.sin(a * 2.0)));
                Vec3 p2 = center.add(f.right.scale(-Math.cos(a) * 0.55)).add(f.up.scale(-Math.sin(a) * 0.55));
                drawQuadraticRibbon(buf, mat, cam, p0, p1, p2, 0.06, 0.04, 0xFFB830, 0.85F, 10, tex);
            }
            return true;
        }
        if (f.progress < 0.56F) {
            // 阶段 2：拉面条时绕着火绳飞舞拉伸的 4 条橙金色细丝
            Vec3[] nh = noodleHands(f, timeSec);
            Vec3 handL = nh[0], handR = nh[1];
            for (int i = 0; i < 4; i++) {
                double phase = timeSec * 6.5 + i * 1.57;
                Vec3 mid = handL.lerp(handR, 0.5)
                    .add(f.up.scale(Math.sin(phase) * 0.28))
                    .add(f.fwd.scale(Math.cos(phase) * 0.24));
                drawQuadraticRibbon(buf, mat, cam, handL, mid, handR, 0.06, 0.06, i % 2 == 0 ? 0xFFFF88 : 0xFF9820, 0.90F, 12, tex);
            }
            return true;
        }
        // 阶段 3 & 4：绷直并向后拉满的炽白金弓弦 + 箭簇高能十字星芒
        float morph = f.progress < 0.76F ? smooth01((f.progress - 0.56F) / 0.20F) : 1.0F;
        if (morph < 0.45F) return false;
        float stringAlpha = smooth01((morph - 0.45F) / 0.55F);
        float draw = f.progress >= 0.76F ? smooth01((f.progress - 0.76F) / 0.24F) : 0.0F;

        double bowHeight = Mth.lerp(morph, 2.25, 2.75);
        double bowDepth = (0.52 + 0.14 * draw) * morph;
        Vec3 grip = f.chest.add(f.fwd.scale(Mth.lerp(morph, 0.72, 1.05))).add(f.up.scale(0.06));
        Vec3 topTip = grip.add(f.up.scale(bowHeight * 0.5)).subtract(f.fwd.scale(bowDepth));
        Vec3 botTip = grip.subtract(f.up.scale(bowHeight * 0.5)).subtract(f.fwd.scale(bowDepth));
        Vec3 nock = topTip.lerp(botTip, 0.5).subtract(f.fwd.scale(0.82 * draw));

        // 炽白亮金弓弦（拉成饱满 V 形）
        drawPolylineRibbon(buf, mat, cam, new Vec3[]{topTip, nock, botTip}, 0.065, 0.065, 0xFFF2A0, 0.95F * stringAlpha, tex);

        if (draw > 0.15F) {
            Vec3 arrowTip = nock.add(f.fwd.scale(1.75 + 0.55 * draw));
            double star = (0.35 + 0.45 * draw) * (0.85 + 0.15 * Math.sin(timeSec * 18.0));
            drawPolylineRibbon(buf, mat, cam, new Vec3[]{arrowTip.subtract(f.right.scale(star)), arrowTip.add(f.right.scale(star))}, 0.08, 0.08, 0xFFFCE0, 0.95F * draw, tex);
            drawPolylineRibbon(buf, mat, cam, new Vec3[]{arrowTip.subtract(f.up.scale(star)), arrowTip.add(f.up.scale(star))}, 0.08, 0.08, 0xFFAE28, 0.92F * draw, tex);
        }
        return true;
    }

    /** 射出飞行中的立体火焰长箭。 */
    private static void renderShotArrow(BufferBuilder buf, Matrix4f mat, Vec3 cam, ShotFx s, float now, boolean tex) {
        float t = Math.min(1.0F, Math.max(0.0F, (now - s.born) / s.life));
        float fade = 1.0F - t * 0.65F;
        Vec3 tail = s.pos.subtract(s.dir.scale(6.5));
        Vec3 tip = s.pos.add(s.dir.scale(2.2));
        Vec3 mid = tail.lerp(tip, 0.5);
        drawQuadraticRibbon(buf, mat, cam, tail, mid, tip, 0.55, 0.25, 0xFF7414, 0.92F * fade, 8, tex);
        drawQuadraticRibbon(buf, mat, cam, tail, mid, tip, 0.22, 0.10, 0xFFFFFF, 0.98F * fade, 8, tex);
    }

    // ==================== 阶段一：1.5s 核爆爆发（图 1 & 图 2） ====================

    private static void renderBlastCore(BufferBuilder buf, Matrix4f mat, BlastFx b, float now, boolean tex) {
        float age = Math.max(0.0F, now - b.born);
        float t = Math.min(1.0F, age / b.duration);
        float fade = age > b.duration ? Math.max(0.0F, 1.0F - (age - b.duration) / 6.0F) : 1.0F;
        if (fade <= 0.02F) return;

        float expand = (float)Math.pow(Math.min(1.0F, t / 0.28F), 0.45D);
        float outerR = 34.0F * (0.28F + 0.72F * expand);
        float midR = 23.0F * (0.25F + 0.75F * expand);
        float coreR = 13.0F * (0.35F + 0.65F * expand);

        drawDomeShell(buf, mat, b.center, outerR, outerR * 1.12F, 0xFF4510, 0.48F * fade, 24, 8, tex);
        drawDomeShell(buf, mat, b.center, midR, midR * 1.08F, 0xFF9E26, 0.72F * fade, 24, 8, tex);
        float coreAlpha = (0.94F - 0.22F * t) * fade;
        drawDomeShell(buf, mat, b.center, coreR, coreR * 1.15F, 0xFFFBE6, coreAlpha, 20, 7, tex);
    }

    private static void renderBlastWaves(BufferBuilder buf, Matrix4f mat, Vec3 cam, BlastFx b, float now, boolean tex) {
        float age = Math.max(0.0F, now - b.born);
        float t = Math.min(1.0F, age / b.duration);
        float fade = (1.0F - t * 0.55F) * (age > b.duration ? Math.max(0.0F, 1.0F - (age - b.duration) / 6.0F) : 1.0F);
        if (fade <= 0.02F) return;

        double r1 = 8.0 + 62.0 * Math.sqrt(t);
        double r2 = 5.0 + 42.0 * t;
        double r3 = 12.0 + 78.0 * Math.pow(t, 0.65);
        drawFlatRing(buf, mat, b.center.add(0, 0.5, 0), r1, 4.8 * (1.0 - 0.4 * t), 0xFF6A14, 0.78F * fade, 40, tex);
        drawFlatRing(buf, mat, b.center.add(0, 1.2, 0), r2, 3.6 * (1.0 - 0.3 * t), 0xFFD24A, 0.85F * fade, 36, tex);
        drawFlatRing(buf, mat, b.center.add(0, 0.35, 0), r3, 6.2 * (1.0 - 0.5 * t), 0xC82408, 0.45F * fade, 40, tex);

        for (int i = 0; i < 8; i++) {
            double ang = hash(b.seed + i * 37L) * Math.PI * 2.0;
            double reach = (24.0 + 26.0 * hash(b.seed + i * 53L)) * Math.sqrt(t);
            double lift = (10.0 + 18.0 * hash(b.seed + i * 71L)) * t;
            Vec3 p0 = b.center.add(Math.cos(ang) * 4.0, 2.0, Math.sin(ang) * 4.0);
            Vec3 p1 = b.center.add(Math.cos(ang) * (reach * 0.55), lift * 1.15, Math.sin(ang) * (reach * 0.55));
            Vec3 p2 = b.center.add(Math.cos(ang + 0.18) * reach, lift * 0.65, Math.sin(ang + 0.18) * reach);
            drawQuadraticRibbon(buf, mat, cam, p0, p1, p2, 3.4 * (1.0 - 0.35 * t), 1.0, 0xFF7418, 0.76F * fade, 10, tex);
        }
    }

    private static void renderBlastSparkThreads(BufferBuilder buf, Matrix4f mat, Vec3 cam, BlastFx b, float now, boolean tex) {
        float age = Math.max(0.0F, now - b.born);
        float t = Math.min(1.0F, age / b.duration);
        float fade = (1.0F - t * t * 0.75F) * (age > b.duration ? Math.max(0.0F, 1.0F - (age - b.duration) / 6.0F) : 1.0F);
        if (fade <= 0.02F) return;

        int count = 28;
        for (int i = 0; i < count; i++) {
            long h = b.seed + i * 97L;
            double az = hash(h) * Math.PI * 2.0;
            double speed = 30.0 + 44.0 * hash(h + 1L);
            double vy = 16.0 + 34.0 * hash(h + 2L);
            double gravity = 28.0 + 22.0 * hash(h + 3L);
            double startR = 2.0 + 5.0 * hash(h + 4L);

            double u1 = Math.min(1.0, t * (1.05 + 0.35 * hash(h + 5L)));
            double u0 = Math.max(0.0, u1 - (0.48 + 0.25 * hash(h + 6L)));
            if (u1 - u0 < 0.03) continue;

            int segs = 12;
            Vec3[] pts = new Vec3[segs + 1];
            for (int s = 0; s <= segs; s++) {
                double u = u0 + (u1 - u0) * (s / (double)segs);
                double dist = startR + speed * u;
                double y = 2.5 + vy * u - 0.5 * gravity * u * u;
                double curve = az + 0.22 * u * (i % 2 == 0 ? 1.0 : -1.0);
                pts[s] = b.center.add(Math.cos(curve) * dist, Math.max(0.3, y), Math.sin(curve) * dist);
            }
            int col = (i % 3 == 0) ? 0xFFF288 : 0xFFAA28;
            drawPolylineRibbon(buf, mat, cam, pts, 0.16, 0.52, col, 0.96F * fade, tex);
        }
    }

    // ==================== 阶段二：160 格冲天火柱 + 粗焰带 + 橙色丝线（图 3 & 图 4） ====================

    private static void renderPillarBody(BufferBuilder buf, Matrix4f mat, PillarFx p, float now, float timeSec, boolean tex) {
        float age = Math.max(0.0F, now - p.born);
        float remaining = Math.max(0.0F, p.end - now);
        if (remaining <= 0.1F) return;

        float rise = easeOutCubic(Math.min(1.0F, age / 14.0F));
        float shrink = remaining < 45.0F ? easeOutCubic(remaining / 45.0F) : 1.0F;
        float height = PILLAR_HEIGHT * rise * (0.25F + 0.75F * shrink);
        if (height < 2.0F) return;

        drawTaperedPillar(buf, mat, p.center, height, CORE_RADIUS * 1.90F * shrink, DOME_RADIUS * 1.48F * shrink,
            10.0F * shrink, 0.0F, timeSec, 0xCC2406, 0.30F * shrink, 24, 14, tex);

        drawTaperedPillar(buf, mat, p.center, height, CORE_RADIUS * shrink, DOME_RADIUS * shrink,
            5.5F * shrink, 0.45F, timeSec, 0xFF7B1C, 0.74F * shrink, 28, 18, tex);

        drawTaperedPillar(buf, mat, p.center, height, CORE_RADIUS * 0.38F * shrink, DOME_RADIUS * 0.56F * shrink,
            1.8F * shrink, 2.2F * shrink, timeSec * 1.6F, 0xFFFCE0, 0.94F * shrink, 20, 18, tex);

        drawDomeShell(buf, mat, p.center, DOME_RADIUS * 0.82F * shrink, 28.0F * shrink, 0xFFF6CC, 0.62F * shrink, 24, 8, tex);
    }

    private static void renderPillarFlameRibbons(BufferBuilder buf, Matrix4f mat, Vec3 cam, PillarFx p, float now, float timeSec, boolean tex) {
        float age = Math.max(0.0F, now - p.born);
        float remaining = Math.max(0.0F, p.end - now);
        if (remaining <= 0.1F) return;

        float grow = easeOutCubic(Math.min(1.0F, age / 20.0F));
        float shrink = remaining < 45.0F ? easeOutCubic(remaining / 45.0F) : 1.0F;
        if (grow <= 0.02F || shrink <= 0.02F) return;

        float pulse = 1.0F + 0.05F * (float)Math.sin(timeSec * 6.5F);
        drawFlatRing(buf, mat, p.center.add(0, 0.45, 0), DOME_RADIUS * 1.15 * shrink * pulse, 4.2 * shrink, 0xFF6A14, 0.70F * shrink, 40, tex);
        drawFlatRing(buf, mat, p.center.add(0, 0.85, 0), DOME_RADIUS * 0.72 * shrink, 3.0 * shrink, 0xFFE680, 0.82F * shrink, 36, tex);

        int ribbonCount = 10;
        for (int i = 0; i < ribbonCount; i++) {
            long h = p.seed + i * 131L;
            double baseAng = (i * Math.PI * 2.0 / ribbonCount) + (hash(h) - 0.5) * 0.35;
            double spin = timeSec * (0.08 + 0.06 * hash(h + 1L)) * (i % 2 == 0 ? 1.0 : -1.0);
            double ang0 = baseAng + spin;
            double ang1 = ang0 + (0.45 + 0.35 * hash(h + 2L)) * (i % 2 == 0 ? 1.0 : -1.0);
            double ang2 = ang1 + (0.30 + 0.25 * hash(h + 3L)) * (i % 2 == 0 ? 1.0 : -1.0);

            double y0 = (6.0 + 28.0 * hash(h + 4L)) * shrink;
            double y1 = (52.0 + 46.0 * hash(h + 5L)) * grow * shrink;
            double y2 = (70.0 + 68.0 * hash(h + 6L)) * grow * shrink;
            double r0 = (CORE_RADIUS * 0.65) * shrink;
            double r1 = (24.0 + 18.0 * hash(h + 7L)) * grow * shrink;
            double r2 = ((i % 2 == 0) ? (56.0 + 34.0 * hash(h + 8L)) : (34.0 + 24.0 * hash(h + 8L))) * grow * shrink;

            double sway = Math.sin(timeSec * 2.4 + i * 1.7) * 4.5 * shrink;
            Vec3 p0 = p.center.add(Math.cos(ang0) * r0, y0, Math.sin(ang0) * r0);
            Vec3 p1 = p.center.add(Math.cos(ang1) * r1, y1 + sway, Math.sin(ang1) * r1);
            Vec3 p2 = p.center.add(Math.cos(ang2) * r2, y2 - sway * 0.7, Math.sin(ang2) * r2);

            double widthRoot = (3.2 + 1.8 * hash(h + 9L)) * shrink;
            double widthTip = (1.1 + 0.8 * hash(h + 10L)) * shrink;
            int col = (i % 3 == 0) ? 0xFF4210 : 0xFF6814;
            drawQuadraticRibbon(buf, mat, cam, p0, p1, p2, widthRoot, widthTip, col, 0.82F * shrink, 16, tex);
        }
    }

    private static void renderPillarOrangeThreads(BufferBuilder buf, Matrix4f mat, Vec3 cam, PillarFx p, float now, float timeSec, boolean tex) {
        float age = Math.max(0.0F, now - p.born);
        float remaining = Math.max(0.0F, p.end - now);
        if (remaining <= 0.1F) return;

        float grow = easeOutCubic(Math.min(1.0F, age / 18.0F));
        float shrink = remaining < 45.0F ? easeOutCubic(remaining / 45.0F) : 1.0F;
        if (grow <= 0.02F || shrink <= 0.02F) return;

        int radialCount = 12;
        for (int i = 0; i < radialCount; i++) {
            long h = p.seed + 500L + i * 173L;
            double ang = (i * Math.PI * 2.0 / radialCount) + hash(h) * 0.45 + timeSec * 0.04 * (i % 2 == 0 ? 1 : -1);
            double yStart = (18.0 + 78.0 * hash(h + 1L)) * grow * shrink;
            double midSpread = (36.0 + 30.0 * hash(h + 2L)) * grow * shrink;
            double endSpread = (72.0 + 46.0 * hash(h + 3L)) * grow * shrink;
            double yMid = yStart + (22.0 + 38.0 * (hash(h + 4L) - 0.35)) * grow * shrink;
            double yEnd = Math.max(6.0, yMid + (44.0 * (hash(h + 5L) - 0.55)) * grow * shrink);

            double curveBias = (0.32 + 0.38 * hash(h + 6L)) * (i % 2 == 0 ? 1.0 : -1.0);
            double breathe = Math.sin(timeSec * 3.1 + i * 2.1) * 3.2 * shrink;

            Vec3 p0 = p.center.add(-Math.cos(ang) * (8.0 * shrink), yStart, -Math.sin(ang) * (8.0 * shrink));
            Vec3 p1 = p.center.add(Math.cos(ang + curveBias * 0.5) * midSpread, yMid + breathe, Math.sin(ang + curveBias * 0.5) * midSpread);
            Vec3 p2 = p.center.add(Math.cos(ang + curveBias) * endSpread, yEnd - breathe * 0.6, Math.sin(ang + curveBias) * endSpread);

            double w = (0.36 + 0.24 * hash(h + 7L)) * shrink;
            int col = (i % 3 == 0) ? 0xFFFF9A : 0xFF9C24;
            drawQuadraticRibbon(buf, mat, cam, p0, p1, p2, w, w * 0.35, col, 0.94F * shrink, 18, tex);
        }

        int helixCount = 10;
        int segs = 28;
        Vec3[] pts = new Vec3[segs + 1];
        for (int i = 0; i < helixCount; i++) {
            long h = p.seed + 1200L + i * 211L;
            double dir = (i % 2 == 0) ? 1.0 : -1.0;
            double baseAng = (i * Math.PI * 2.0 / helixCount) + hash(h) * 0.6;
            double turns = 1.15 + 1.25 * hash(h + 1L);
            double radScale = 1.12 + 0.78 * hash(h + 2L);
            double spinSpeed = (0.45 + 0.40 * hash(h + 3L)) * dir;
            double maxY = PILLAR_HEIGHT * (0.72 + 0.28 * hash(h + 4L)) * grow * shrink;

            for (int s = 0; s <= segs; s++) {
                double f = s / (double)segs;
                double y = f * maxY;
                double baseR = (CORE_RADIUS + (DOME_RADIUS - CORE_RADIUS) * Math.exp(-y / 24.0)) * shrink;
                double r = baseR * radScale + Math.sin(f * Math.PI * 3.0 - timeSec * 4.0 + i) * (2.6 * shrink);
                double a = baseAng + dir * f * turns * Math.PI * 2.0 + timeSec * spinSpeed;
                pts[s] = p.center.add(Math.cos(a) * r, y + 1.5, Math.sin(a) * r);
            }
            double w = (0.34 + 0.24 * hash(h + 5L)) * shrink;
            int col = (i % 2 == 0) ? 0xFFAE28 : 0xFFE866;
            drawPolylineRibbon(buf, mat, cam, pts, w, w * 0.45, col, 0.90F * shrink, tex);
        }
    }

    // ==================== 3D 几何原语 ====================

    private static void drawFullSphere(BufferBuilder buf, Matrix4f mat, Vec3 center, float radius, int rgb, float alpha, int segs, int rings, boolean tex) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int a = clampA(alpha);
        if (a <= 2) return;
        for (int yi = 0; yi < rings; yi++) {
            float v0 = yi / (float)rings, v1 = (yi + 1) / (float)rings;
            double p0 = (v0 - 0.5) * Math.PI, p1 = (v1 - 0.5) * Math.PI;
            float rad0 = (float)(Math.cos(p0) * radius), y0 = (float)(Math.sin(p0) * radius);
            float rad1 = (float)(Math.cos(p1) * radius), y1 = (float)(Math.sin(p1) * radius);
            for (int i = 0; i < segs; i++) {
                float u0 = i / (float)segs, u1 = (i + 1) / (float)segs;
                double a0 = u0 * Math.PI * 2.0, a1 = u1 * Math.PI * 2.0;
                float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
                float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
                vtx(buf, mat, (float)center.x + c0 * rad0, (float)center.y + y0, (float)center.z + s0 * rad0, r, g, b, a, u0, v0 * 0.35F, tex);
                vtx(buf, mat, (float)center.x + c1 * rad0, (float)center.y + y0, (float)center.z + s1 * rad0, r, g, b, a, u1, v0 * 0.35F, tex);
                vtx(buf, mat, (float)center.x + c1 * rad1, (float)center.y + y1, (float)center.z + s1 * rad1, r, g, b, a, u1, v1 * 0.35F, tex);
                vtx(buf, mat, (float)center.x + c0 * rad1, (float)center.y + y1, (float)center.z + s0 * rad1, r, g, b, a, u0, v1 * 0.35F, tex);
            }
        }
    }

    private static void drawTaperedPillar(
        BufferBuilder buf, Matrix4f mat, Vec3 center, float height,
        float coreR, float domeR, float topFlare, float wobbleAmp, float timeSec,
        int rgb, float alpha, int radSegs, int ySegs, boolean tex
    ) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int a = clampA(alpha);
        if (a <= 2) return;

        for (int yi = 0; yi < ySegs; yi++) {
            float v0 = yi / (float)ySegs, v1 = (yi + 1) / (float)ySegs;
            float y0 = v0 * height, y1 = v1 * height;
            float rad0 = pillarRadiusAt(y0, height, coreR, domeR, topFlare);
            float rad1 = pillarRadiusAt(y1, height, coreR, domeR, topFlare);

            float wx0 = wobbleAmp * (float)Math.sin(v0 * 5.2F - timeSec * 3.4F) * smooth01(v0 * 3.0F);
            float wz0 = wobbleAmp * (float)Math.cos(v0 * 4.4F - timeSec * 2.9F) * smooth01(v0 * 3.0F);
            float wx1 = wobbleAmp * (float)Math.sin(v1 * 5.2F - timeSec * 3.4F) * smooth01(v1 * 3.0F);
            float wz1 = wobbleAmp * (float)Math.cos(v1 * 4.4F - timeSec * 2.9F) * smooth01(v1 * 3.0F);

            for (int ri = 0; ri < radSegs; ri++) {
                float u0 = ri / (float)radSegs, u1 = (ri + 1) / (float)radSegs;
                double a0 = u0 * Math.PI * 2.0, a1 = u1 * Math.PI * 2.0;
                float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
                float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);

                vtx(buf, mat, (float)center.x + wx0 + c0 * rad0, (float)center.y + y0, (float)center.z + wz0 + s0 * rad0, r, g, b, a, u0, v0, tex);
                vtx(buf, mat, (float)center.x + wx0 + c1 * rad0, (float)center.y + y0, (float)center.z + wz0 + s1 * rad0, r, g, b, a, u1, v0, tex);
                vtx(buf, mat, (float)center.x + wx1 + c1 * rad1, (float)center.y + y1, (float)center.z + wz1 + s1 * rad1, r, g, b, a, u1, v1, tex);
                vtx(buf, mat, (float)center.x + wx1 + c0 * rad1, (float)center.y + y1, (float)center.z + wz1 + s0 * rad1, r, g, b, a, u0, v1, tex);
            }
        }
    }

    private static float pillarRadiusAt(float y, float height, float coreR, float domeR, float topFlare) {
        float dome = (domeR - coreR) * (float)Math.exp(-y / 22.0F);
        float topT = smooth01((y - height * 0.68F) / Math.max(1.0F, height * 0.32F));
        return Math.max(0.5F, coreR + dome + topFlare * topT);
    }

    private static void drawDomeShell(
        BufferBuilder buf, Matrix4f mat, Vec3 center, float radius, float height,
        int rgb, float alpha, int segs, int rings, boolean tex
    ) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int a = clampA(alpha);
        if (a <= 2) return;
        for (int yi = 0; yi < rings; yi++) {
            float v0 = yi / (float)rings, v1 = (yi + 1) / (float)rings;
            double p0 = v0 * Math.PI * 0.5, p1 = v1 * Math.PI * 0.5;
            float rad0 = (float)(Math.cos(p0) * radius), y0 = (float)(Math.sin(p0) * height);
            float rad1 = (float)(Math.cos(p1) * radius), y1 = (float)(Math.sin(p1) * height);
            for (int i = 0; i < segs; i++) {
                float u0 = i / (float)segs, u1 = (i + 1) / (float)segs;
                double a0 = u0 * Math.PI * 2.0, a1 = u1 * Math.PI * 2.0;
                float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
                float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
                vtx(buf, mat, (float)center.x + c0 * rad0, (float)center.y + y0, (float)center.z + s0 * rad0, r, g, b, a, u0, v0 * 0.25F, tex);
                vtx(buf, mat, (float)center.x + c1 * rad0, (float)center.y + y0, (float)center.z + s1 * rad0, r, g, b, a, u1, v0 * 0.25F, tex);
                vtx(buf, mat, (float)center.x + c1 * rad1, (float)center.y + y1, (float)center.z + s1 * rad1, r, g, b, a, u1, v1 * 0.25F, tex);
                vtx(buf, mat, (float)center.x + c0 * rad1, (float)center.y + y1, (float)center.z + s0 * rad1, r, g, b, a, u0, v1 * 0.25F, tex);
            }
        }
    }

    private static void drawFlatRing(
        BufferBuilder buf, Matrix4f mat, Vec3 center, double radius, double halfWidth,
        int rgb, float alpha, int segs, boolean tex
    ) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int a = clampA(alpha);
        if (a <= 2) return;
        double rIn = Math.max(0.2, radius - halfWidth), rOut = radius + halfWidth;
        for (int i = 0; i < segs; i++) {
            float u0 = i / (float)segs, u1 = (i + 1) / (float)segs;
            double a0 = u0 * Math.PI * 2.0, a1 = u1 * Math.PI * 2.0;
            float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
            float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
            vtx(buf, mat, (float)(center.x + c0 * rIn), (float)center.y, (float)(center.z + s0 * rIn), r, g, b, a / 3, u0, 0.0F, tex);
            vtx(buf, mat, (float)(center.x + c1 * rIn), (float)center.y, (float)(center.z + s1 * rIn), r, g, b, a / 3, u1, 0.0F, tex);
            vtx(buf, mat, (float)(center.x + c1 * rOut), (float)center.y, (float)(center.z + s1 * rOut), r, g, b, a, u1, 0.5F, tex);
            vtx(buf, mat, (float)(center.x + c0 * rOut), (float)center.y, (float)(center.z + s0 * rOut), r, g, b, a, u0, 0.5F, tex);
        }
    }

    private static void drawQuadraticRibbon(
        BufferBuilder buf, Matrix4f mat, Vec3 cam, Vec3 p0, Vec3 p1, Vec3 p2,
        double widthStart, double widthEnd, int rgb, float alpha, int segs, boolean tex
    ) {
        Vec3[] pts = new Vec3[segs + 1];
        for (int i = 0; i <= segs; i++) {
            double t = i / (double)segs, mt = 1.0 - t;
            pts[i] = p0.scale(mt * mt).add(p1.scale(2.0 * mt * t)).add(p2.scale(t * t));
        }
        drawPolylineRibbon(buf, mat, cam, pts, widthStart, widthEnd, rgb, alpha, tex);
    }

    private static void drawPolylineRibbon(
        BufferBuilder buf, Matrix4f mat, Vec3 cam, Vec3[] pts,
        double widthStart, double widthEnd, int rgb, float alpha, boolean tex
    ) {
        int n = pts.length;
        if (n < 2) return;
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int a = clampA(alpha);
        if (a <= 2) return;

        Vec3 prevL = null, prevR = null;
        float prevU = 0.0F;
        for (int i = 0; i < n; i++) {
            float u = i / (float)(n - 1);
            Vec3 cur = pts[i];
            Vec3 tangent = (i == 0) ? pts[1].subtract(pts[0])
                : (i == n - 1) ? pts[n - 1].subtract(pts[n - 2])
                : pts[i + 1].subtract(pts[i - 1]);
            Vec3 view = cam.subtract(cur);
            Vec3 side = tangent.cross(view);
            if (side.lengthSqr() < 1.0E-6) side = new Vec3(0, 1, 0);
            double halfW = (widthStart + (widthEnd - widthStart) * u) * 0.5;
            side = side.normalize().scale(halfW);
            Vec3 curL = cur.subtract(side);
            Vec3 curR = cur.add(side);
            if (prevL != null) {
                vtx(buf, mat, (float)prevL.x, (float)prevL.y, (float)prevL.z, r, g, b, a, prevU, 0.0F, tex);
                vtx(buf, mat, (float)curL.x, (float)curL.y, (float)curL.z, r, g, b, a, u, 0.0F, tex);
                vtx(buf, mat, (float)curR.x, (float)curR.y, (float)curR.z, r, g, b, a, u, 1.0F, tex);
                vtx(buf, mat, (float)prevR.x, (float)prevR.y, (float)prevR.z, r, g, b, a, prevU, 1.0F, tex);
            }
            prevL = curL;
            prevR = curR;
            prevU = u;
        }
    }

    private static void vtx(BufferBuilder buf, Matrix4f mat, float x, float y, float z, int r, int g, int b, int a, float u, float v, boolean tex) {
        if (tex) {
            buf.vertex(mat, x, y, z).color(r, g, b, a).uv(u, v).endVertex();
        } else {
            buf.vertex(mat, x, y, z).color(r, g, b, a).endVertex();
        }
    }

    private static float easeOutCubic(float t) {
        float inv = 1.0F - Math.max(0.0F, Math.min(1.0F, t));
        return 1.0F - inv * inv * inv;
    }

    private static float smooth01(float x) {
        float t = Math.max(0.0F, Math.min(1.0F, x));
        return t * t * (3.0F - 2.0F * t);
    }

    private static double hash(long x) {
        x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
        x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
        x = x ^ (x >>> 31);
        return ((x >>> 11) & ((1L << 53) - 1)) / (double)(1L << 53);
    }

    private static int clampA(float alpha) {
        return Math.max(0, Math.min(255, (int)(alpha * 255.0F)));
    }

    private FurnaceMaxRenderer() {}
}
