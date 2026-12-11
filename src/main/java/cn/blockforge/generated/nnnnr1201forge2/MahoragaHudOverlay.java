package cn.blockforge.generated.nnnnr1201forge2;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;

/** 魔虚罗炫酷适应与演化 HUD 横幅（纯客户端，由 {@link ClientBootstrap} 显式注册）。
 *
 *  <p>在屏幕上方偏下展示自绘旋转八握法轮徽记 + 渐隐流光金边 + 适应进度晶块 + 具体解锁技能提示；
 *  演化突破/完全适应/不完全显现反震时叠加极淡屏幕边缘金光脉冲，中心完全透明不遮挡视野。</p> */
public final class MahoragaHudOverlay {
    public static final int MODE_WHEEL_TURN = 0;      // 法轮转格（含 4 格进度）
    public static final int MODE_FULL_ADAPT = 1;      // Boss 完全适应某招式
    public static final int MODE_STAGE_1 = 2;         // 一阶适应演化（解锁 2 招）
    public static final int MODE_STAGE_2 = 3;         // 二阶极致演化（解锁 2 招）
    public static final int MODE_PARTIAL_OPEN = 4;    // 不完全显现开启
    public static final int MODE_PARTIAL_COUNTER = 5; // 不完全显现·法轮反震
    public static final int MODE_OWN_IMMUNE = 6;      // 玩家/友方法轮完全免疫某来源
    public static final int MODE_OWN_TRUE = 7;        // 玩家/友方攻击适应满层（真伤禁疗）

    private static String title = "";
    private static String subtitle = "";
    private static String skillLine = "";
    private static int mode = -1;
    private static int cells = 0; // 0..4（仅 MODE_WHEEL_TURN 显示晶块）
    private static int ticksLeft = 0;
    private static int maxTicks = 1;
    private static int accentRgb = 0xFFD24A;
    private static float edgeFlash = 0.0F;
    private static float wheelAngle = 0.0F;
    private static float wheelBurst = 0.0F;

