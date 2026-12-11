package character.megumi;

import cn.blockforge.generated.nnnnr1201forge2.ShadowSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 十种影法术统一特效编号与服务端发包助手（零客户端依赖，专用服务端安全）。
 * 复用现有 {@link ShadowSystem#fx} 160 格广域通道，0..4 严格兼容旧编号，5..13 为重做新增。
 */
public final class MegumiFx {
    public static final int INK_POOL = 0;          // 液态漆黑影渊潭 + 立体影柱（召唤/消散/继承）
    public static final int NUE_LIGHTNING = 1;     // 鵺 · 苍白电紫立体天雷柱与分叉雷网
    public static final int ELEPHANT_WATER = 2;    // 满象 · 立体高压水瀑炮与激浪环
    public static final int TOAD_TONGUE = 3;       // 虾蟇 · 影舌螺旋缠绕与影环定身
    public static final int DEER_SANCTUARY = 4;    // 円鹿 · 翠金正能量反转结界与升腾光柱
    public static final int SHADOW_STEP = 5;       // 伏黑惠 · 潜影瞬袭（起落影潭 + 影遁轨迹 + 放射影刺）
    public static final int DOG_CLAW = 6;          // 玉犬 / 影狩突袭 · 三重弧形黑金立体裂爪
    public static final int SERPENT_ERUPT = 7;     // 大蛇 · 破土冲天影柱与黑紫缠绕锁链
    public static final int ELEPHANT_CRASH = 8;    // 满象 · 万象重压（高空影裂隙坠落 + 震地水瀑巨浪）
    public static final int OX_CHARGE = 9;         // 贯牛 · 猩黑影焰冲击锥与震地波
    public static final int TIGER_REND = 10;       // 虎葬 · 狂暴黑红交叉巨爪与影焰爆裂
    public static final int RABBIT_MIST = 11;      // 脱兔 · 影烟迷雾
    public static final int DOMAIN_GARDEN = 12;    // 领域展开 · 嵌合暗翳庭（无边液态影海 + 暗影脊柱穹顶）
    public static final int MAHORAGA_DESCENT = 13; // 魔虚罗 · 超巨型金黑神柱 + 八握剑法阵降临演出

    public static void send(ServerLevel level, int kind, Vec3 from, Vec3 to, float radius, int ticks) {
        if (level == null || from == null) return;
        ShadowSystem.fx(level, kind, from, to == null ? from : to, radius, ticks);
    }

    private MegumiFx() {}
}
