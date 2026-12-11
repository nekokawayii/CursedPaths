package character.shinjuku;

import cn.blockforge.generated.nnnnr1201forge2.BbModel;
import cn.blockforge.generated.nnnnr1201forge2.Client;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.BlendMode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/**
 * 新宿决战客户端演出、HUD 字幕、全屏机场走马灯、宿傩 NPC 法轮（含展延变黑暂停）与领域结界渲染。
 * - 零黑屏遮挡：所有常规台词与配角提示均采用底部/顶部窄卡片，绝不遮挡屏幕中央战斗。
 * - 严格兼容 Oculus / Embeddium 光影（BlendMode 状态完整恢复）。
 * - 严格不在类上使用 @Mod.EventBusSubscriber，由 ClientBootstrap.install() 手动接线。
 */
public final class ShinjukuClient {
    private static final BbModel WHEEL_MODEL = new BbModel("mahoraga_wheel", "mahoraga_wheel");
    private static final BlendMode OPAQUE_BLEND = new BlendMode();
    private static final BlendMode VANILLA_BLEND = new BlendMode(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL14.GL_FUNC_ADD);

    private static String speakerKey = "";
    private static String textKey = "";
    private static int cueTicks = 0;
    private static int cueMaxTicks = 1;
    private static int cueStyle = 0;
    private static int cueArg = 0;

    private static int flashTicks = 0;
    private static int flashMaxTicks = 1;
    private static int flashType = 0; // 1=空间斩白刃细线, 2=无限制茈紫白高光, 4=领域破碎轻震

    // 宿傩 NPC 法轮客户端状态
    private static int wheelEntityId = -1;
    private static boolean wheelVisible = false;
    private static int wheelTurns = 0;
    private static boolean wheelBlack = false;
    private static boolean wheelDropped = false;
    private static int wheelFlashTicks = 0;
    private static float wheelSpinDeg = 0.0f;

    // 决战场况状态
    private static boolean arenaActive = false;
    private static int arenaPhase = 0;
    private static int domainMode = 0; // 0=无, 1=双领域对撞, 2=外强内弱, 3=极大扩张, 4=篮球压缩
    private static Vec3 arenaCenter = Vec3.ZERO;
    private static float arenaRadius = 1.5f;
    private static int tinyDomainSecLeft = 0;

    private ShinjukuClient() {}

    public static void install() {
        ShinjukuPackets.cueReceiver = ShinjukuClient::onCue;
        ShinjukuPackets.wheelReceiver = ShinjukuClient::onWheel;
        ShinjukuPackets.arenaReceiver = ShinjukuClient::onArena;
    }

    private static void onCue(ShinjukuPackets.Cue cue) {
        if (cue.style() == 4) {
            flashType = cue.arg();
            flashTicks = Math.max(1, cue.durationTicks());
            flashMaxTicks = flashTicks;
            if (flashType == 4 || flashType == 2) Client.shake(16);
            else if (flashType == 1) Client.shake(10);
            return;
        }
        speakerKey = cue.speakerKey();
        textKey = cue.textKey();
        cueTicks = Math.max(1, cue.durationTicks());
        cueMaxTicks = cueTicks;
        cueStyle = cue.style();
        cueArg = cue.arg();
    }

    private static void onWheel(ShinjukuPackets.WheelSync w) {
        wheelEntityId = w.sukunaEntityId();
        wheelVisible = w.visible();
        wheelTurns = w.turns();
        wheelBlack = w.blackPaused();
        wheelDropped = w.dropped();
        if (w.flashTicks() > 0) wheelFlashTicks = w.flashTicks();
    }

