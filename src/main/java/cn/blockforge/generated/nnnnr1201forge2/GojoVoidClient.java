package cn.blockforge.generated.nnnnr1201forge2;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.util.Random;

/**
 * 五条悟领域 · 无量空处（全新独立客户端视觉系统，彻底替代旧 Photon 画布）。
 *
 * <p>三阶段全局同步时间轴（基于服务端广播的已流逝刻数 {@code elapsed}，所有场内玩家与中途进入者一致）：
 * <ol>
 *   <li><b>开启阶段（0 ~ {@link #DECEL_START_TICKS} tick，即 0 ~ 3.0s）</b>：
 *       地面呈纯黑水面并泛动态水波纹；背景纯黑；{@value #STRIPE_COUNT} 条彩色信息长条高速飞向世界坐标正南（+Z，F3=South）。</li>
 *   <li><b>减速阶段（{@link #DECEL_START_TICKS} ~ {@link #BLACK_HOLE_TICKS} tick，即 3.0s ~ 4.8s）</b>：
 *       所有彩色长条按解析减速曲线 {@code (1 - u)^DECEL_POWER} 平滑减速直至完全静止。</li>
 *   <li><b>黑洞与星空阶段（≥ {@link #BLACK_HOLE_TICKS} tick，持续至领域结束）</b>：
 *       长条停下瞬间彻底消失；同一时刻世界正南（+Z）生成带璀璨白色吸积盘的 3D 引力偏折黑洞，
 *       除纯黑水波纹地板外全部切换为 360° 无缝星空图片，并在星空中随机生成出现后消散的白色水墨。</li>
 * </ol>
 *
 * <p>注意：本类不带 {@code @Mod.EventBusSubscriber}，由 {@link ClientBootstrap} 手动接线，
 * 专用服务端绝不加载本类。</p>
 */
public final class GojoVoidClient {
    // ------------------------------------------------------------ 时间轴常量（单位：tick，20 tick = 1 秒）
    /** 开启后 3.0 秒（60 tick）开始减速。 */
    public static final double DECEL_START_TICKS = 60.0;
    /** 减速持续 1.8 秒（36 tick），从全速平滑减至静止。 */
    public static final double DECEL_DURATION_TICKS = 36.0;
    /** 第 96 tick（4.8 秒）：长条完全停下并消失，同一瞬间南边生成白吸积盘黑洞、星空背景与随机白色水墨。 */
    public static final double BLACK_HOLE_TICKS = DECEL_START_TICKS + DECEL_DURATION_TICKS;
    /** 减速幂指数：前端即能明显感知降速，末段丝滑定格归零。 */
    public static final double DECEL_POWER = 2.2;
    /** 黑洞诞生瞬间的南向纯白奇点闪光持续刻数。 */
    public static final double BIRTH_FLASH_TICKS = 14.0;

    // ------------------------------------------------------------ 性能预算常量
    /** 彩色长条总数量（预分配平铺数组，单次 DrawCall 渲染，避免掉帧）。 */
    public static final int STRIPE_COUNT = 900;
    /** 同步活跃的随机白色水墨槽位数（持续随机生成、浮现、舒展、消散）。 */
    public static final int INK_SLOTS = 46;

    private static final ResourceLocation STARFIELD_TEX =
        new ResourceLocation("jujutsu_kaisen_cursed_paths", "textures/effect/gojo_void_starfield.png");
    private static final ResourceLocation WHITE_INK_TEX =
        new ResourceLocation("jujutsu_kaisen_cursed_paths", "textures/effect/gojo_void_ink.png");
    private static final ResourceLocation SHADER_ID =
        new ResourceLocation("jujutsu_kaisen_cursed_paths", "gojo_void_space");

    /** 12 种高饱和度光谱色：还原无量空处信息洪流的绚丽彩条。 */
    private static final int[] STRIPE_PALETTE = {
        0x2CF6FF, // 电光青
        0xFF2E93, // 霓虹洋红
        0xFF3B30, // 炽烈绯红
        0xB54BFF, // 亮紫罗兰
        0x3FA2FF, // 天光蓝
        0xFFE14D, // 耀金黄
        0x39F08A, // 翡翠青绿
        0xFF7A26, // 炽橙
        0x9BE7FF, // 冰晶蓝
        0xE052FF, // 玫紫
        0x2CE5B8, // 青碧
        0xF2FAFF  // 极光白蓝
    };

    // ------------------------------------------------------------ 预分配彩色长条数据（零 GC）
    private static final double WRAP_X = 68.0, WRAP_Z = 78.0;
    private static final float[] ST_X = new float[STRIPE_COUNT];
    private static final float[] ST_Y = new float[STRIPE_COUNT];
    private static final float[] ST_Z = new float[STRIPE_COUNT];
    private static final float[] ST_SPEED = new float[STRIPE_COUNT];
    private static final float[] ST_LEN = new float[STRIPE_COUNT];
    private static final float[] ST_WIDTH = new float[STRIPE_COUNT];
    private static final int[] ST_RGB = new int[STRIPE_COUNT];
    private static final float[] ST_ALPHA = new float[STRIPE_COUNT];