    /** 由 {@link MahoragaCombatVisuals#receive} 转发 {@link MahoragaVisuals#FX_ADAPT_BANNER}。 */
    public static void receive(Network.Effect e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        // 若是玩家个人事件（不完全显现/个人法轮），仅对本人显示；Boss 事件对 64 格内玩家显示
        long seed = e.seed();
        int m = (int)(seed & 0xFL);
        boolean personal = (m == MODE_PARTIAL_OPEN || m == MODE_PARTIAL_COUNTER || m == MODE_OWN_IMMUNE || m == MODE_OWN_TRUE);
        if (personal) {
            if (e.owner() != mc.player.getId()) return;
        } else {
            if (mc.player.position().distanceToSqr(e.position()) > 64.0D * 64.0D) return;
        }

        int typeIdx = (int)((seed >> 4) & 0xFFL);
        int c = (int)((seed >> 12) & 0xFL);
        int left = (int)((seed >> 16) & 0xFFL);
        String typeName = (typeIdx >= 0 && typeIdx < AttackTypes.SLOTS) ? AttackTypes.name(typeIdx) : "\u672a\u77e5\u62db\u5f0f";

        mode = m;
        cells = Math.max(0, Math.min(4, c));
        skillLine = "";
        wheelBurst = 1.0F;

        switch (m) {
            case MODE_WHEEL_TURN -> {
                title = "\u6cd5\u8f6e\u8f6c\u52a8 \u00b7 " + cells + "/4";
                subtitle = "\u6b63\u5728\u89e3\u6790\u300c" + typeName + "\u300d\u00b7 \u8fd8\u9700 " + left + " \u6b21\u5b8c\u5168\u9002\u5e94";
                accentRgb = 0xFFD452;
                maxTicks = 64;
                edgeFlash = Math.max(edgeFlash, 0.35F);
            }
            case MODE_FULL_ADAPT -> {
                title = "\u5b8c\u5168\u9002\u5e94 \u00b7 \u300c" + typeName + "\u300d";
                subtitle = "\u8be5\u7c7b\u653b\u51fb\u5df2\u5f52\u96f6 \u00b7 \u89e6\u53d1\u91d1\u7eb9\u5f39\u53cd\u4e0e\u518d\u751f";
                accentRgb = 0xFFE678;
                maxTicks = 84;
                edgeFlash = Math.max(edgeFlash, 0.72F);
            }
            case MODE_STAGE_1 -> {
                title = "\u9b54\u865a\u7f57 \u00b7 \u4e00\u9636\u9002\u5e94\u6f14\u5316";
                subtitle = "\u6cd5\u8f6e\u89e3\u6790\u7a81\u7834 \u00b7 \u6218\u6597\u8282\u594f\u4e0e\u79fb\u901f\u63d0\u5347";
                skillLine = "\u9002\u5e94\u4e60\u5f97\uff1a\u300c\u9000\u9b54\u00b7\u6b63\u80fd\u91cf\u5251\u6c14\u300d  \u300c\u6cd5\u8f6e\u00b7\u9002\u5e94\u9707\u8361\u6ce2\u300d";
                accentRgb = 0xFFE266;
                maxTicks = 110;
                edgeFlash = 0.90F;
            }
            case MODE_STAGE_2 -> {
                title = "\u9b54\u865a\u7f57 \u00b7 \u4e8c\u9636\u6781\u81f4\u6f14\u5316";
                subtitle = "\u516b\u63e1\u5251\u795e\u8f89\u5168\u5f00 \u00b7 \u9ad8\u9636\u7a7a\u95f4\u65a9\u51fb\u5c31\u7eea";
                skillLine = "\u9002\u5e94\u4e60\u5f97\uff1a\u300c\u516b\u63e1\u00b7\u8fde\u73af\u65a9\u96e8\u300d  \u300c\u9002\u5e94\u00b7\u65ad\u754c\u88c2\u65a9\u300d";
                accentRgb = 0xFFF4C4;
                maxTicks = 120;
                edgeFlash = 1.0F;
            }
            case MODE_PARTIAL_OPEN -> {
                title = "\u4e0d\u5b8c\u5168\u663e\u73b0 \u00b7 \u9002\u5e94\u4e4b\u8f6e";
                subtitle = "\u4e0e\u5b8c\u5168\u663e\u73b0\u5171\u4eab\u9002\u5e94\u8fdb\u5ea6";
                skillLine = "\u88ab\u52a8\u6fc0\u6d3b\uff1a\u300c\u6cd5\u8f6e\u53cd\u9707\u300d\uff08\u514d\u75ab\u65f6\u9707\u9000\u5468\u8eab\u5e76\u75be\u8d70\uff09";
                accentRgb = 0xE8C2FF;
                maxTicks = 90;
                edgeFlash = 0.65F;
            }
            case MODE_PARTIAL_COUNTER -> {
                title = "\u6cd5\u8f6e\u53cd\u9707 \u00b7 \u65a5\u529b\u5f39\u5f00";
                subtitle = "\u5b8c\u5168\u514d\u75ab\u653b\u51fb \u00b7 \u9707\u9000\u8d34\u8eab\u654c\u4eba\u5e76\u83b7\u5f97\u77ed\u65f6\u75be\u8d70";
                accentRgb = 0xFFE066;
                maxTicks = 56;
                edgeFlash = Math.max(edgeFlash, 0.78F);
            }
            case MODE_OWN_IMMUNE -> {
                int count = Math.max(1, (int)e.size());
                title = "\u6cd5\u8f6e\u5b8c\u5168\u9002\u5e94 \u00b7 \u4f24\u5bb3\u514d\u75ab";
                subtitle = "\u5df2\u89e3\u6790\u8be5\u6765\u6e90 \u00b7 \u5f53\u524d\u5df2\u9002\u5e94 " + count + " \u9879";
                accentRgb = 0xFFD858;
                maxTicks = 74;
                edgeFlash = Math.max(edgeFlash, 0.68F);
            }
            case MODE_OWN_TRUE -> {
                title = "\u6cd5\u8f6e\u653b\u51fb\u9002\u5e94 \u00b7 \u771f\u4f24\u7834\u9632";
                subtitle = "\u5bf9\u8be5\u76ee\u6807\u4f24\u5bb3\u7ffb\u500d\u8f6c\u4e3a\u771f\u4f24 \u00b7 \u9644\u52a0 20 \u79d2\u7981\u7597";
                accentRgb = 0xFFF098;
                maxTicks = 78;
                edgeFlash = Math.max(edgeFlash, 0.68F);
            }
            default -> { return; }
        }
        ticksLeft = maxTicks;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        if (ticksLeft > 0) ticksLeft--;
        if (edgeFlash > 0.01F) edgeFlash *= 0.88F;
        else edgeFlash = 0.0F;
        if (wheelBurst > 0.01F) {
            wheelAngle += 6.5F * wheelBurst;
            wheelBurst *= 0.84F;
        } else {
            wheelBurst = 0.0F;
        }
        wheelAngle = (wheelAngle + 1.15F) % 360.0F;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        ticksLeft = 0;
        edgeFlash = 0.0F;
        wheelBurst = 0.0F;
    }

