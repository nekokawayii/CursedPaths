package character.mainline;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * L 键：共同主线成就面板（红框黑底）。
 *
 * <p>r471 起拆成两页（顶部两个标签，点击切换）：
 * <ul>
 *   <li><b>成就</b>：原来的 7 个主成就 + 咒力总量训练 10 级，逻辑与外观保持原样；</li>
 *   <li><b>击败路线</b>：按 MPI 从弱到强排列「可独立刷出的实体」（不含咒灵与非攻击实体）。
 *       这一页<b>不参与任何解锁判定</b>：任意节点都能直接点开预览，不需要先解锁上一级。</li>
 * </ul>
 */
public final class MainlineScreen extends Screen {
    private static final int ROW = 34, CELL_W = 34, CELL_H = 18, PER_ROW = 5;
    /** 击败路线页：每行最多 8 个、最多 5 行；窄屏按可用宽度自动减列，页内可滚轮翻行。 */
    private static final int ROUTE_COLS = 8, ROUTE_ROWS = 5, ROUTE_GAP = 4;

    /** 当前盒宽能放下几列（最少 2 列），保证窄分辨率下不会画出框外。 */
    private int cols(int boxWidth) {
        return Math.max(2, Math.min(ROUTE_COLS, (boxWidth - 24) / (CELL_W + ROUTE_GAP)));
    }
    private static int page, routeRow, selected = -1;

    public MainlineScreen() { super(Component.literal("共同主线")); }

    private static final String TAB0 = "成就", TAB1 = "击败路线";

    private int[] layout() {
        int boxWidth = Math.min(430, width - 40);
        int mainH = 34 + Mainline.TRAIN_FIRST * ROW + 20
            + ((Mainline.TRAIN_COUNT + PER_ROW - 1) / PER_ROW) * (CELL_H + 6) + 16;
        int routeH = 34 + 16 + ROUTE_ROWS * (CELL_H + 4) + 40;
        int h = page == 0 ? mainH : Math.min(mainH, routeH);
        int x = (width - boxWidth) / 2, y = Math.max(2, (height - h) / 2);
        return new int[]{x, y, boxWidth, h};
    }

    /** 两个页签的左边界与宽度（命中判定与绘制共用，避免对不上）。 */
    private int[] tabs(Font font, int x) {
        int w0 = font.width(TAB0), w1 = font.width(TAB1);
        return new int[]{x, w0, x + w0 + 14, w1};
    }