    static {
        Random rng = new Random(0x564F4944L);
        for (int i = 0; i < STRIPE_COUNT; i++) {
            // 三层纵深分布：近景少而精致、中远景铺天盖地
            int layer = i < 180 ? 0 : (i < 540 ? 1 : 2);
            double xSpan = layer == 0 ? 30.0 : (layer == 1 ? 54.0 : WRAP_X);
            ST_X[i] = (float) ((rng.nextDouble() * 2.0 - 1.0) * xSpan);
            // 全部分布在纯黑地板上方（0.70 ~ 56 格），低空略密、高空舒展
            double yBias = Math.pow(rng.nextDouble(), 1.35);
            ST_Y[i] = (float) (0.70 + yBias * (layer == 0 ? 18.0 : (layer == 1 ? 38.0 : 56.0)));
            ST_Z[i] = (float) ((rng.nextDouble() * 2.0 - 1.0) * WRAP_Z);
            // 沿世界正南（+Z）高速飞行：约 50 ~ 122 格/秒
            double spd = layer == 0 ? (2.5 + rng.nextDouble() * 1.6)
                : (layer == 1 ? (3.1 + rng.nextDouble() * 2.2) : (3.7 + rng.nextDouble() * 2.4));
            ST_SPEED[i] = (float) spd;
            ST_LEN[i] = (float) (8.0 + rng.nextDouble() * (layer == 0 ? 13.0 : 22.0));
            // 保持修长凌厉的光条比例，杜绝贴脸粗块
            ST_WIDTH[i] = (float) ((layer == 0 ? 0.036 : (layer == 1 ? 0.062 : 0.095)) + rng.nextDouble() * 0.055);
            ST_RGB[i] = STRIPE_PALETTE[rng.nextInt(STRIPE_PALETTE.length)];
            ST_ALPHA[i] = (float) (0.68 + rng.nextDouble() * 0.32);
        }
    }

    // ------------------------------------------------------------ 着色器注册（由 ClientBootstrap 挂到 modBus）
    private static ShaderInstance spaceShader;
    private static boolean shaderTriedLazy, shaderWarned;