    @SubscribeEvent
    public static void onRenderOverlay(RenderGuiOverlayEvent.Post e) {
        if (e.getOverlay() != VanillaGuiOverlay.BOSS_EVENT_PROGRESS.type()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.level == null) return;
        GuiGraphics g = e.getGuiGraphics();
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        if (edgeFlash > 0.02F) {
            renderEdgeGlow(g, sw, sh, accentRgb, edgeFlash * 0.34F);
        }
        if (ticksLeft <= 0 || title.isEmpty()) return;

        float elapsed = (maxTicks - ticksLeft) + e.getPartialTick();
        float enter = Math.min(1.0F, elapsed / 7.0F);
        float exit = Math.min(1.0F, (ticksLeft - e.getPartialTick()) / 10.0F);
        float alpha = Math.max(0.0F, Math.min(1.0F, Math.min(enter, exit)));
        if (alpha <= 0.02F) return;

        Font font = mc.font;
        boolean hasSkill = !skillLine.isEmpty();
        boolean hasCells = (mode == MODE_WHEEL_TURN);
        int textW = Math.max(font.width(title), Math.max(font.width(subtitle), hasSkill ? font.width(skillLine) : 0));
        int boxW = Math.max(210, textW + 64);
        int boxH = hasSkill ? 46 : (hasCells ? 42 : 34);
        int cx = sw / 2;
        int slideY = (int)((1.0F - easeOut(enter)) * -14.0F);
        int top = 44 + slideY;
        int left = cx - boxW / 2;

        // 1. 深黑半透明底板 + 上下渐变金色流光线
        int bgAlpha = (int)(178 * alpha);
        g.fill(left, top, left + boxW, top + boxH, (bgAlpha << 24) | 0x0B0A12);
        drawHorizontalGlowLine(g, left, top, boxW, accentRgb, alpha * 0.95F);
        drawHorizontalGlowLine(g, left, top + boxH - 1, boxW, accentRgb, alpha * 0.85F);

        // 2. 左侧矢量自绘旋转八握法轮徽记
        float iconX = left + 22.0F;
        float iconY = top + boxH * 0.5F;
        float iconScale = 1.0F + wheelBurst * 0.25F;
        drawMiniWheel(g.pose(), iconX, iconY, 10.5F * iconScale, wheelAngle + e.getPartialTick() * 1.15F, accentRgb, alpha);

        // 3. 文本内容
        int textX = left + 42;
        int titleCol = ((int)(255 * alpha) << 24) | (accentRgb & 0xFFFFFF);
        int subCol = ((int)(230 * alpha) << 24) | 0xE6E2D8;
        g.drawString(font, title, textX, top + 6, titleCol, true);
        g.drawString(font, subtitle, textX, top + 18, subCol, true);

        if (hasSkill) {
            int skillCol = ((int)(255 * alpha) << 24) | 0xFFF8D6;
            g.drawString(font, skillLine, textX, top + 31, skillCol, true);
        } else if (hasCells) {
            // 4 格金色适应晶块
            int cy = top + 31;
            for (int i = 0; i < 4; i++) {
                int bx = textX + i * 26;
                boolean filled = i < cells;
                int fillCol = filled ? (((int)(255 * alpha) << 24) | 0xFFE066) : (((int)(90 * alpha) << 24) | 0x4A4438);
                g.fill(bx, cy, bx + 20, cy + 5, fillCol);
                if (filled) {
                    g.fill(bx + 1, cy + 1, bx + 19, cy + 2, ((int)(220 * alpha) << 24) | 0xFFFFFF);
                }
            }
        }
    }

    private static float easeOut(float t) {
        float inv = 1.0F - Math.max(0.0F, Math.min(1.0F, t));
        return 1.0F - inv * inv * inv;
    }

    private static void drawHorizontalGlowLine(GuiGraphics g, int x, int y, int w, int rgb, float alpha) {
        int segs = 20;
        int step = Math.max(1, w / segs);
        for (int i = 0; i < segs; i++) {
            float f = (i + 0.5F) / segs;
            float fade = (float)Math.sin(f * Math.PI);
            int a = Math.max(0, Math.min(255, (int)(alpha * fade * 255.0F)));
            int sx = x + i * step;
            int ex = (i == segs - 1) ? x + w : sx + step;
            g.fill(sx, y, ex, y + 1, (a << 24) | (rgb & 0xFFFFFF));
        }
    }