    private static void onArena(ShinjukuPackets.ArenaSync a) {
        arenaActive = a.active();
        arenaPhase = a.phase();
        domainMode = a.domainMode();
        arenaCenter = new Vec3(a.cx(), a.cy(), a.cz());
        arenaRadius = a.radius();
        tinyDomainSecLeft = a.tinyDomainSecLeft();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        cueTicks = 0;
        flashTicks = 0;
        wheelVisible = false;
        arenaActive = false;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (cueTicks > 0) cueTicks--;
        if (flashTicks > 0) flashTicks--;
        if (wheelFlashTicks > 0) wheelFlashTicks--;
        if (wheelVisible && !wheelBlack && !wheelDropped) {
            wheelSpinDeg = (wheelSpinDeg + 1.5f) % 360.0f;
        }
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        GuiGraphics g = e.getGuiGraphics();
        int w = g.guiWidth();
        int h = g.guiHeight();

        // 1. 阶段 8 全屏机场走马灯字幕（style == 3）：明亮柔和的机场晴空蓝白渐变，不黑屏！
        if (cueTicks > 0 && cueStyle == 3) {
            float progress = 1.0f - (cueTicks / (float) Math.max(1, cueMaxTicks));
            float textAlpha = progress < 0.12f ? progress / 0.12f : (progress > 0.88f ? (1.0f - progress) / 0.12f : 1.0f);
            int a = Math.max(10, Math.min(255, (int) (textAlpha * 255)));
            // 晴空晨曦蓝白背景（绝不让人误以为游戏黑屏）
            g.fillGradient(0, 0, w, h, 0xE6284B7A, 0xE67BA6D4);
            // 顶部与底部电影窄白线装帧
            g.fill(w / 2 - 140, h / 2 - 36, w / 2 + 140, h / 2 - 35, (a << 24) | 0xDDEEFF);
            g.fill(w / 2 - 140, h / 2 + 34, w / 2 + 140, h / 2 + 35, (a << 24) | 0xDDEEFF);
            if (!speakerKey.isEmpty()) {
                g.drawCenteredString(mc.font, Component.translatable(speakerKey), w / 2, h / 2 - 24, (a << 24) | 0xFFEEAA);
            }
            if (!textKey.isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(w / 2.0f, h / 2.0f - 2.0f, 0);
                g.pose().scale(1.3f, 1.3f, 1.0f);
                g.drawCenteredString(mc.font, Component.translatable(textKey), 0, 0, (a << 24) | 0xFFFFFF);
                g.pose().popPose();
            }
            return;
        }

        // 2. 极小领域 03:00 倒计时栏（顶部紧凑条）
        if (arenaActive && domainMode == 4 && tinyDomainSecLeft > 0) {
            int min = tinyDomainSecLeft / 60;
            int sec = tinyDomainSecLeft % 60;
            Component label = Component.translatable("msg.jujutsu_kaisen_cursed_paths.shinjuku.hud.tiny_domain",
                String.format("%02d:%02d", min, sec));
            int bw = mc.font.width(label) + 18;
            g.fill(w / 2 - bw / 2, 8, w / 2 + bw / 2, 24, 0x88101828);
            g.fill(w / 2 - bw / 2, 23, w / 2 + bw / 2, 24, 0xFF44BBFF);
            g.drawCenteredString(mc.font, label, w / 2, 12, 0xFFFFFFFF);
        }

        // 3. 配角 / 直播 / 观战席 / 红绿灯 顶部轻巧画框（style == 2，不遮挡中心视野）
        if (cueTicks > 0 && cueStyle == 2) {
            Component textComp = Component.translatable(textKey);
            int boxW = Math.min(w - 30, Math.max(200, mc.font.width(textComp) + 46));
            int x0 = w / 2 - boxW / 2;
            int y0 = 28;
            int borderColor = switch (cueArg) {
                case 2 -> 0xFFFF4455; // 冥冥 LIVE
                case 4 -> 0xFFFFCC44; // 阴影法轮
                case 5 -> cueTicks < 22 ? 0xFF33EE66 : 0xFFFF3333; // 红绿灯红→绿
                case 6 -> 0xFFFF5566; // 宿傩紧张
                default -> 0xFF55CCFF;
            };
            g.fill(x0, y0, x0 + boxW, y0 + 30, 0x880E1420);
            g.fill(x0, y0, x0 + boxW, y0 + 1, borderColor);
            if (cueArg == 2) {
                g.drawString(mc.font, "● LIVE", x0 + 6, y0 + 5, 0xFFFF4455, true);
            } else if (cueArg == 5) {
                boolean green = cueTicks < 22;
                g.fill(x0 + 8, y0 + 6, x0 + 16, y0 + 14, green ? 0xFF332222 : 0xFFFF3333);
                g.fill(x0 + 20, y0 + 6, x0 + 28, y0 + 14, green ? 0xFF33FF66 : 0xFF113311);
            }
            if (!speakerKey.isEmpty()) {
                g.drawCenteredString(mc.font, Component.translatable(speakerKey), w / 2, y0 + 4, borderColor);
            }
            if (!textKey.isEmpty()) {
                g.drawCenteredString(mc.font, textComp, w / 2, y0 + 17, 0xFFFFFFFF);
            }
        }

        // 4. 台词与关键宣言（style == 0 / 1）：统一放在屏幕底部字幕位，绝不遮挡画面中央！
        if (cueTicks > 0 && (cueStyle == 0 || cueStyle == 1)) {
            int accent = speakerKey.endsWith(".gojo") ? 0xFF55DDFF
                : (speakerKey.endsWith(".sukuna") ? 0xFFFF5566 : 0xFFFFDC78);
            Component line = Component.translatable(textKey);
            float scale = cueStyle == 1 ? 1.25f : 1.0f;
            int textW = (int) (mc.font.width(line) * scale);
            int halfW = Math.min(w / 2 - 12, Math.max(90, textW / 2 + 16));
            int baseY = h - 66;

            g.fill(w / 2 - halfW, baseY - 6, w / 2 + halfW, baseY + 24, 0x780A0E18);
            g.fill(w / 2 - halfW, baseY - 6, w / 2 - halfW + 3, baseY + 24, accent);
            if (!speakerKey.isEmpty()) {
                g.drawCenteredString(mc.font, Component.translatable(speakerKey), w / 2, baseY - 3, accent);
            }
            g.pose().pushPose();
            g.pose().translate(w / 2.0f, baseY + 9.0f, 0);
            g.pose().scale(scale, scale, 1.0f);
            g.drawCenteredString(mc.font, line, 0, 0, 0xFFFFFFFF);
            g.pose().popPose();
        }

        // 5. 非黑屏轻量化视觉冲击（仅保留无限制茈紫白闪光与空间斩细白线，彻底移除一切黑屏遮罩！）
        if (flashTicks > 0) {
            float t = flashTicks / (float) Math.max(1, flashMaxTicks);
            if (flashType == 2) { // 无限制茈紫白高光（半透明快速消散）
                int alpha = (int) (t * 145);
                g.fill(0, 0, w, h, (alpha << 24) | 0xE8D8FF);
            } else if (flashType == 1) { // 空间斩白线一闪（不铺黑底）
                int alpha = (int) (t * 230);
                g.fill(0, h / 2 - 2, w, h / 2 + 2, (alpha << 24) | 0xFFFFFF);
            }
        }
    }