    private void box(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xE6000000);
        int red = 0xFFFF3B3B;
        g.fill(x, y, x + w, y + 1, red);
        g.fill(x, y + h - 1, x + w, y + h, red);
        g.fill(x, y, x + 1, y + h, red);
        g.fill(x + w - 1, y, x + w, y + h, red);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        Font font = Minecraft.getInstance().font;
        int[] L = layout();
        int x = L[0], y = L[1], boxWidth = L[2], boxHeight = L[3];
        box(g, x, y, boxWidth, boxHeight);
        // ---- 顶部页签 ----
        int[] T = tabs(font, x + 10);
        boolean on0 = page == 0, on1 = page == 1;
        g.drawString(font, TAB0, T[0], y + 8, on0 ? 0xFFFFD700 : 0xFF8A8A8A, false);
        g.drawString(font, TAB1, T[2], y + 8, on1 ? 0xFFFFD700 : 0xFF8A8A8A, false);
        if (on0) g.fill(T[0], y + 17, T[0] + T[1], y + 18, 0xFFFFD700);
        else g.fill(T[2], y + 17, T[2] + T[3], y + 18, 0xFFFFD700);
        String hint = "L 关闭";
        g.drawString(font, hint, x + boxWidth - 10 - font.width(hint), y + 8, 0xFFFF8080, false);
        if (page == 0) renderAchievements(g, font, x, y, boxWidth);
        else renderRoute(g, font, x, y, boxWidth, boxHeight, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partial);
    }

    private void renderAchievements(GuiGraphics g, Font font, int x, int y, int boxWidth) {
        int rows = Mainline.TRAIN_FIRST;
        for (int i = 0; i < rows; i++) {
            boolean done = MainlineState.unlocked(i);
            int rowY = y + 26 + i * ROW;
            g.drawString(font, (done ? "✔ " : "✖ ") + Mainline.NAMES[i], x + 12, rowY, done ? 0xFFFFD700 : 0xFFB0B0B0, false);
            g.drawString(font, Mainline.REQUIREMENTS[i], x + 12, rowY + 11, 0xFF9A9A9A, false);
            String progress = i == Mainline.SIMPLE ? MainlineState.simple + " / 15"
                : i == Mainline.DOMAIN ? MainlineState.domain + " / 10" : "";
            if (!progress.isEmpty())
                g.drawString(font, progress, x + boxWidth - 12 - font.width(progress), rowY + 11, 0xFFCFCFCF, false);
        }
        int gy = y + 26 + rows * ROW + 12;
        g.fill(x + 10, gy - 6, x + boxWidth - 10, gy - 5, 0xFF7A2A2A);
        g.drawString(font, "咒力总量训练（累计击杀咒灵 " + MainlineState.kills + "）", x + 12, gy, 0xFFFFC98A, false);
        int doneCount = 0;
        for (int n = 1; n <= Mainline.TRAIN_COUNT; n++)
            if (MainlineState.unlocked(Mainline.TRAIN_FIRST + n - 1)) doneCount = n;
        String next = doneCount >= Mainline.TRAIN_COUNT ? "已全部完成"
            : "下一级 " + Mainline.TRAIN_KILLS_PER * (doneCount + 1) + " 只 → 上限 +" + Mainline.TRAIN_ENERGY_PER * (doneCount + 1);
        g.drawString(font, next, x + boxWidth - 12 - font.width(next), gy, 0xFFCFCFCF, false);
        int cellTop = gy + 14;
        for (int n = 1; n <= Mainline.TRAIN_COUNT; n++) {
            int col = (n - 1) % PER_ROW, line = (n - 1) / PER_ROW;
            int cx = x + 12 + col * (CELL_W + 4), cy = cellTop + line * (CELL_H + 6);
            boolean done = MainlineState.unlocked(Mainline.TRAIN_FIRST + n - 1);
            boolean reachable = n == 1 || MainlineState.unlocked(Mainline.TRAIN_FIRST + n - 2);
            int border = done ? 0xFFFFD700 : reachable ? 0xFF8A5A5A : 0xFF444444;
            g.fill(cx - 1, cy - 1, cx + CELL_W + 1, cy + CELL_H + 1, border);
            g.fill(cx, cy, cx + CELL_W, cy + CELL_H, done ? 0xFF3A2C00 : 0xFF1A1A1A);
            g.drawCenteredString(font, done ? "✔" + n : "" + n, cx + CELL_W / 2, cy + 5,
                done ? 0xFFFFD700 : reachable ? 0xFFE6C9A8 : 0xFF6A6A6A);
        }
    }

    private void renderRoute(GuiGraphics g, Font font, int x, int y, int boxWidth, int boxHeight, int mouseX, int mouseY) {
        int top = y + 26;
        g.drawString(font, "按战力指数 MPI 从弱到强 · 不含咒灵 / 不攻击实体 · 任意节点可直接预览（无需解锁）",
            x + 12, top, 0xFFFFC98A, false);
        int total = DefeatRoute.count();
        int cols = cols(boxWidth);
        int maxRow = Math.max(0, (total + cols - 1) / cols - ROUTE_ROWS);
        routeRow = Math.max(0, Math.min(maxRow, routeRow));
        String pageInfo = (routeRow * cols + 1) + "–" + Math.min(total, (routeRow + ROUTE_ROWS) * cols) + " / " + total;
        if (maxRow > 0) pageInfo += "（滚轮翻页）";
        g.drawString(font, pageInfo, x + boxWidth - 12 - font.width(pageInfo), top, 0xFFCFCFCF, false);
        int gridTop = top + 16, hovered = -1;
        for (int r = 0; r < ROUTE_ROWS; r++) for (int c = 0; c < cols; c++) {
            int index = (routeRow + r) * cols + c;
            if (index >= total) break;
            int cx = x + 12 + c * (CELL_W + ROUTE_GAP), cy = gridTop + r * (CELL_H + 4);
            DefeatRoute.Node node = DefeatRoute.at(index);
            boolean hover = mouseX >= cx && mouseX < cx + CELL_W && mouseY >= cy && mouseY < cy + CELL_H;
            if (hover) hovered = index;
            boolean pick = index == selected;
            int tier = node.mpi() < 4.0 ? 0xFF8FD3C7 : node.mpi() < 5.2 ? 0xFFE6C98A : 0xFFFF8A8A;
            int border = pick ? 0xFFFFD700 : hover ? 0xFFFFFFFF : tier;
            g.fill(cx - 1, cy - 1, cx + CELL_W + 1, cy + CELL_H + 1, border);
            g.fill(cx, cy, cx + CELL_W, cy + CELL_H, pick ? 0xFF3A2C00 : 0xFF141414);
            g.drawCenteredString(font, "" + (index + 1), cx + CELL_W / 2, cy + 5, hover || pick ? 0xFFFFFFFF : tier);
        }
        int detailY = gridTop + ROUTE_ROWS * (CELL_H + 4) + 4;
        int show = hovered >= 0 ? hovered : selected;
        DefeatRoute.Node node = DefeatRoute.at(show);
        if (node == null) {
            g.drawString(font, "把鼠标移到任意编号上即可看数值；点一下可锁定", x + 12, detailY, 0xFF8A8A8A, false);
            return;
        }
        String head = "#" + (show + 1) + " " + node.name() + "   MPI "
            + String.format(java.util.Locale.ROOT, "%.4f", node.mpi());
        g.drawString(font, head, x + 12, detailY, 0xFFFFFFFF, false);
        String stat = "HP " + (long) node.hp() + " · ATK " + (long) node.atk();
        g.drawString(font, stat, x + 12, detailY + 10, 0xFFCFCFCF, false);
        if (node.tip() != null) g.drawString(font, node.tip(), x + 16 + font.width(stat), detailY + 10, 0xFF9A9A9A, false);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (page != 1) return super.mouseScrolled(mouseX, mouseY, delta);
        int cols = cols(layout()[2]);
        int maxRow = Math.max(0, (DefeatRoute.count() + cols - 1) / cols - ROUTE_ROWS);
        routeRow = Math.max(0, Math.min(maxRow, routeRow + (delta > 0 ? -1 : 1)));
        return true;
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);
        Font font = Minecraft.getInstance().font;
        int[] L = layout();
        int x = L[0], y = L[1];
        int[] T = tabs(font, x + 10);
        if (mouseY >= y + 6 && mouseY < y + 20) {
            if (mouseX >= T[0] && mouseX < T[0] + T[1]) { page = 0; return true; }
            if (mouseX >= T[2] && mouseX < T[2] + T[3]) { page = 1; return true; }
        }
        if (page != 1) return super.mouseClicked(mouseX, mouseY, button);
        int cols = cols(L[2]);
        int gridTop = y + 26 + 16;
        for (int r = 0; r < ROUTE_ROWS; r++) for (int c = 0; c < cols; c++) {
            int index = (routeRow + r) * cols + c;
            if (index >= DefeatRoute.count()) break;
            int cx = x + 12 + c * (CELL_W + ROUTE_GAP), cy = gridTop + r * (CELL_H + 4);
            if (mouseX >= cx && mouseX < cx + CELL_W && mouseY >= cy && mouseY < cy + CELL_H) {
                selected = index;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override public boolean isPauseScreen() { return false; }
}