    /** 屏幕四周极柔和边缘金光脉冲（绝不遮挡中心视线）。 */
    private static void renderEdgeGlow(GuiGraphics g, int sw, int sh, int rgb, float alpha) {
        int a = Math.max(0, Math.min(120, (int)(alpha * 255.0F)));
        if (a <= 2) return;
        int col = (a << 24) | (rgb & 0xFFFFFF);
        int edge = 14;
        g.fillGradient(0, 0, sw, edge, col, rgb & 0xFFFFFF);
        g.fillGradient(0, sh - edge, sw, sh, rgb & 0xFFFFFF, col);
        g.fill(0, 0, 3, sh, ((a / 2) << 24) | (rgb & 0xFFFFFF));
        g.fill(sw - 3, 0, sw, sh, ((a / 2) << 24) | (rgb & 0xFFFFFF));
    }

    /** 自绘旋转八握法轮徽记（外圈 + 内圈 + 8 辐条 + 8 颗金珠）。 */
    private static void drawMiniWheel(PoseStack ps, float cx, float cy, float radius, float deg, int rgb, float alpha) {
        int r = (rgb >> 16) & 255, gr = (rgb >> 8) & 255, b = rgb & 255;
        int a = Math.max(0, Math.min(255, (int)(alpha * 255.0F)));
        if (a <= 4) return;
        Matrix4f mat = ps.last().pose();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        // 外环与内环
        draw2DRing(buf, mat, cx, cy, radius * 0.72F, radius * 0.90F, 24, r, gr, b, a);
        draw2DRing(buf, mat, cx, cy, radius * 0.16F, radius * 0.30F, 16, 255, 252, 232, a);

        // 8 根辐条与外端 8 颗金珠
        double baseRad = Math.toRadians(deg);
        for (int i = 0; i < 8; i++) {
            double ang = baseRad + i * Math.PI * 0.25D;
            float cos = (float)Math.cos(ang), sin = (float)Math.sin(ang);
            float px = -sin * 0.85F, py = cos * 0.85F;
            float x0 = cx + cos * radius * 0.24F, y0 = cy + sin * radius * 0.24F;
            float x1 = cx + cos * radius * 1.12F, y1 = cy + sin * radius * 1.12F;
            buf.vertex(mat, x0 - px, y0 - py, 0).color(r, gr, b, a).endVertex();
            buf.vertex(mat, x0 + px, y0 + py, 0).color(r, gr, b, a).endVertex();
            buf.vertex(mat, x1 + px, y1 + py, 0).color(255, 250, 220, a).endVertex();
            buf.vertex(mat, x1 - px, y1 - py, 0).color(255, 250, 220, a).endVertex();

            // 外端金珠（小菱形）
            float bx = cx + cos * radius * 1.16F, by = cy + sin * radius * 1.16F;
            float bs = 1.65F;
            buf.vertex(mat, bx, by - bs, 0).color(255, 255, 235, a).endVertex();
            buf.vertex(mat, bx + bs, by, 0).color(r, gr, b, a).endVertex();
            buf.vertex(mat, bx, by + bs, 0).color(255, 255, 235, a).endVertex();
            buf.vertex(mat, bx - bs, by, 0).color(r, gr, b, a).endVertex();
        }

        BufferUploader.drawWithShader(buf.end());
        RenderSystem.disableBlend();
    }

    private static void draw2DRing(BufferBuilder buf, Matrix4f mat, float cx, float cy, float rIn, float rOut, int segs, int r, int g, int b, int a) {
        for (int i = 0; i < segs; i++) {
            double a0 = i * Math.PI * 2.0 / segs, a1 = (i + 1) * Math.PI * 2.0 / segs;
            float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
            float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
            buf.vertex(mat, cx + c0 * rIn, cy + s0 * rIn, 0).color(r, g, b, a).endVertex();
            buf.vertex(mat, cx + c1 * rIn, cy + s1 * rIn, 0).color(r, g, b, a).endVertex();
            buf.vertex(mat, cx + c1 * rOut, cy + s1 * rOut, 0).color(r, g, b, a).endVertex();
            buf.vertex(mat, cx + c0 * rOut, cy + s0 * rOut, 0).color(r, g, b, a).endVertex();
        }
    }

    private MahoragaHudOverlay() {}
}