    @SubscribeEvent
    public static void onRenderWorld(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        float time = mc.level.getGameTime() + e.getPartialTick();

        // 1. 宿傩 NPC 头顶法轮渲染（支持展延变黑暂停 + 坠地）
        if (wheelVisible && wheelEntityId >= 0) {
            Entity owner = mc.level.getEntity(wheelEntityId);
            if (owner != null && owner.isAlive() && cam.distanceToSqr(owner.position()) <= 128 * 128) {
                double yOff = wheelDropped ? 0.15 : (owner.getBbHeight() + 0.35 + Math.sin(time * 0.08) * 0.04);
                Vec3 at = owner.position().add(0, yOff, 0);
                float r = wheelBlack ? 0.12f : 1.0f;
                float g = wheelBlack ? 0.10f : 0.86f;
                float b = wheelBlack ? 0.16f : 0.32f;

                ps.pushPose();
                try {
                    ps.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
                    ps.mulPose(Axis.XP.rotationDegrees(-90.0f));
                    ps.mulPose(Axis.ZP.rotationDegrees(wheelSpinDeg + wheelTurns * 45.0f));
                    ps.scale(1.18f, 1.18f, 1.18f);
                    ps.translate(-0.5, -0.5, -0.5);
                    RenderSystem.disableCull();
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthMask(false);
                    MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
                    WHEEL_MODEL.render(ps, buffers, 15728880, "spin", wheelTurns * 0.25f, r, g, b, 0.96f);
                    buffers.endBatch();
                } finally {
                    RenderSystem.depthMask(true);
                    RenderSystem.enableCull();
                    RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
                    ps.popPose();
                }

                if (wheelFlashTicks > 0 && !wheelBlack) {
                    drawSafeRing(ps, cam, at, 1.3f + (1.0f - wheelFlashTicks / 24.0f) * 1.4f, 0.07f, 255, 220, 90, 190);
                }
            }
        }

        // 2. 通透可视的领域结界 3D 环绕效果（零黑屏，兼容 Oculus 光影）
        if (arenaActive && domainMode > 0 && cam.distanceToSqr(arenaCenter) <= 128 * 128) {
            if (domainMode == 1) { // 无量空处 × 伏魔御厨子双领域对撞
                drawSafeRing(ps, cam, arenaCenter.add(0, 0.2, 0), 11.0f, 0.18f, 45, 185, 255, 175);
                drawSafeRing(ps, cam, arenaCenter.add(0, 0.35, 0), 12.5f, 0.18f, 235, 35, 55, 175);
                drawSafeRing(ps, cam, arenaCenter.add(0, 3.2, 0), 10.0f, 0.12f, 45, 185, 255, 120);
            } else if (domainMode == 2) { // 外强内弱
                drawSafeRing(ps, cam, arenaCenter.add(0, 0.25, 0), 11.5f, 0.25f, 160, 235, 255, 210);
                drawSafeRing(ps, cam, arenaCenter.add(0, 2.5, 0), 11.5f, 0.15f, 240, 50, 70, 160);
            } else if (domainMode == 3) { // 极大扩张→准备压缩
                float pulse = 18.0f + (float) Math.sin(time * 0.25f) * 2.0f;
                drawSafeRing(ps, cam, arenaCenter.add(0, 0.3, 0), pulse, 0.28f, 60, 200, 255, 190);
            } else if (domainMode == 4) { // 极限压缩至篮球大小（悬于战场中心上方的浓缩结界球 + 地面激战范围环）
                Vec3 spherePos = arenaCenter.add(0, 3.8, 0);
                drawSafeSphereBands(ps, cam, spherePos, arenaRadius, time);
                drawSafeRing(ps, cam, arenaCenter.add(0, 0.15, 0), 6.5f, 0.10f, 235, 45, 65, 130);
            }
        }
    }