    public static final class Registration {
        @SubscribeEvent
        public static void shaders(RegisterShadersEvent event) {
            spaceShader = null;
            shaderTriedLazy = false;
            shaderWarned = false;
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(), SHADER_ID, DefaultVertexFormat.POSITION),
                    s -> { spaceShader = s; shaderWarned = false; });
            } catch (java.io.IOException | RuntimeException ex) {
                shaderWarned = true;
                com.mojang.logging.LogUtils.getLogger().warn("[无量空处] 空间着色器加载失败，启用兼容回退渲染", ex);
            }
        }
    }

    private static ShaderInstance getSpaceShader() {
        if (spaceShader != null || shaderTriedLazy) return spaceShader;
        shaderTriedLazy = true;
        try {
            var mc = Minecraft.getInstance();
            spaceShader = new ShaderInstance(mc.getResourceManager(), SHADER_ID, DefaultVertexFormat.POSITION);
            shaderWarned = false;
        } catch (Throwable ex) {
            if (!shaderWarned) {
                shaderWarned = true;
                com.mojang.logging.LogUtils.getLogger().warn("[无量空处] 空间着色器按需加载失败，启用兼容回退渲染：{}", ex.toString());
            }
        }
        return spaceShader;
    }

    // ------------------------------------------------------------ 领域状态与同步时间轴
    private static int ownerId = Integer.MIN_VALUE;
    private static Vec3 center, anchor;
    private static double radius;
    private static double floorY;
    private static long end, time;
    private static long closedAt = Long.MIN_VALUE / 4;
    /** 同步基准：当客户端刻 = syncTick 时，领域已精确运行 elapsedAtSync 刻。 */
    private static long syncTick;
    private static double elapsedAtSync;
    /** 本场领域稳定随机种子（保证同场玩家看到的随机白色水墨位置与顺序一致）。 */
    private static long domainSeed = 1L;
    private static Object boundLevel;

    /** 兼容旧签名（默认从第 0 刻开始）。 */
    public static void open(int owner, Vec3 at, Vec3 face, double r, int life) {
        open(owner, at, r, life, 0L);
    }

    /** 展开或中途加入：接收服务端权威已流逝刻数 {@code serverElapsedTicks}。 */
    public static void open(int owner, Vec3 at, double r, int life, long serverElapsedTicks) {
        ownerId = owner;
        center = at;
        anchor = at;
        radius = Math.max(16.0, r);
        end = time + Math.max(20, life);
        closedAt = Long.MIN_VALUE / 4;
        syncTick = time;
        elapsedAtSync = Math.max(0.0, (double) serverElapsedTicks);
        domainSeed = (owner * 0x9E3779B97F4A7C15L) ^ 0x20260480L;

        var mc = Minecraft.getInstance();
        boundLevel = mc.level;
        if (mc.player != null && Math.abs(mc.player.getY() - at.y) < 12.0) {
            floorY = mc.player.getY();
        } else {
            floorY = at.y;
        }
    }

    /** 心跳刷新：续期、校正锚点，并在客户端与服务端时间轴偏差 > 3 刻时重新校准。 */
    public static void refresh(int owner, Vec3 at, double r, int life, long serverElapsedTicks) {
        if (time - closedAt < 60) return;
        if (center == null) {
            open(owner, at, r, life, serverElapsedTicks);
            return;
        }
        ownerId = owner;
        center = at;
        if (r > 0) radius = Math.max(16.0, r);
        end = time + Math.max(20, life);
        if (serverElapsedTicks >= 0) {
            double predicted = elapsedAtSync + (time - syncTick);
            if (Math.abs(predicted - serverElapsedTicks) > 3.0) {
                elapsedAtSync = serverElapsedTicks;
                syncTick = time;
            }
        }
    }

    /** 兼容旧签名心跳。 */
    public static void refresh(int owner, Vec3 at, double r, int life) {
        refresh(owner, at, r, life, -1L);
    }

    public static void close() {
        ownerId = Integer.MIN_VALUE;
        center = null;
        anchor = null;
        radius = 0;
        end = 0;
        closedAt = time;
    }

    public static boolean active() { return anchor != null; }
    public static boolean active(int owner) { return anchor != null && ownerId == owner; }
    public static boolean recentlyClosed() { return time - closedAt < 60; }
    public static Vec3 center() { return anchor; }
    public static double radius() { return radius; }

    /** 当前精确领域已运行刻数（含 partialTick，所有阶段判断的唯一基准）。 */
    public static double elapsedTicks(float partialTick) {
        if (anchor == null) return 0.0;
        return Math.max(0.0, elapsedAtSync + (time - syncTick) + partialTick);
    }

    /** 彩色长条当前速度倍率：0~60 tick 为 1.0，60~96 tick 平滑减至 0.0，96 tick 后为 0.0。 */
    public static double stripeSpeedFactor(double elapsed) {
        if (elapsed <= DECEL_START_TICKS) return 1.0;
        if (elapsed >= BLACK_HOLE_TICKS) return 0.0;
        double u = (elapsed - DECEL_START_TICKS) / DECEL_DURATION_TICKS;
        return Math.pow(1.0 - u, DECEL_POWER);
    }

    /** 彩色长条沿正南（+Z）位移的解析积分（单位：等效全速 tick），保证任意时刻与中途加入零误差同步。 */
    public static double stripeTravelIntegral(double elapsed) {
        if (elapsed <= 0.0) return 0.0;
        if (elapsed <= DECEL_START_TICKS) return elapsed;
        double p1 = DECEL_POWER + 1.0;
        if (elapsed >= BLACK_HOLE_TICKS) {
            return DECEL_START_TICKS + DECEL_DURATION_TICKS / p1;
        }
        double u = (elapsed - DECEL_START_TICKS) / DECEL_DURATION_TICKS;
        return DECEL_START_TICKS + DECEL_DURATION_TICKS * (1.0 - Math.pow(1.0 - u, p1)) / p1;
    }

    public static void tick() {
        time++;
        var mc = Minecraft.getInstance();
        if (mc.level != boundLevel) {
            if (anchor != null) close();
            boundLevel = mc.level;
        }
        if (center == null) return;
        if (DomainWorldRenderer.clashing(ownerId)) return;
        if (time > end) { close(); return; }
        updateAnchor();
        if (ownerId != Integer.MIN_VALUE) {
            Entity owner = mc.level == null ? null : mc.level.getEntity(ownerId);
            if (owner == null || !owner.isAlive()) { close(); return; }
        }
        // 平滑跟踪本地观察者站立地面高度，确保纯黑水波纹地板严密贴合脚底（跳跃时不跟着浮空）
        if (mc.player != null && mc.player.onGround()) {
            double targetY = mc.player.getY();
            double dy = targetY - floorY;
            if (Math.abs(dy) > 6.0) floorY = targetY;
            else floorY += dy * 0.35;
        }
    }

    private static void updateAnchor() {
        var mc = Minecraft.getInstance();
        Entity owner = ownerId == Integer.MIN_VALUE || mc.level == null ? null : mc.level.getEntity(ownerId);
        if (owner != null && owner.isAlive()) center = owner.position();
        anchor = center;
    }

    // ------------------------------------------------------------ 主渲染入口（AFTER_CUTOUT_BLOCKS）
    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (anchor == null || DomainWorldRenderer.clashing(ownerId)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();

        // 领域外部：保留漆黑结界球轮廓，不干扰外部玩家视野
        if (cam.distanceTo(anchor) > radius * 1.05) {
            renderOutsideBarrier(ps, cam);
            return;
        }

        double elapsed = elapsedTicks(event.getPartialTick());
        float voidTimeSec = (float) (elapsed / 20.0);
        boolean blackHoleStage = elapsed >= BLACK_HOLE_TICKS;
        // 黑洞在长条停下的同一瞬间出现（极短 2 刻过渡防单帧刺眼跳帧，96.0 刻即开始显现）
        float stageBlend = blackHoleStage ? (float) Math.min(1.0, 0.25 + (elapsed - BLACK_HOLE_TICKS) / 3.0) : 0.0f;
        float birthFlash = 0.0f;
        if (blackHoleStage) {
            double since = elapsed - BLACK_HOLE_TICKS;
            if (since < BIRTH_FLASH_TICKS) {
                double f = 1.0 - since / BIRTH_FLASH_TICKS;
                birthFlash = (float) (f * f);
            }
        }

        // 先在未平移的相机视图矩阵上计算 InverseViewProjection（相机在原点、含旋转/bob）
        Matrix4f viewMat = new Matrix4f(ps.last().pose());
        Matrix4f projMat = new Matrix4f(event.getProjectionMatrix());
        Matrix4f invVP = new Matrix4f(projMat).mul(viewMat).invert();

        double activeFloorY = Math.min(floorY, cam.y - 0.18);
        Vec3 playerPos = mc.player != null ? mc.player.getPosition(event.getPartialTick()) : new Vec3(cam.x, activeFloorY, cam.z);
        float playerSpeed = mc.player != null ? (float) mc.player.getDeltaMovement().horizontalDistance() : 0.0f;

        boolean drewShader = invVP.isFinite() && renderSpaceShader(invVP, projMat, cam, activeFloorY, playerPos, playerSpeed, voidTimeSec, stageBlend, birthFlash);
        if (!drewShader) {
            renderFallbackSpace(ps, cam, activeFloorY, voidTimeSec, blackHoleStage, stageBlend);
            // 回退路径没有通过全屏 Quad 刷深度，手工清掉地形深度缓冲
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, false);
        }

        // 开启与减速阶段（0 ~ 96 tick）：渲染飞向世界正南（+Z）的无数彩色长条；停下瞬间（>= 96 tick）彻底消失
        if (!blackHoleStage) {
            renderSouthwardStripes(ps, cam, activeFloorY, elapsed);
        } else {
            // 黑洞与星空阶段（>= 96 tick）：在星空中随机生成、浮现并消散的白色水墨
            renderWhiteInkWashes(ps, cam, activeFloorY, elapsed - BLACK_HOLE_TICKS, stageBlend);
        }
    }

    /** 在无量空处内部时把环境雾色压成纯黑，防止原版天蓝雾气污染纯黑/星空空间与远景实体。 */
    @SubscribeEvent
    public static void fogColor(ViewportEvent.ComputeFogColor event) {
        if (anchor == null || DomainWorldRenderer.clashing(ownerId)) return;
        if (event.getCamera().getPosition().distanceTo(anchor) > radius * 1.05) return;
        event.setRed(0f);
        event.setGreen(0f);
        event.setBlue(0f);
    }

    /** 推远领域内雾面，避免实体在黑色空间中泛白起雾。 */
    @SubscribeEvent
    public static void fogDistance(ViewportEvent.RenderFog event) {
        if (anchor == null || DomainWorldRenderer.clashing(ownerId)) return;
        if (event.getType() != net.minecraft.world.level.material.FogType.NONE) return;
        if (event.getCamera().getPosition().distanceTo(anchor) > radius * 1.05) return;
        event.setNearPlaneDistance(128f);
        event.setFarPlaneDistance(512f);
        event.setCanceled(true);
    }

    // ------------------------------------------------------------ 1. 全屏核心着色器（纯黑水波纹地板 + 纯黑/星空 + 南边白吸积盘黑洞）
    private static boolean renderSpaceShader(Matrix4f invVP, Matrix4f projMat, Vec3 cam, double activeFloorY, Vec3 playerPos,
                                             float playerSpeed, float voidTimeSec, float stageBlend, float birthFlash) {
        ShaderInstance shader = getSpaceShader();
        if (shader == null) return false;
        var mc = Minecraft.getInstance();

        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean mask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int prevDepthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        ShaderInstance prevShader = RenderSystem.getShader();
        float[] prevColor = RenderSystem.getShaderColor().clone();
        int prevTex0 = RenderSystem.getShaderTexture(0);

        try {
            // 绑定高清 360° 无缝星空贴图：禁用 mipmap 彻底消除 atan 经度 0°/360° 竖线接缝
            AbstractTexture starTex = mc.getTextureManager().getTexture(STARFIELD_TEX);
            int texId = starTex.getId();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

            setUniform(shader, "InverseViewProjection", invVP);
            setUniform3(shader, "CamPos", (float) cam.x, (float) cam.y, (float) cam.z);
            setUniform3(shader, "AnchorPos", (float) anchor.x, (float) activeFloorY, (float) anchor.z);
            setUniform3(shader, "PlayerPos", (float) playerPos.x, (float) playerPos.y, (float) playerPos.z);
            setUniform(shader, "VoidTime", voidTimeSec);
            setUniform(shader, "Stage", stageBlend);
            setUniform(shader, "Flash", birthFlash);
            setUniform(shader, "PlayerSpeed", playerSpeed);

            // 计算对应世界距离 98 格的 NDC 深度：
            // 1) 领域内 98 格内的实体/玩家/怪物/粒子全部正常通过深度测试并浮现于空间之上；
            // 2) 高空原版云层（通常距玩家 >120 格）深度落在该值之后，自动被剔除，不会盖住纯黑背景与黑洞。
            Vector4f depthClip = new Vector4f(0f, 0f, -98.0f, 1f).mul(projMat);
            float ndcZ = (depthClip.w > 1e-4f && Float.isFinite(depthClip.z))
                ? Math.max(-0.99f, Math.min(0.99995f, depthClip.z / depthClip.w))
                : 0.9995f;

            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_ALWAYS);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0, texId);

            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            b.vertex(-1f, -1f, ndcZ).endVertex();
            b.vertex(1f, -1f, ndcZ).endVertex();
            b.vertex(1f, 1f, ndcZ).endVertex();
            b.vertex(-1f, 1f, ndcZ).endVertex();
            BufferUploader.drawWithShader(b.end());
            return true;
        } catch (RuntimeException ex) {
            if (!shaderWarned) {
                shaderWarned = true;
                com.mojang.logging.LogUtils.getLogger().warn("[无量空处] 空间着色器绘制异常，退回兼容模式", ex);
            }
            return false;
        } finally {
            RenderSystem.depthFunc(prevDepthFunc);
            RenderSystem.depthMask(mask);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            RenderSystem.setShader(() -> prevShader);
            RenderSystem.setShaderTexture(0, prevTex0);
            RenderSystem.setShaderColor(prevColor[0], prevColor[1], prevColor[2], prevColor[3]);
        }
    }

    // ------------------------------------------------------------ 2. 彩色信息长条（严格朝世界正南 +Z 飞行，3s 减速，停下瞬间消失）
    private static void renderSouthwardStripes(PoseStack ps, Vec3 cam, double activeFloorY, double elapsed) {
        double speedFactor = stripeSpeedFactor(elapsed);
        double travel = stripeTravelIntegral(elapsed);
        // 停下前最后 3 刻略微凝聚提亮，随后第 96 刻戛然而止并彻底消失
        float finalPulse = elapsed > BLACK_HOLE_TICKS - 4.0
            ? (float) (1.0 + 0.30 * (1.0 - (BLACK_HOLE_TICKS - elapsed) / 4.0))
            : 1.0f;
        // 开启瞬间 5 刻迅猛涌出
        float openIn = (float) Math.min(1.0, elapsed / 5.0);
        // 长度随速度动态伸缩（高速时拉出极具冲击力的长光带，减速时自然收短凝实）
        double lenScale = 0.44 + 0.56 * speedFactor;

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        var pose = ps.last().pose();

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        for (int i = 0; i < STRIPE_COUNT; i++) {
            // 沿世界正南（+Z）移动，并在相机周围无缝循环包裹，确保整个视野永远充满长条
            double wx = wrapAround(ST_X[i], cam.x, WRAP_X);
            double wy = activeFloorY + ST_Y[i];
            double headZ = wrapAround(ST_Z[i] + travel * ST_SPEED[i], cam.z, WRAP_Z);
            double curLen = ST_LEN[i] * lenScale;
            double tailZ = headZ - curLen;

            // 相对相机位置：避免贴脸穿模并在包裹边界柔和淡入淡出
            double rx = wx - cam.x;
            double ry = wy - cam.y;
            double midZ = (headZ + tailZ) * 0.5;
            double rz = midZ - cam.z;
            double distSq = rx * rx + ry * ry + rz * rz;
            if (distSq < 25.0) continue; // 距离镜头 5 格内跳过，杜绝贴脸粗块遮挡视线

            double edgeZ = Math.abs(headZ - cam.z) / WRAP_Z;
            double edgeX = Math.abs(rx) / WRAP_X;
            double edgeFade = clamp01((1.0 - edgeZ) * 4.5) * clamp01((1.0 - edgeX) * 4.5);
            double nearFade = clamp01((Math.sqrt(distSq) - 5.0) / 5.0);
            float alpha = (float) (ST_ALPHA[i] * edgeFade * nearFade * openIn);
            if (alpha <= 0.015f) continue;

            // 计算垂直于 +Z 轴和视线方向的 Billboard 展开向量，确保无论朝东/西/南/北看都清晰饱满
            double sideLen = Math.hypot(rx, ry);
            double sx, sy;
            if (sideLen > 1e-4) {
                sx = ry / sideLen;
                sy = -rx / sideLen;
            } else {
                sx = 1.0;
                sy = 0.0;
            }

            int rgb = ST_RGB[i];
            int r = Math.min(255, (int) (((rgb >> 16) & 255) * finalPulse));
            int g = Math.min(255, (int) (((rgb >> 8) & 255) * finalPulse));
            int bl = Math.min(255, (int) ((rgb & 255) * finalPulse));

            double wOuter = ST_WIDTH[i] * 1.95;
            double wCore = ST_WIDTH[i] * 0.56;
            int aOuter = Math.min(255, (int) (alpha * 118f));
            int aCore = Math.min(255, (int) (alpha * 250f));
            double tipZ = headZ + curLen * 0.06;

            // 外层霓虹彩晕（主体尾端 0 -> 前端亮，前端 6% 收锋柔化）
            float ox = (float) (sx * wOuter), oy = (float) (sy * wOuter);
            b.vertex(pose, (float) (wx - ox), (float) (wy - oy), (float) tailZ).color(r, g, bl, 0).endVertex();
            b.vertex(pose, (float) (wx + ox), (float) (wy + oy), (float) tailZ).color(r, g, bl, 0).endVertex();
            b.vertex(pose, (float) (wx + ox), (float) (wy + oy), (float) headZ).color(r, g, bl, aOuter).endVertex();
            b.vertex(pose, (float) (wx - ox), (float) (wy - oy), (float) headZ).color(r, g, bl, aOuter).endVertex();

            // 内层锐利高亮白彩芯（尾渐隐 -> 亮核 -> 极细尖锋）
            float cx = (float) (sx * wCore), cy = (float) (sy * wCore);
            int cr = Math.min(255, (r + 255) >> 1);
            int cg = Math.min(255, (g + 255) >> 1);
            int cb = Math.min(255, (bl + 255) >> 1);
            double coreTailZ = headZ - curLen * 0.76;
            b.vertex(pose, (float) (wx - cx), (float) (wy - cy), (float) coreTailZ).color(cr, cg, cb, 0).endVertex();
            b.vertex(pose, (float) (wx + cx), (float) (wy + cy), (float) coreTailZ).color(cr, cg, cb, 0).endVertex();
            b.vertex(pose, (float) (wx + cx), (float) (wy + cy), (float) headZ).color(cr, cg, cb, aCore).endVertex();
            b.vertex(pose, (float) (wx - cx), (float) (wy - cy), (float) headZ).color(cr, cg, cb, aCore).endVertex();
            b.vertex(pose, (float) (wx - cx), (float) (wy - cy), (float) headZ).color(cr, cg, cb, aCore).endVertex();
            b.vertex(pose, (float) (wx + cx), (float) (wy + cy), (float) headZ).color(cr, cg, cb, aCore).endVertex();
            b.vertex(pose, (float) (wx + cx * 0.2f), (float) (wy + cy * 0.2f), (float) tipZ).color(255, 255, 255, 0).endVertex();
            b.vertex(pose, (float) (wx - cx * 0.2f), (float) (wy - cy * 0.2f), (float) tipZ).color(255, 255, 255, 0).endVertex();
        }

        BufferUploader.drawWithShader(b.end());

        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        ps.popPose();
    }

    // ------------------------------------------------------------ 3. 随机生成、出现后消失的白色水墨（星空背景阶段持续）
    private static void renderWhiteInkWashes(PoseStack ps, Vec3 cam, double activeFloorY, double sinceHoleTicks, float stageBlend) {
        if (sinceHoleTicks < 0.0 || stageBlend <= 0.01f) return;
        double sinceSec = sinceHoleTicks / 20.0;

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        var pose = ps.last().pose();

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, WHITE_INK_TEX);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

        // 正南黑洞方向，水墨自动避让其核心视界与吸积盘正中，起衬托之效
        double holeLen = Math.hypot(0.24, 1.0);
        double holeY = 0.24 / holeLen;
        double holeZ = 1.0 / holeLen;

        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);

        for (int i = 0; i < INK_SLOTS; i++) {
            double period = 3.4 + hash01(domainSeed, i, 1L) * 3.4; // 每片水墨存活 3.4 ~ 6.8 秒
            double offset = hash01(domainSeed, i, 2L) * period;
            // 错峰涌现：前 1.2 秒内首批水墨逐批浮现，之后持续随机生灭循环
            double tLocal = sinceSec + offset;
            long cycle = (long) Math.floor(tLocal / period);
            double life = (tLocal / period) - cycle; // 0..1

            // 出现（快速挥毫晕开）-> 停留微飘 -> 渐隐消散
            double fadeIn = smoothstep(0.0, 0.16, life);
            double fadeOut = 1.0 - smoothstep(0.54, 1.0, life);
            double entryGate = smoothstep(0.0, 0.55, sinceSec);
            float alpha = (float) (fadeIn * fadeOut * entryGate * stageBlend * (0.72 + 0.26 * hash01(domainSeed, i, cycle * 7 + 3)));
            if (alpha <= 0.012f) continue;

            // 确定性随机方位（全天空 360°，全部位于纯黑地板之上）
            double az = hash01(domainSeed, i, cycle * 7 + 11) * Math.PI * 2.0;
            double el = Math.toRadians(7.0 + Math.pow(hash01(domainSeed, i, cycle * 7 + 17), 0.85) * 66.0);
            double dirX = Math.cos(el) * Math.cos(az);
            double dirY = Math.sin(el);
            double dirZ = Math.cos(el) * Math.sin(az);

            // 若正好落在正南黑洞核心锥内，沿水平方位偏转开来，不遮挡黑洞主体与白色吸积盘
            double dotHole = dirY * holeY + dirZ * holeZ;
            if (dotHole > 0.82) {
                az += (hash01(domainSeed, i, cycle * 7 + 23) > 0.5 ? 1.0 : -1.0) * 0.82;
                dirX = Math.cos(el) * Math.cos(az);
                dirZ = Math.cos(el) * Math.sin(az);
            }

            // 缓慢飘移，像悬在宇宙中的水墨云烟
            double driftAz = (hash01(domainSeed, i, cycle * 7 + 29) - 0.5) * 0.12 * life;
            double ca = Math.cos(driftAz), sa = Math.sin(driftAz);
            double dx = dirX * ca - dirZ * sa;
            double dz = dirX * sa + dirZ * ca;
            double dy = dirY;

            double dist = 42.0 + hash01(domainSeed, i, cycle * 7 + 37) * 42.0;
            double px = cam.x + dx * dist;
            double py = Math.max(activeFloorY + 3.0, cam.y + dy * dist);
            double pz = cam.z + dz * dist;

            // 构建面向相机的切面正交基 + 随机自转与舒展缩放
            double nLen = Math.sqrt((px - cam.x) * (px - cam.x) + (py - cam.y) * (py - cam.y) + (pz - cam.z) * (pz - cam.z));
            double nx = (cam.x - px) / nLen, ny = (cam.y - py) / nLen, nz = (cam.z - pz) / nLen;
            // right = normalize(cross((0,1,0), n))
            double rx = nz, ry = 0.0, rz = -nx;
            double rLen = Math.hypot(rx, rz);
            if (rLen < 1e-4) { rx = 1.0; rz = 0.0; } else { rx /= rLen; rz /= rLen; }
            double ux = ny * rz - nz * ry;
            double uy = nz * rx - nx * rz;
            double uz = nx * ry - ny * rx;

            double rot = hash01(domainSeed, i, cycle * 7 + 41) * Math.PI * 2.0 + (hash01(domainSeed, i, cycle * 7 + 43) - 0.5) * 0.35 * life;
            double cr = Math.cos(rot), sr = Math.sin(rot);
            double ax = rx * cr + ux * sr, ay = ry * cr + uy * sr, azv = rz * cr + uz * sr;
            double bx = -rx * sr + ux * cr, by = -ry * sr + uy * cr, bzv = -rz * sr + uz * cr;

            double baseSize = (7.5 + hash01(domainSeed, i, cycle * 7 + 53) * 14.5) * (dist / 58.0);
            // 随生命进程自然晕染放大（0.76 -> 1.12）
            double half = baseSize * (0.76 + 0.36 * Math.sqrt(life));

            int cell = (int) (Math.floor(hash01(domainSeed, i, cycle * 7 + 59) * 4.0)) & 3;
            boolean flipU = hash01(domainSeed, i, cycle * 7 + 61) > 0.5;
            float u0 = (cell & 1) * 0.5f + 0.01f;
            float u1 = u0 + 0.48f;
            float v0 = ((cell >> 1) & 1) * 0.5f + 0.01f;
            float v1 = v0 + 0.48f;
            if (flipU) { float tmp = u0; u0 = u1; u1 = tmp; }

            // 笔触型水墨（格 0/2）适度拉宽，更显飞白挥洒气韵
            double aspectX = (cell == 0 || cell == 2) ? 1.35 : 1.0;
            int ia = Math.min(255, Math.max(0, (int) (alpha * 255f)));
            double axH = ax * half * aspectX, ayH = ay * half * aspectX, azH = azv * half * aspectX;
            double bxH = bx * half, byH = by * half, bzH = bzv * half;

            b.vertex(pose, (float) (px - axH - bxH), (float) (py - ayH - byH), (float) (pz - azH - bzH)).uv(u0, v1).color(255, 255, 255, ia).endVertex();
            b.vertex(pose, (float) (px + axH - bxH), (float) (py + ayH - byH), (float) (pz + azH - bzH)).uv(u1, v1).color(255, 255, 255, ia).endVertex();
            b.vertex(pose, (float) (px + axH + bxH), (float) (py + ayH + byH), (float) (pz + azH + bzH)).uv(u1, v0).color(255, 255, 255, ia).endVertex();
            b.vertex(pose, (float) (px - axH + bxH), (float) (py - ayH + byH), (float) (pz - azH + bzH)).uv(u0, v0).color(255, 255, 255, ia).endVertex();
        }

        BufferUploader.drawWithShader(b.end());

        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        ps.popPose();
    }

    // ------------------------------------------------------------ 4. 着色器不可用时的安全兼容回退（纯黑底 + 星空球 + 简易波纹环 + 南边白环黑洞）
    private static void renderFallbackSpace(PoseStack ps, Vec3 cam, double activeFloorY, float voidTimeSec,
                                            boolean blackHoleStage, float stageBlend) {
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        var pose = ps.last().pose();

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // 纯黑全空间底
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        drawSkyBoxSolid(b, pose, cam, 90f, 0xFF000000);
        BufferUploader.drawWithShader(b.end());

        // 星空阶段：球面星空图 + 正南黑洞与白色吸积盘
        if (blackHoleStage && stageBlend > 0.01f) {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, STARFIELD_TEX);
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            int skyA = Math.min(255, (int) (stageBlend * 255f));
            int lonSeg = 48, latSeg = 20;
            double rSky = 85.0;
            for (int y = 0; y < latSeg / 2; y++) { // 上半球（地板之上）
                double v0 = y / (double) latSeg, v1 = (y + 1) / (double) latSeg;
                double lat0 = (0.5 - v0) * Math.PI, lat1 = (0.5 - v1) * Math.PI;
                for (int x = 0; x < lonSeg; x++) {
                    double u0 = x / (double) lonSeg, u1 = (x + 1) / (double) lonSeg;
                    double lon0 = (u0 - 0.5) * Math.PI * 2.0, lon1 = (u1 - 0.5) * Math.PI * 2.0;
                    putSphereVert(b, pose, cam, rSky, lon0, lat0, (float) u0, (float) v0, skyA);
                    putSphereVert(b, pose, cam, rSky, lon1, lat0, (float) u1, (float) v0, skyA);
                    putSphereVert(b, pose, cam, rSky, lon1, lat1, (float) u1, (float) v1, skyA);
                    putSphereVert(b, pose, cam, rSky, lon0, lat1, (float) u0, (float) v1, skyA);
                }
            }
            BufferUploader.drawWithShader(b.end());

            // 简易正南黑洞 + 白色吸积盘
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            Vec3 holeCenter = cam.add(0, 14.5, 60.0);
            drawFallbackBlackHole(b, pose, holeCenter, 6.2, voidTimeSec);
            BufferUploader.drawWithShader(b.end());
        }

        // 简易纯黑地板与水波纹圈
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        double fx = cam.x, fz = cam.z, fy = activeFloorY;
        quadColor(b, pose, new Vec3(fx - 95, fy, fz - 95), new Vec3(fx + 95, fy, fz - 95),
            new Vec3(fx + 95, fy, fz + 95), new Vec3(fx - 95, fy, fz + 95), 0xFF010103);
        for (int k = 0; k < 5; k++) {
            double age = (voidTimeSec * 0.45 + k * 0.2) % 1.0;
            double rad = 1.0 + age * 22.0;
            int a = (int) ((1.0 - age) * 110);
            int col = (a << 24) | 0xB8D0F0;
            drawFloorRing(b, pose, cam.x, fy + 0.02, cam.z, rad, rad + 0.14, col, 48);
        }
        BufferUploader.drawWithShader(b.end());

        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        ps.popPose();
    }

    // ------------------------------------------------------------ 5. 领域外结界球轮廓
    private static void renderOutsideBarrier(PoseStack ps, Vec3 cam) {
        double d = cam.distanceTo(anchor);
        if (d <= radius * 1.0001) return;
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        var pose = ps.last().pose();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();

        Vec3 n = anchor.subtract(cam).normalize();
        Vec3 at = cam.add(n.scale(d - radius * radius / d));
        double sr = Math.max(0.5, radius * Math.sqrt(Math.max(0.0, 1.0 - (radius * radius) / (d * d))));
        Vec3 sv = n.cross(new Vec3(0, 1, 0));
        if (sv.lengthSqr() < 1e-6) sv = new Vec3(1, 0, 0);
        sv = sv.normalize();
        Vec3 uv = n.cross(sv).normalize();

        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int seg = 64;
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2.0 / seg, a1 = (i + 1) * Math.PI * 2.0 / seg;
            Vec3 p0 = at.add(sv.scale(Math.cos(a0) * sr)).add(uv.scale(Math.sin(a0) * sr));
            Vec3 p1 = at.add(sv.scale(Math.cos(a1) * sr)).add(uv.scale(Math.sin(a1) * sr));
            quadColor(b, pose, at, p0, p1, at, 0xF2000000);
            Vec3 q0 = at.add(sv.scale(Math.cos(a0) * sr * 1.02)).add(uv.scale(Math.sin(a0) * sr * 1.02));
            Vec3 q1 = at.add(sv.scale(Math.cos(a1) * sr * 1.02)).add(uv.scale(Math.sin(a1) * sr * 1.02));
            quadColor(b, pose, p0, p1, q1, q0, 0x77DCE8FF);
        }
        BufferUploader.drawWithShader(b.end());

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        ps.popPose();
    }

    // ------------------------------------------------------------ 工具方法
    private static double wrapAround(double value, double centerCoord, double halfExtent) {
        double span = halfExtent * 2.0;
        double d = value - centerCoord;
        d = d - Math.floor((d + halfExtent) / span) * span;
        return centerCoord + d;
    }

    private static double clamp01(double v) {
        return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
    }

    private static double smoothstep(double e0, double e1, double x) {
        double t = clamp01((x - e0) / (e1 - e0));
        return t * t * (3.0 - 2.0 * t);
    }

    private static double hash01(long seed, int a, long b) {
        long h = seed ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xBF58476D1CE4E5B9L);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h = h ^ (h >>> 31);
        return ((h >>> 11) & 0x1FFFFFFFFFFFFFL) / (double) (1L << 53);
    }

    private static void setUniform(ShaderInstance s, String name, float v) {
        var u = s.getUniform(name);
        if (u != null) u.set(v);
    }

    private static void setUniform(ShaderInstance s, String name, Matrix4f m) {
        var u = s.getUniform(name);
        if (u != null) u.set(m);
    }

    private static void setUniform3(ShaderInstance s, String name, float x, float y, float z) {
        var u = s.getUniform(name);
        if (u != null) u.set(x, y, z);
    }

    private static void putSphereVert(BufferBuilder b, Matrix4f pose, Vec3 cam, double r,
                                      double lon, double lat, float u, float v, int alpha) {
        double c = Math.cos(lat);
        float x = (float) (cam.x + r * c * Math.cos(lon));
        float y = (float) (cam.y + r * Math.sin(lat));
        float z = (float) (cam.z + r * c * Math.sin(lon));
        b.vertex(pose, x, y, z).uv(u, v).color(255, 255, 255, alpha).endVertex();
    }

    private static void drawSkyBoxSolid(BufferBuilder b, Matrix4f pose, Vec3 c, float s, int color) {
        Vec3 p000 = c.add(-s, -s, -s), p100 = c.add(s, -s, -s), p110 = c.add(s, s, -s), p010 = c.add(-s, s, -s);
        Vec3 p001 = c.add(-s, -s, s), p101 = c.add(s, -s, s), p111 = c.add(s, s, s), p011 = c.add(-s, s, s);
        quadColor(b, pose, p000, p100, p110, p010, color);
        quadColor(b, pose, p101, p001, p011, p111, color);
        quadColor(b, pose, p001, p000, p010, p011, color);
        quadColor(b, pose, p100, p101, p111, p110, color);
        quadColor(b, pose, p010, p110, p111, p011, color);
        quadColor(b, pose, p001, p101, p100, p000, color);
    }

    private static void drawFloorRing(BufferBuilder b, Matrix4f pose, double cx, double y, double cz,
                                      double r0, double r1, int color, int seg) {
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2.0 / seg, a1 = (i + 1) * Math.PI * 2.0 / seg;
            quadColor(b, pose,
                new Vec3(cx + Math.cos(a0) * r0, y, cz + Math.sin(a0) * r0),
                new Vec3(cx + Math.cos(a1) * r0, y, cz + Math.sin(a1) * r0),
                new Vec3(cx + Math.cos(a1) * r1, y, cz + Math.sin(a1) * r1),
                new Vec3(cx + Math.cos(a0) * r1, y, cz + Math.sin(a0) * r1), color);
        }
    }

    private static void drawFallbackBlackHole(BufferBuilder b, Matrix4f pose, Vec3 c, double r, float timeSec) {
        Vec3 sv = new Vec3(1, 0, 0), uv = new Vec3(0, 1, 0);
        int seg = 64;
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2.0 / seg, a1 = (i + 1) * Math.PI * 2.0 / seg;
            Vec3 p0 = c.add(sv.scale(Math.cos(a0) * r)).add(uv.scale(Math.sin(a0) * r));
            Vec3 p1 = c.add(sv.scale(Math.cos(a1) * r)).add(uv.scale(Math.sin(a1) * r));
            quadColor(b, pose, c, p0, p1, c, 0xFF000000);
            Vec3 q0 = c.add(sv.scale(Math.cos(a0) * r * 1.10)).add(uv.scale(Math.sin(a0) * r * 1.10));
            Vec3 q1 = c.add(sv.scale(Math.cos(a1) * r * 1.10)).add(uv.scale(Math.sin(a1) * r * 1.10));
            quadColor(b, pose, p0, p1, q1, q0, 0xFFFFFFFF);
            // 倾斜白色吸积盘
            double d0 = r * 1.35, d1 = r * 3.1;
            Vec3 dp0 = c.add(sv.scale(Math.cos(a0) * d0)).add(uv.scale(Math.sin(a0) * d0 * 0.28));
            Vec3 dp1 = c.add(sv.scale(Math.cos(a1) * d0)).add(uv.scale(Math.sin(a1) * d0 * 0.28));
            Vec3 dq1 = c.add(sv.scale(Math.cos(a1) * d1)).add(uv.scale(Math.sin(a1) * d1 * 0.28));
            Vec3 dq0 = c.add(sv.scale(Math.cos(a0) * d1)).add(uv.scale(Math.sin(a0) * d1 * 0.28));
            quadColor(b, pose, dp0, dp1, dq1, dq0, 0xD8F2F8FF);
        }
    }

    private static void quadColor(BufferBuilder b, Matrix4f pose, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, int argb) {
        int a = (argb >>> 24) & 255, r = (argb >> 16) & 255, g = (argb >> 8) & 255, bl = argb & 255;
        b.vertex(pose, (float) p0.x, (float) p0.y, (float) p0.z).color(r, g, bl, a).endVertex();
        b.vertex(pose, (float) p1.x, (float) p1.y, (float) p1.z).color(r, g, bl, a).endVertex();
        b.vertex(pose, (float) p2.x, (float) p2.y, (float) p2.z).color(r, g, bl, a).endVertex();
        b.vertex(pose, (float) p3.x, (float) p3.y, (float) p3.z).color(r, g, bl, a).endVertex();
    }

    private GojoVoidClient() {}
}
