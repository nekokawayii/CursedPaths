package character.mainline;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 「击杀清单」进度树的自检（r474 起，r475 改为挂在咒术师分支下）：世界加载完成后在日志里报告实际读到了多少节点。
 *
 * <p>为什么需要它：进度是纯数据文件，加载失败时游戏不会崩，只是**看不到**，
 * 玩家很难判断是"没装上新 jar"还是"JSON 解析失败"。这一行日志能直接区分：
 * <ul>
 *   <li>{@code [击杀清单] 咒术师分支已挂 31 个击杀节点（期望 31），其中常显 1 个} → 数据正常；</li>
 *   <li>数字偏少/为 0 → 有文件没被解析，日志里同时会有 {@code Parsing error loading ...advancements/mainline/kill_...}。</li>
 * </ul>
 */
public final class KillRouteAdvancements {
    private static final String NS = "jujutsu_kaisen_cursed_paths";
    private static final int EXPECTED = 26;   // 十影→伏黑惠、寄生体/佛母→即身佛、删傀儡/分身/死灭夏油后的节点数

    @SubscribeEvent public static void started(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        if (server == null) return;
        int nodes = 0, visible = 0;
        for (var advancement : server.getAdvancements().getAllAdvancements()) {
            var id = advancement.getId();
            if (!NS.equals(id.getNamespace()) || !id.getPath().startsWith("mainline/kill_")) continue;
            nodes++;
            var display = advancement.getDisplay();
            if (display != null && !display.isHidden()) visible++;
        }
        LogUtils.getLogger().info("[击杀清单] 咒术师分支已挂 {} 个击杀节点（期望 {}），其中常显 {} 个（逐级显示：应为 1）",
            nodes, EXPECTED, visible);
    }

    private KillRouteAdvancements() {}
}
