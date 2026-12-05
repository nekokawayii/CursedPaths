package character.yuki;

import cn.blockforge.generated.nnnnr1201forge2.Client;
import cn.blockforge.generated.nnnnr1201forge2.Network;
import cn.blockforge.generated.nnnnr1201forge2.PhotonFx;
import com.mojang.blaze3d.shaders.BlendMode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * 九十九由基 · 星之怒与式神「凰轮」全 3D 立体网格 + 自定义 GLSL 着色器渲染层。
 * <p>使用 {@code shaders/core/yuki_star_rage.{json,vsh,fsh}}（{@link YukiShaders#starRage}）驱动 7 种专属材质模式：
 * <ul>
 *   <li>Mode 0：3D 截锥马赫空爆壳 & 立体环面压缩波（碎星拳、陨星踢尾锥）</li>
 *   <li>Mode 1：3D 实体骨骼式神「凰轮」（立体脊椎骨节长鞭、旋转骨球、三圈螺旋缠缚蛇躯）</li>
 *   <li>Mode 2：3D 裂空弯曲刀风与高速质量流面</li>
 *   <li>Mode 3：3D 星轨假想质量环面与重力沉陷场</li>
 *   <li>Mode 4：3D 天崩重轰蓄势奇点核与紫金重力环面</li>
 *   <li>Mode 5：3D Voronoi 空间破碎裂纹重轰壳与 10 格裂地弧墙</li>
 *   <li>Mode 6：3D 黑洞螺旋吸积带与冰蓝/橙金坍缩球壳（联动 YukiBlackHole 透镜）</li>
 * </ul>
 * <p>由 {@code ClientBootstrap} 手工注册到游戏总线，禁止加 {@code @Mod.EventBusSubscriber}。
 */
public final class YukiVisuals {
    private static final float MODE_SHOCK = 0f;
    private static final float MODE_GARUDA_BONE = 1f;
    private static final float MODE_BLADE_FLOW = 2f;
    private static final float MODE_MASS_ORBIT = 3f;
    private static final float MODE_SINGULARITY = 4f;
    private static final float MODE_CRACK_BLAST = 5f;
    private static final float MODE_HOLE_SPIRAL = 6f;

    private static final int GOLD = 0xFFFFC46B;
    private static final int AMBER = 0xFFFF8F32;
    private static final int BONE = 0xFFFBF5E6;
    private static final int WHITE = 0xFFFFFBF0;
    private static final int CRIMSON_GOLD = 0xFFFF5E2E;
    private static final int VOID_VIOLET = 0xFF8C52E0;
    private static final int HOLE_CYAN = 0xFF6BD8FF;

    private static final BlendMode OPAQUE_BLEND = new BlendMode();
    private static final BlendMode VANILLA_BLEND = new BlendMode(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL14.GL_FUNC_ADD);

    private record Scene(int kind, int owner, Vec3 pos, Vec3 dir, float size, long born, int life, long seed) {}

    private static final List<Scene> SCENES = new ArrayList<>();
    private static Object world;

    public static void receive(Network.Effect e) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        Vec3 pos = e.position();
        Vec3 dir = e.direction() == null || e.direction().lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : e.direction().normalize();
        int life = Math.max(4, e.life());
        if (SCENES.size() >= 180) SCENES.remove(0);
        if (e.kind() == YukiFx.BIND_COIL && e.seed() > 0) {
            SCENES.removeIf(s -> s.kind == YukiFx.BIND_COIL && s.seed == e.seed());
        } else if (e.kind() == YukiFx.BREAKER_CHARGE) {
            SCENES.removeIf(s -> s.kind == YukiFx.BREAKER_CHARGE && s.owner == e.owner());
        }
        SCENES.add(new Scene(e.kind(), e.owner(), pos, dir, e.size(), now, life, e.seed()));

        switch (e.kind()) {
            case YukiFx.PUNCH -> {
                if (e.seed() == 1) {
                    PhotonFx.spark(pos, 1.4, 0.85, WHITE, GOLD, "textures/effect/glow.png", true, 2, 8, 30, 0.4);
                    Client.shake(4);
                } else {
                    PhotonFx.spark(pos.add(dir.scale(1.8)), 1.1, 0.75, GOLD, AMBER, "textures/effect/glow.png", true, 2, 6, 22, 0.3);
                    Client.shake(3);
                }
            }
            case YukiFx.KICK_BALL -> {
                if (e.seed() == 1) {
                    PhotonFx.spark(pos, 2.2, 1.2, WHITE, AMBER, "textures/effect/glow.png", true, 3, 10, 44, 0.6);
                    Client.shake(8);
                }
            }
            case YukiFx.BREAKER_BLAST -> {
                PhotonFx.spark(pos.add(dir.scale(3.0)), 2.6, 1.4, WHITE, AMBER, "textures/effect/glow.png", true, 3, 12, 56, 0.7);
                Client.shake(12);
                Client.flash(3);
            }
            case YukiFx.HOLE_PULSE -> {
                if (e.seed() == 1) {
                    Client.shake(14);
                }
            }
            default -> {}
        }
    }

    public static void clear() {
        SCENES.clear();
        world = null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (world != mc.level) {
            clear();
            world = mc.level;
        }
        if (mc.level == null || SCENES.isEmpty()) return;
        long now = mc.level.getGameTime();
        SCENES.removeIf(s -> now - s.born > s.life);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (SCENES.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Vec3 cam = e.getCamera().getPosition();
        long now = mc.level.getGameTime();
        float partial = e.getPartialTick();
        float timeSec = (now + partial) / 20.0f;
        PoseStack ps = e.getPoseStack();

        boolean prevDepth = GL30.glIsEnabled(GL30.GL_DEPTH_TEST);
        boolean prevBlend = GL30.glIsEnabled(GL30.GL_BLEND);
        boolean prevCull = GL30.glIsEnabled(GL30.GL_CULL_FACE);
        boolean prevMask = GL30.glGetBoolean(GL30.GL_DEPTH_WRITEMASK);
        int prevSrcRgb = GL30.glGetInteger(GL30.GL_BLEND_SRC_RGB);
        int prevDstRgb = GL30.glGetInteger(GL30.GL_BLEND_DST_RGB);
        int prevSrcAlpha = GL30.glGetInteger(GL30.GL_BLEND_SRC_ALPHA);
        int prevDstAlpha = GL30.glGetInteger(GL30.GL_BLEND_DST_ALPHA);
        int prevTex0 = RenderSystem.getShaderTexture(0);
        ShaderInstance prevShader = RenderSystem.getShader();
        float[] prevColor = RenderSystem.getShaderColor().clone();

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f mat = ps.last().pose();

        // 同步 BlendMode.lastApplied 为原版标准混合，既让后续 beginPass 的自定义混合不被 ShaderInstance.apply() 覆写，
        // 又避免触发 Minecraft 1.20.1 BlendMode.apply() 缓存缺陷导致原版 Gui.renderVignette() 黑屏。
        OPAQUE_BLEND.apply();
        VANILLA_BLEND.apply();
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

        try {
            for (Scene s : SCENES) {
                float age = (now - s.born) + partial;
                if (age < 0 || age > s.life) continue;
                float t = Math.min(1f, Math.max(0f, age / (float) s.life));
                if (s.pos.distanceToSqr(cam) > 96 * 96) continue;

                switch (s.kind) {
                    case YukiFx.PUNCH -> renderPunch3D(mat, cam, s, t, timeSec);
                    case YukiFx.WHIP -> renderWhip3D(mat, cam, s, t, timeSec);
                    case YukiFx.KICK_BALL -> renderKickBall3D(mat, cam, s, t, age, timeSec);
                    case YukiFx.BIND_COIL -> renderBindCoil3D(mat, mc, cam, s, t, age, timeSec);
                    case YukiFx.MASS_AURA -> renderMassAura3D(mat, mc, cam, s, t, age, timeSec);
                    case YukiFx.BREAKER_CHARGE -> renderBreakerCharge3D(mat, mc, cam, s, t, age, timeSec);
                    case YukiFx.BREAKER_BLAST -> renderBreakerBlast3D(mat, cam, s, t, timeSec);
                    case YukiFx.HOLE_PULSE -> renderHolePulse3D(mat, cam, s, t, age, timeSec);
                    default -> {}
                }
            }
        } finally {
            ps.popPose();
            RenderSystem.depthMask(prevMask);
            if (prevDepth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (prevCull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            RenderSystem.blendFuncSeparate(prevSrcRgb, prevDstRgb, prevSrcAlpha, prevDstAlpha);
            if (prevBlend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            RenderSystem.setShaderTexture(0, prevTex0);
            RenderSystem.setShader(() -> prevShader);
            RenderSystem.setShaderColor(prevColor[0], prevColor[1], prevColor[2], prevColor[3]);
        }
    }

    // =========================================================================
    // 着色器绑定辅助（自动适配自定义 GLSL 着色器与回退通路）
    // =========================================================================

    private static void beginPass(Matrix4f mat, float mode, float timeSec, float progress, Vec3 originWorld, Vec3 axis, boolean solid3D) {
        ShaderInstance sh = solid3D ? YukiShaders.garudaBone : YukiShaders.starRage;
        RenderSystem.enableBlend();
        if (solid3D) {
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
            RenderSystem.depthMask(true);
        } else {
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
            RenderSystem.depthMask(false);
        }
        if (sh != null) {
            RenderSystem.setShader(() -> sh);
            var uTime = sh.getUniform("EffectTime");
            if (uTime != null) uTime.set(timeSec);
            var uProg = sh.getUniform("EffectProgress");
            if (uProg != null) uProg.set(progress);
            var uMode = sh.getUniform("EffectMode");
            if (uMode != null) uMode.set(mode);
            var uOrig = sh.getUniform("OriginPos");
            if (uOrig != null) {
                Vector4f o = mat.transform(new Vector4f((float) originWorld.x, (float) originWorld.y, (float) originWorld.z, 1f));
                uOrig.set(o.x, o.y, o.z);
            }
        } else {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
        }
    }

    // =========================================================================
    // 1. 2000 碎星拳（3D 截锥马赫空爆壳 + 3D 立体压缩环面 / 撞墙 3D 半球碎裂穹顶）
    // =========================================================================

    private static void renderPunch3D(Matrix4f mat, Vec3 cam, Scene s, float t, float timeSec) {
        float fade = (1f - t) * (1f - t * 0.35f);
        Vec3 dir = s.dir;
        Vec3[] basis = orthoBasis(dir);

        if (s.seed == 1) {
            // 撞墙二次震荡：3D 半球碎裂重力穹顶 + 立体外扩环面
            beginPass(mat, MODE_CRACK_BLAST, timeSec, t, s.pos, dir, false);
            BufferBuilder buf = Tesselator.getInstance().getBuilder();
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
            float domeR = 0.6f + t * s.size * 1.15f;
            addSphere(buf, mat, s.pos, basis[0], basis[1], dir, domeR, 24, 10, GOLD, fade * 0.9f, 0.0, Math.PI * 0.52);
            addTorus(buf, mat, s.pos.add(dir.scale(0.12)), basis[0], basis[1], dir, domeR * 0.92f, 0.24f * (1f - t * 0.4f), 26, 10, WHITE, fade * 0.95f);
            BufferUploader.drawWithShader(buf.end());
            return;
        }

        // 主拳：3D 立体马赫冲击波截锥壳 + 双层 3D 立体压缩环面
        beginPass(mat, MODE_SHOCK, timeSec, t, s.pos, dir, false);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
        double coneLen = 2.6 + t * (s.size * 0.68);
        float rFront = 0.35f + t * 1.15f;
        float rBack = 1.45f + t * 2.45f;
        Vec3 coneStart = s.pos.add(dir.scale(t * 1.8));
        addConeShell(buf, mat, coneStart, dir, rFront, rBack, coneLen, 28, 7, GOLD, fade * 0.88f);
        // 内层炽白核心冲拳锥
        addConeShell(buf, mat, coneStart.add(dir.scale(0.35)), dir, rFront * 0.55f, rBack * 0.52f, coneLen * 0.72, 22, 5, WHITE, fade * 0.92f);
        // 两圈 3D 立体空气压缩环面
        for (int i = 0; i < 2; i++) {
            Vec3 ringCenter = s.pos.add(dir.scale(1.1 + i * 1.9 + t * (s.size * 0.52)));
            float majorR = 0.95f + i * 0.65f + t * (1.85f + i * 0.7f);
            float minorR = (0.18f + 0.06f * i) * (1f - t * 0.45f);
            addTorus(buf, mat, ringCenter, basis[0], basis[1], dir, majorR, minorR, 28, 10, i == 0 ? WHITE : AMBER, fade * (0.95f - i * 0.18f));
        }
        BufferUploader.drawWithShader(buf.end());
    }

    // =========================================================================
    // 2. 2005 凰轮·裂空长鞭（实体 3D 骨节弯曲蛇鞭 + 3D 弧形裂空刀风曲面）
    // =========================================================================

    private static void renderWhip3D(Matrix4f mat, Vec3 cam, Scene s, float t, float timeSec) {
        float fade = 1f - t * t;
        Vec3 fwd = new Vec3(s.dir.x, 0, s.dir.z);
        if (fwd.lengthSqr() < 1e-4) fwd = new Vec3(0, 0, 1);
        else fwd = fwd.normalize();
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        double flip = s.seed == 1 ? -1.0 : 1.0;
        double halfRad = Math.toRadians(65.0);
        double sweepHead = Math.min(1.0, t * 2.45);
        double sweepTail = Math.max(0.0, sweepHead - 0.78);

        // Pass 1：实体 3D 立体骨节长鞭（Mode 1，实心立体脊椎圆管 + 关节鼓起）
        double headAngle = flip * (-halfRad + 2.0 * halfRad * sweepHead);
        Vec3 headDir = fwd.scale(Math.cos(headAngle)).add(right.scale(Math.sin(headAngle)));
        Vec3 perp = new Vec3(-headDir.z, 0, headDir.x);

        int knots = 24;
        Vec3[] pts = new Vec3[knots];
        float[] rads = new float[knots];
        for (int i = 0; i < knots; i++) {
            double u = i / (double) (knots - 1);
            double lagAngle = headAngle - flip * (u * u * 0.48 * (1.0 - t * 0.45));
            Vec3 segDir = fwd.scale(Math.cos(lagAngle)).add(right.scale(Math.sin(lagAngle)));
            double whipWave = Math.sin(u * Math.PI * 2.2 - t * 7.0) * 0.28 * u;
            pts[i] = s.pos.add(segDir.scale(0.75 + u * (s.size - 0.75))).add(0, whipWave, 0);
            // 周期性脊椎骨节隆起 + 鞭梢略收尖
            float rib = 0.80f + 0.36f * (float) Math.abs(Math.sin(u * Math.PI * 14.0));
            float taper = (float) (1.0 - 0.30 * u);
            rads[i] = 0.28f * rib * taper * (0.65f + 0.35f * fade);
        }

        beginPass(mat, MODE_GARUDA_BONE, timeSec, t, s.pos, headDir, true);
        BufferBuilder boneBuf = Tesselator.getInstance().getBuilder();
        boneBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
        addSweptVertebraeTube(boneBuf, mat, pts, rads, 10, BONE, Math.min(1f, fade * 1.15f));
        BufferUploader.drawWithShader(boneBuf.end());

        // Pass 2：3D 弧形裂空刀风曲面（Mode 2，带上下双曲面厚度与外圈 7-11 格鞭锋亮刃）
        beginPass(mat, MODE_BLADE_FLOW, timeSec, t, s.pos, fwd, false);
        BufferBuilder bladeBuf = Tesselator.getInstance().getBuilder();
        bladeBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
        double aStart = flip * (-halfRad + 2.0 * halfRad * sweepTail);
        double aEnd = headAngle;
        addCurvedBladeSheet(bladeBuf, mat, s.pos, fwd, right, Math.max(1.8, s.size * 0.45), s.size * 1.02, aStart, aEnd, 0.32, 26, GOLD, fade * 0.9f);
        addCurvedBladeSheet(bladeBuf, mat, s.pos.add(0, 0.08, 0), fwd, right, s.size * 0.64, s.size * 1.06, aStart, aEnd, -0.24, 26, WHITE, fade * 0.95f);
        BufferUploader.drawWithShader(bladeBuf.end());
    }

    // =========================================================================
    // 3. 2001 凰轮·陨星踢（高速自转 3D 骨节球体 + 交叉 3D 蛇环 + 3D 马赫音爆锥）
    // =========================================================================

    private static void renderKickBall3D(Matrix4f mat, Vec3 cam, Scene s, float t, float age, float timeSec) {
        float fade = 1f - t;
        if (s.seed == 1) {
            // 缠缚联动·星震爆发：3D 空间破碎半球穹顶 + 双层扩张 3D 环面
            beginPass(mat, MODE_CRACK_BLAST, timeSec, t, s.pos, new Vec3(0, 1, 0), false);
            BufferBuilder buf = Tesselator.getInstance().getBuilder();
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
            float rad = 1.0f + t * s.size * 1.25f;
            addSphere(buf, mat, s.pos, new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), rad * 0.85f, 28, 12, GOLD, fade * 0.92f, 0.0, Math.PI * 0.55);
            addTorus(buf, mat, s.pos.add(0, 0.25, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), rad, 0.42f * (1f - t * 0.35f), 32, 12, WHITE, fade * 0.95f);
            addTorus(buf, mat, s.pos.add(0, 0.85 + t * 1.4, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), rad * 0.68f, 0.28f * (1f - t * 0.4f), 28, 10, AMBER, fade * 0.85f);
            BufferUploader.drawWithShader(buf.end());
            return;
        }

        Vec3 dir = s.dir;
        Vec3[] basis = orthoBasis(dir);
        float spin = age * 0.95f;
        Vec3 rotU = basis[0].scale(Math.cos(spin)).add(basis[1].scale(Math.sin(spin))).normalize();
        Vec3 rotV = basis[1].scale(Math.cos(spin)).subtract(basis[0].scale(Math.sin(spin))).normalize();

        // Pass 1：实体 3D 蜷缩成球体的骨节式神「凰轮」（球核 + 双交叉旋转骨环面）
        beginPass(mat, MODE_GARUDA_BONE, timeSec, t, s.pos, dir, true);
        BufferBuilder boneBuf = Tesselator.getInstance().getBuilder();
        boneBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
        addSphere(boneBuf, mat, s.pos, rotU, rotV, dir, s.size * 0.68f, 20, 12, BONE, Math.min(1f, fade * 1.25f), -Math.PI * 0.5, Math.PI * 0.5);
        addTorus(boneBuf, mat, s.pos, rotU, dir, rotV, s.size * 0.88f, 0.24f, 22, 10, BONE, Math.min(1f, fade * 1.25f));
        addTorus(boneBuf, mat, s.pos, rotV, dir, rotU, s.size * 0.88f, 0.22f, 22, 10, GOLD, Math.min(1f, fade * 1.15f));
        BufferUploader.drawWithShader(boneBuf.end());

        // Pass 2：尾部 3D 立体马赫音爆截锥壳 + 压缩冲击环面
        beginPass(mat, MODE_SHOCK, timeSec, t, s.pos, dir, false);
        BufferBuilder shockBuf = Tesselator.getInstance().getBuilder();
        shockBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
        Vec3 backStart = s.pos.add(dir.scale(0.5));
        addConeShell(shockBuf, mat, backStart, dir.scale(-1), 0.35f, 2.25f + t * 1.4f, 4.6 + t * 1.8, 26, 6, GOLD, fade * 0.88f);
        addTorus(shockBuf, mat, s.pos.subtract(dir.scale(1.1 + t * 1.2)), basis[0], basis[1], dir, 1.15f + t * 1.65f, 0.24f * (1f - t * 0.4f), 26, 10, WHITE, fade * 0.9f);
        BufferUploader.drawWithShader(shockBuf.end());
    }

    // =========================================================================
    // 4. 2006 凰轮·重压缠缚（3D 螺旋骨节蛇躯盘绕目标 + 脚下 3D 重力沉陷环面）
    // =========================================================================

    private static void renderBindCoil3D(Matrix4f mat, Minecraft mc, Vec3 cam, Scene s, float t, float age, float timeSec) {
        Vec3 base = s.pos;
        float r = Math.max(0.95f, s.size);
        float height = 1.6f;
        if (s.seed > 0) {
            Entity target = mc.level.getEntity((int) s.seed);
            if (target != null && target.isAlive()) {
                base = target.position();
                r = Math.max(0.75f, target.getBbWidth() * 0.92f);
                height = target.getBbHeight();
            }
        }
        float fade = t < 0.08f ? t / 0.08f : (t > 0.88f ? (1f - t) / 0.12f : 1f);
        float tighten = 1.18f - 0.20f * Math.min(1f, t * 4.0f);

        // Pass 1：实体 3D 螺旋骨节凰轮蛇躯（单条连续 3 圈 3D 螺旋管，带脊椎鼓节）
        int helixPts = 44;
        Vec3[] pts = new Vec3[helixPts];
        float[] rads = new float[helixPts];
        double turns = s.seed == 0 ? 2.2 : 3.2;
        double baseRot = age * 0.16;
        for (int i = 0; i < helixPts; i++) {
            double u = i / (double) (helixPts - 1);
            double ang = baseRot + u * Math.PI * 2.0 * turns;
            double hr = (s.seed == 0 ? (2.6 - u * 0.9) : (r * tighten * (1.06 - 0.12 * Math.sin(u * Math.PI))));
            double hy = s.seed == 0 ? (0.28 + u * 0.95) : (height * (0.14 + u * 0.78));
            pts[i] = new Vec3(base.x + Math.cos(ang) * hr, base.y + hy, base.z + Math.sin(ang) * hr);
            float rib = 0.82f + 0.30f * (float) Math.abs(Math.sin(u * Math.PI * 20.0));
            float endTaper = (float) Math.sin(Math.min(1.0, Math.max(0.08, u)) * Math.PI);
            rads[i] = (s.seed == 0 ? 0.24f : 0.19f) * rib * (0.55f + 0.45f * endTaper);
        }

        beginPass(mat, MODE_GARUDA_BONE, timeSec, t, base.add(0, height * 0.5, 0), new Vec3(0, 1, 0), true);
        BufferBuilder boneBuf = Tesselator.getInstance().getBuilder();
        boneBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
        addSweptVertebraeTube(boneBuf, mat, pts, rads, 9, BONE, fade);
        BufferUploader.drawWithShader(boneBuf.end());

        // Pass 2：脚下 3D 立体重力沉陷双环面 + 下压重力截锥壳
        beginPass(mat, MODE_MASS_ORBIT, timeSec, t, base, new Vec3(0, 1, 0), false);
        BufferBuilder gravBuf = Tesselator.getInstance().getBuilder();
        gravBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
        float pulse = 1f + 0.06f * (float) Math.sin(age * 0.55f);
        float outerR = (s.seed == 0 ? 3.1f : r * 2.25f) * pulse;
        addTorus(gravBuf, mat, base.add(0, 0.14, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), outerR, 0.22f, 32, 10, GOLD, fade * 0.9f);
        addTorus(gravBuf, mat, base.add(0, 0.18, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), outerR * 0.62f, 0.14f, 26, 8, AMBER, fade * 0.8f);
        // 向下压迫的通透 3D 重力场光锥（低不透明度加法辉光，衬托而不遮挡内部骨节凰轮）
        addConeShell(gravBuf, mat, base.add(0, height + 0.8, 0), new Vec3(0, -1, 0), outerR * 0.42f, outerR * 0.96f, height + 0.65, 24, 5, GOLD, fade * 0.24f);
        BufferUploader.drawWithShader(gravBuf.end());
    }

    // =========================================================================
    // 5. 2002 星之怒·假想质量（2–5 圈 3D 倾斜立体星轨环面 / 潜行卸重 3D 斥力球壳）
    // =========================================================================

    private static void renderMassAura3D(Matrix4f mat, Minecraft mc, Vec3 cam, Scene s, float t, float age, float timeSec) {
        Vec3 center = s.pos;
        Entity owner = mc.level.getEntity(s.owner);
        if (owner != null && owner.isAlive()) {
            center = owner.position().add(0, owner.getBbHeight() * 0.52, 0);
        }
        float fade = 1f - t * t;

        if (s.seed == 1) {
            // 潜行卸重：3D 斥力扩张球壳 + 地面立体斥浪环面
            beginPass(mat, MODE_MASS_ORBIT, timeSec, t, center, new Vec3(0, 1, 0), false);
            BufferBuilder buf = Tesselator.getInstance().getBuilder();
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
            float rad = 0.8f + t * s.size;
            addSphere(buf, mat, center, new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), rad * 0.82f, 26, 12, WHITE, fade * 0.55f, -Math.PI * 0.45, Math.PI * 0.45);
            addTorus(buf, mat, center.add(0, -0.55, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), rad, 0.28f * (1f - t * 0.4f), 32, 10, GOLD, fade * 0.95f);
            BufferUploader.drawWithShader(buf.end());
            return;
        }

        int stacks = Math.max(1, Math.min(10, Math.round(s.size)));
        int rings = 2 + stacks / 3; // 2~5 圈 3D 立体星轨环面
        beginPass(mat, MODE_MASS_ORBIT, timeSec, t, center, new Vec3(0, 1, 0), false);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
        for (int i = 0; i < rings; i++) {
            double rot = age * (0.13 + i * 0.055) + i * 1.15;
            double tilt = 0.42 + i * 0.26;
            Vec3 n = new Vec3(Math.sin(tilt) * Math.cos(rot), Math.cos(tilt), Math.sin(tilt) * Math.sin(rot)).normalize();
            Vec3[] b = orthoBasis(n);
            float majorR = 1.15f + i * 0.30f + t * 0.45f;
            float minorR = 0.085f + stacks * 0.008f;
            addTorus(buf, mat, center, b[0], b[1], n, majorR, minorR, 30, 8, i % 2 == 0 ? GOLD : AMBER, fade * 0.92f);
        }
        // 脚下 4 格 3D 扩张斥浪环面
        addTorus(buf, mat, center.add(0, -0.82, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), 0.75f + t * 3.6f, 0.22f * (1f - t * 0.5f), 32, 10, GOLD, fade * 0.85f);
        BufferUploader.drawWithShader(buf.end());
    }

    // =========================================================================
    // 6. 2003 星之怒·天崩重轰（蓄势 3D 奇点球核 + 爆发 3D 空间破碎锥壳与裂地弧墙）
    // =========================================================================

    private static void renderBreakerCharge3D(Matrix4f mat, Minecraft mc, Vec3 cam, Scene s, float t, float age, float timeSec) {
        Vec3 pos = s.pos;
        Vec3 dir = s.dir;
        Entity owner = mc.level.getEntity(s.owner);
        if (owner != null && owner.isAlive()) {
            dir = owner.getLookAngle().normalize();
            pos = owner.getEyePosition().add(dir.scale(1.2));
        }
        Vec3[] basis = orthoBasis(dir);
        float coreR = 0.28f + (1f - t) * 0.52f;
        float ringR = 1.85f * (1f - t * 0.70f);

        beginPass(mat, MODE_SINGULARITY, timeSec, t, pos, dir, false);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
        // 拳锋 3D 坍缩奇点核球 + 双层倾斜紫金重力环面
        addSphere(buf, mat, pos, basis[0], basis[1], dir, coreR, 20, 12, WHITE, 0.95f, -Math.PI * 0.5, Math.PI * 0.5);
        addTorus(buf, mat, pos, basis[0], basis[1], dir, ringR, 0.18f, 28, 10, VOID_VIOLET, 0.92f);
        double spin = age * 0.45;
        Vec3 tiltedN = basis[0].scale(Math.cos(spin)).add(basis[1].scale(Math.sin(spin))).normalize();
        Vec3[] tb = orthoBasis(tiltedN);
        addTorus(buf, mat, pos, tb[0], tb[1], tiltedN, ringR * 0.78f, 0.14f, 24, 8, GOLD, 0.9f);
        BufferUploader.drawWithShader(buf.end());
    }

    private static void renderBreakerBlast3D(Matrix4f mat, Vec3 cam, Scene s, float t, float timeSec) {
        float fade = (1f - t) * (1f - t * 0.32f);
        Vec3 dir = s.dir;
        Vec3[] basis = orthoBasis(dir);

        // Pass 1：主 3D 空间破碎锥壳 + 三层扩张 3D 空间断裂环面
        beginPass(mat, MODE_CRACK_BLAST, timeSec, t, s.pos, dir, false);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);

        double waveLen = 3.0 + t * s.size * 0.85;
        addConeShell(buf, mat, s.pos, dir, 0.6f + t * 1.4f, 2.4f + t * 3.8f, waveLen, 32, 8, CRIMSON_GOLD, fade * 0.92f);
        addConeShell(buf, mat, s.pos.add(dir.scale(0.5)), dir, 0.35f + t * 0.9f, 1.5f + t * 2.4f, waveLen * 0.78, 26, 6, WHITE, fade * 0.95f);

        for (int i = 0; i < 3; i++) {
            Vec3 rc = s.pos.add(dir.scale(1.0 + i * 2.3 + t * s.size * 0.62));
            float majorR = 1.25f + i * 0.75f + t * (3.2f + i * 1.05f);
            float minorR = (0.34f + 0.08f * i) * (1f - t * 0.42f);
            int col = i == 0 ? WHITE : (i == 1 ? GOLD : CRIMSON_GOLD);
            addTorus(buf, mat, rc, basis[0], basis[1], dir, majorR, minorR, 32, 10, col, fade * (0.98f - i * 0.15f));
        }

        // 10 格前冲 3D 裂地冲击弧墙（沿水平朝向推开一座 3D 拱壳）
        Vec3 fwd = new Vec3(dir.x, 0, dir.z);
        if (fwd.lengthSqr() < 1e-4) fwd = new Vec3(0, 0, 1);
        else fwd = fwd.normalize();
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        double frontDist = 1.8 + Math.min(1.0, t * 1.45) * (s.size - 1.2);
        Vec3 wallCenter = s.pos.add(0, -0.7, 0).add(fwd.scale(frontDist));
        addSphere(buf, mat, wallCenter, right, new Vec3(0, 1, 0), fwd, 2.4f + t * 2.2f, 24, 10, GOLD, fade * 0.85f, 0.0, Math.PI * 0.48);
        BufferUploader.drawWithShader(buf.end());
    }

    // =========================================================================
    // 7. 2007 终极奥义·质量坍缩黑洞（3D 螺旋吸入能量管 + 终爆 3D 双色坍缩球壳）
    // =========================================================================

    private static void renderHolePulse3D(Matrix4f mat, Vec3 cam, Scene s, float t, float age, float timeSec) {
        float fade = 1f - t;
        beginPass(mat, MODE_HOLE_SPIRAL, timeSec, t, s.pos, new Vec3(0, 1, 0), false);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);

        if (s.seed == 1) {
            // 终末内爆：3D 冰蓝/橙金双层扩张坍缩球壳 + 3D 立体吸积环面
            float rad = 1.8f + t * s.size * 1.35f;
            addSphere(buf, mat, s.pos, new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), rad * 0.82f, 30, 14, HOLE_CYAN, fade * 0.72f, -Math.PI * 0.48, Math.PI * 0.48);
            addTorus(buf, mat, s.pos, new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), rad, 0.52f * (1f - t * 0.35f), 36, 12, AMBER, fade * 0.95f);
            addTorus(buf, mat, s.pos, new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), rad * 0.65f, 0.36f * (1f - t * 0.4f), 30, 10, HOLE_CYAN, fade * 0.9f);
        } else {
            // 持续 5 秒引力：6 条 3D 空间螺旋吸入能量管向奇点卷入
            for (int arm = 0; arm < 6; arm++) {
                double baseA = arm * Math.PI * 2.0 / 6.0 + age * 0.22;
                int segs = 10;
                Vec3[] pts = new Vec3[segs];
                float[] rads = new float[segs];
                for (int i = 0; i < segs; i++) {
                    double u = i / (double) (segs - 1);
                    double r = s.size * (1.0 - t * 0.45) * (1.0 - u * 0.85);
                    double a = baseA + u * 2.1;
                    double y = Math.sin(a * 1.5 + arm) * (1.2 * (1.0 - u));
                    pts[i] = s.pos.add(Math.cos(a) * r, y, Math.sin(a) * r);
                    rads[i] = (float) (0.20 * (1.0 - u * 0.65));
                }
                addSweptVertebraeTube(buf, mat, pts, rads, 6, arm % 2 == 0 ? HOLE_CYAN : AMBER, fade * 0.78f);
            }
        }
        BufferUploader.drawWithShader(buf.end());
    }

    // =========================================================================
    // 3D 程序化网格构建器（全部采用 POSITION_COLOR_TEX 顶点格式）
    // =========================================================================

    private static Vec3[] orthoBasis(Vec3 normal) {
        Vec3 n = normal.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : normal.normalize();
        Vec3 ref = Math.abs(n.y) < 0.92 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 u = n.cross(ref).normalize();
        Vec3 v = n.cross(u).normalize();
        return new Vec3[]{u, v};
    }

    /** 3D 立体环面网格（Torus）。 */
    private static void addTorus(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 u, Vec3 v, Vec3 n,
                                 float majorR, float minorR, int majorSegs, int minorSegs, int argb, float alpha) {
        if (alpha <= 0.01f || majorR <= 0.02f || minorR <= 0.005f) return;
        for (int i = 0; i < majorSegs; i++) {
            double phi0 = i * Math.PI * 2.0 / majorSegs;
            double phi1 = (i + 1) * Math.PI * 2.0 / majorSegs;
            float u0 = i / (float) majorSegs;
            float u1 = (i + 1) / (float) majorSegs;
            Vec3 d0 = u.scale(Math.cos(phi0)).add(v.scale(Math.sin(phi0)));
            Vec3 d1 = u.scale(Math.cos(phi1)).add(v.scale(Math.sin(phi1)));
            Vec3 c0 = center.add(d0.scale(majorR));
            Vec3 c1 = center.add(d1.scale(majorR));
            for (int j = 0; j < minorSegs; j++) {
                double th0 = j * Math.PI * 2.0 / minorSegs;
                double th1 = (j + 1) * Math.PI * 2.0 / minorSegs;
                float v0 = j / (float) minorSegs;
                float v1 = (j + 1) / (float) minorSegs;
                Vec3 p00 = c0.add(d0.scale(Math.cos(th0) * minorR)).add(n.scale(Math.sin(th0) * minorR));
                Vec3 p10 = c1.add(d1.scale(Math.cos(th0) * minorR)).add(n.scale(Math.sin(th0) * minorR));
                Vec3 p11 = c1.add(d1.scale(Math.cos(th1) * minorR)).add(n.scale(Math.sin(th1) * minorR));
                Vec3 p01 = c0.add(d0.scale(Math.cos(th1) * minorR)).add(n.scale(Math.sin(th1) * minorR));
                emitQuad(buf, mat, p00, u0, v0, p10, u1, v0, p11, u1, v1, p01, u0, v1, argb, alpha);
            }
        }
    }

    /** 3D 立体球壳 / 半球穹顶网格（UV-Sphere）。 */
    private static void addSphere(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 u, Vec3 v, Vec3 n,
                                  float radius, int lonSegs, int latSegs, int argb, float alpha,
                                  double latMin, double latMax) {
        if (alpha <= 0.01f || radius <= 0.02f) return;
        for (int j = 0; j < latSegs; j++) {
            double la0 = latMin + (latMax - latMin) * (j / (double) latSegs);
            double la1 = latMin + (latMax - latMin) * ((j + 1) / (double) latSegs);
            float tv0 = j / (float) latSegs;
            float tv1 = (j + 1) / (float) latSegs;
            double r0 = Math.cos(la0) * radius, y0 = Math.sin(la0) * radius;
            double r1 = Math.cos(la1) * radius, y1 = Math.sin(la1) * radius;
            for (int i = 0; i < lonSegs; i++) {
                double lo0 = i * Math.PI * 2.0 / lonSegs;
                double lo1 = (i + 1) * Math.PI * 2.0 / lonSegs;
                float tu0 = i / (float) lonSegs;
                float tu1 = (i + 1) / (float) lonSegs;
                Vec3 d0 = u.scale(Math.cos(lo0)).add(v.scale(Math.sin(lo0)));
                Vec3 d1 = u.scale(Math.cos(lo1)).add(v.scale(Math.sin(lo1)));
                Vec3 p00 = center.add(d0.scale(r0)).add(n.scale(y0));
                Vec3 p10 = center.add(d1.scale(r0)).add(n.scale(y0));
                Vec3 p11 = center.add(d1.scale(r1)).add(n.scale(y1));
                Vec3 p01 = center.add(d0.scale(r1)).add(n.scale(y1));
                emitQuad(buf, mat, p00, tu0, tv0, p10, tu1, tv0, p11, tu1, tv1, p01, tu0, tv1, argb, alpha);
            }
        }
    }

    /** 3D 截锥马赫冲击波壳（Truncated Cone Shell）。 */
    private static void addConeShell(BufferBuilder buf, Matrix4f mat, Vec3 start, Vec3 axis,
                                     float rStart, float rEnd, double length, int radialSegs, int lenSegs,
                                     int argb, float alpha) {
        if (alpha <= 0.01f || length <= 0.05) return;
        Vec3 dir = axis.normalize();
        Vec3[] basis = orthoBasis(dir);
        for (int j = 0; j < lenSegs; j++) {
            float v0 = j / (float) lenSegs;
            float v1 = (j + 1) / (float) lenSegs;
            // 微凸拱形轮廓，比僵硬直圆锥更有空气压缩体积感
            double rad0 = rStart + (rEnd - rStart) * Math.pow(v0, 0.78);
            double rad1 = rStart + (rEnd - rStart) * Math.pow(v1, 0.78);
            Vec3 c0 = start.add(dir.scale(length * v0));
            Vec3 c1 = start.add(dir.scale(length * v1));
            for (int i = 0; i < radialSegs; i++) {
                double a0 = i * Math.PI * 2.0 / radialSegs;
                double a1 = (i + 1) * Math.PI * 2.0 / radialSegs;
                float u0 = i / (float) radialSegs;
                float u1 = (i + 1) / (float) radialSegs;
                Vec3 d0 = basis[0].scale(Math.cos(a0)).add(basis[1].scale(Math.sin(a0)));
                Vec3 d1 = basis[0].scale(Math.cos(a1)).add(basis[1].scale(Math.sin(a1)));
                emitQuad(buf, mat,
                    c0.add(d0.scale(rad0)), u0, v0,
                    c0.add(d1.scale(rad0)), u1, v0,
                    c1.add(d1.scale(rad1)), u1, v1,
                    c1.add(d0.scale(rad1)), u0, v1,
                    argb, alpha);
            }
        }
    }

    /** 3D 弯曲管状脊椎蛇体（沿任意 3D 曲线扫掠圆管截面，带骨节半径变化）。 */
    private static void addSweptVertebraeTube(BufferBuilder buf, Matrix4f mat, Vec3[] pts, float[] radii,
                                              int radialSegs, int argb, float alpha) {
        if (alpha <= 0.01f || pts.length < 2) return;
        int n = pts.length;
        Vec3[] uAxes = new Vec3[n];
        Vec3[] vAxes = new Vec3[n];
        for (int i = 0; i < n; i++) {
            Vec3 tangent = i == 0 ? pts[1].subtract(pts[0])
                : (i == n - 1 ? pts[n - 1].subtract(pts[n - 2]) : pts[i + 1].subtract(pts[i - 1]));
            Vec3[] b = orthoBasis(tangent);
            if (i > 0) {
                // 保持相邻截面坐标架连续，避免管体扭结
                Vec3 tNorm = tangent.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : tangent.normalize();
                Vec3 prevU = uAxes[i - 1];
                Vec3 proj = prevU.subtract(tNorm.scale(prevU.dot(tNorm)));
                if (proj.lengthSqr() > 1e-5) {
                    Vec3 nu = proj.normalize();
                    Vec3 nv = tNorm.cross(nu).normalize();
                    uAxes[i] = nu;
                    vAxes[i] = nv;
                    continue;
                }
            }
            uAxes[i] = b[0];
            vAxes[i] = b[1];
        }
        for (int i = 0; i < n - 1; i++) {
            float u0 = i / (float) (n - 1);
            float u1 = (i + 1) / (float) (n - 1);
            float r0 = radii[i], r1 = radii[i + 1];
            for (int j = 0; j < radialSegs; j++) {
                double a0 = j * Math.PI * 2.0 / radialSegs;
                double a1 = (j + 1) * Math.PI * 2.0 / radialSegs;
                float v0 = j / (float) radialSegs;
                float v1 = (j + 1) / (float) radialSegs;
                double c0 = Math.cos(a0), s0 = Math.sin(a0);
                double c1 = Math.cos(a1), s1 = Math.sin(a1);
                Vec3 p00 = pts[i].add(uAxes[i].scale(c0 * r0)).add(vAxes[i].scale(s0 * r0));
                Vec3 p01 = pts[i].add(uAxes[i].scale(c1 * r0)).add(vAxes[i].scale(s1 * r0));
                Vec3 p11 = pts[i + 1].add(uAxes[i + 1].scale(c1 * r1)).add(vAxes[i + 1].scale(s1 * r1));
                Vec3 p10 = pts[i + 1].add(uAxes[i + 1].scale(c0 * r1)).add(vAxes[i + 1].scale(s0 * r1));
                emitQuad(buf, mat, p00, u0, v0, p10, u1, v0, p11, u1, v1, p01, u0, v1, argb, alpha);
            }
        }
    }

    /** 3D 弧形裂空刀风曲面（带纵向拱起，告别纯平纸片）。 */
    private static void addCurvedBladeSheet(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 fwd, Vec3 right,
                                            double rIn, double rOut, double aStart, double aEnd,
                                            double archY, int segs, int argb, float alpha) {
        if (alpha <= 0.01f) return;
        for (int i = 0; i < segs; i++) {
            float u0 = i / (float) segs;
            float u1 = (i + 1) / (float) segs;
            double a0 = aStart + (aEnd - aStart) * u0;
            double a1 = aStart + (aEnd - aStart) * u1;
            Vec3 d0 = fwd.scale(Math.cos(a0)).add(right.scale(Math.sin(a0)));
            Vec3 d1 = fwd.scale(Math.cos(a1)).add(right.scale(Math.sin(a1)));
            double y0 = Math.sin(u0 * Math.PI) * archY;
            double y1 = Math.sin(u1 * Math.PI) * archY;
            emitQuad(buf, mat,
                center.add(d0.scale(rIn)), u0, 0f,
                center.add(d0.scale(rOut)).add(0, y0, 0), u0, 1f,
                center.add(d1.scale(rOut)).add(0, y1, 0), u1, 1f,
                center.add(d1.scale(rIn)), u1, 0f,
                argb, alpha);
        }
    }

    /** 遵循 DefaultVertexFormat.POSITION_COLOR_TEX 顺序：vertex -> color -> uv -> endVertex。 */
    private static void emitQuad(BufferBuilder buf, Matrix4f mat,
                                 Vec3 p0, float u0, float v0,
                                 Vec3 p1, float u1, float v1,
                                 Vec3 p2, float u2, float v2,
                                 Vec3 p3, float u3, float v3,
                                 int argb, float alpha) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
        buf.vertex(mat, (float) p0.x, (float) p0.y, (float) p0.z).color(r, g, b, a).uv(u0, v0).endVertex();
        buf.vertex(mat, (float) p1.x, (float) p1.y, (float) p1.z).color(r, g, b, a).uv(u1, v1).endVertex();
        buf.vertex(mat, (float) p2.x, (float) p2.y, (float) p2.z).color(r, g, b, a).uv(u2, v2).endVertex();
        buf.vertex(mat, (float) p3.x, (float) p3.y, (float) p3.z).color(r, g, b, a).uv(u3, v3).endVertex();
    }

    private YukiVisuals() {}
}