    private static void drawSafeSphereBands(PoseStack ps, Vec3 cam, Vec3 center, float radius, float time) {
        VANILLA_BLEND.apply();
        ps.pushPose();
        try {
            ps.translate(center.x - cam.x, center.y - cam.y, center.z - cam.z);
            ps.mulPose(Axis.YP.rotationDegrees(time * 3.2f));
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

            // 三轴交错光环构成清晰的篮球大小浓缩结界球体
            for (int axis = 0; axis < 3; axis++) {
                ps.pushPose();
                if (axis == 1) ps.mulPose(Axis.XP.rotationDegrees(90.0f));
                else if (axis == 2) ps.mulPose(Axis.ZP.rotationDegrees(90.0f));
                BufferBuilder buf = Tesselator.getInstance().getBuilder();
                buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                var pose = ps.last().pose();
                int segs = 32;
                float w = 0.09f;
                int r = axis == 1 ? 245 : 55;
                int g = axis == 1 ? 55 : 195;
                int b = axis == 1 ? 75 : 255;
                for (int i = 0; i < segs; i++) {
                    double a0 = i * Math.PI * 2.0 / segs;
                    double a1 = (i + 1) * Math.PI * 2.0 / segs;
                    float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
                    float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                    buf.vertex(pose, c0 * (radius - w), 0, s0 * (radius - w)).color(r, g, b, 210).endVertex();
                    buf.vertex(pose, c0 * (radius + w), 0, s0 * (radius + w)).color(r, g, b, 210).endVertex();
                    buf.vertex(pose, c1 * (radius + w), 0, s1 * (radius + w)).color(r, g, b, 210).endVertex();
                    buf.vertex(pose, c1 * (radius - w), 0, s1 * (radius - w)).color(r, g, b, 210).endVertex();
                }
                BufferUploader.drawWithShader(buf.end());
                ps.popPose();
            }
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            OPAQUE_BLEND.apply();
            ps.popPose();
        }
    }

    private static void drawSafeRing(PoseStack ps, Vec3 cam, Vec3 at, float radius, float w, int r, int g, int b, int a) {
        VANILLA_BLEND.apply();
        ps.pushPose();
        try {
            ps.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            BufferBuilder buf = Tesselator.getInstance().getBuilder();
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            var pose = ps.last().pose();
            int segs = 40;
            for (int i = 0; i < segs; i++) {
                double a0 = i * Math.PI * 2.0 / segs;
                double a1 = (i + 1) * Math.PI * 2.0 / segs;
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
                float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                buf.vertex(pose, c0 * (radius - w), 0, s0 * (radius - w)).color(r, g, b, a).endVertex();
                buf.vertex(pose, c0 * (radius + w), 0, s0 * (radius + w)).color(r, g, b, a).endVertex();
                buf.vertex(pose, c1 * (radius + w), 0, s1 * (radius + w)).color(r, g, b, a).endVertex();
                buf.vertex(pose, c1 * (radius - w), 0, s1 * (radius - w)).color(r, g, b, a).endVertex();
            }
            BufferUploader.drawWithShader(buf.end());
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            OPAQUE_BLEND.apply();
            ps.popPose();
        }
    }
}
