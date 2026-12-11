package cn.blockforge.generated.nnnnr1201forge2;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** 魔虚罗系的**客户端表现**与网络信号编号（C/S 严格分离：本类不直接引用任何客户端渲染类）。
 *
 *  <p>旧号段 {@code 213..218} 维持法轮同步信号兼容；新增战斗与适应表现号段 {@code 860..871}，
 *  由客户端 {@link MahoragaCombatVisuals} 承接立体几何渲染、粒子、音效与近距震屏。</p> */
public final class MahoragaVisuals {
    /** 服务端 → 客户端：法轮转了一格。 */
    public static final int WHEEL_ROTATE = 213;
    /** 服务端 → 客户端：出场兼容号。 */
    public static final int EMERGE = 214;
    /** 客户端本地：头顶法轮转动的光环。 */
    public static final int SPIN = 215;
    /** 客户端本地：法轮闪光结束。 */
    public static final int SPIN_END = 216;
    /** 服务端 → 客户端：法轮心跳（谁戴着法轮）。 */
    public static final int WHEEL_BEAT = 217;
    /** 服务端 → 客户端：法轮收起。 */
    public static final int WHEEL_END = 218;
    /** 旧法轮信号区间。 */
    public static final int FIRST = WHEEL_ROTATE, LAST = WHEEL_END;

    // ---- 战斗与适应立体特效号段（880..891，不与任何已有系统冲突） ----
    /** 退魔剑挥砍弧光（seed: 0=竖劈 1=横扫 2=左爪黑金 3=反手斜劈）。 */
    public static final int FX_SLASH_ARC = 880;
    /** 迅捷突刺穿风金锥。 */
    public static final int FX_THRUST_CONE = 881;
    /** 震地重砸 / 飞跃落地双层冲击波。 */
    public static final int FX_SLAM_WAVE = 882;
    /** 退魔·正能量剑气飞行弧刃（p=起点, q=终点, size=宽度, seed=倾角）。 */
    public static final int FX_SWORD_WAVE = 883;
    /** 法轮·适应震荡波（金黑双环 + 八道辐条光柱）。 */
    public static final int FX_WHEEL_PULSE = 884;
    /** 适应·断界裂斩蓄力预警（空间坍缩金环）。 */
    public static final int FX_WORLD_CHARGE = 885;
    /** 适应·断界裂斩贯穿白金空间裂隙（p=起点, q=终点）。 */
    public static final int FX_WORLD_SLASH = 886;
    /** 八握·突进连斩影步拖尾（p=起点, q=终点）。 */
    public static final int FX_RUSH_TRAIL = 887;
    /** 完全适应免疫弹反金纹盾（seed: 0=免疫弹反 1=不完全显现反震）。 */
    public static final int FX_REPEL_SHIELD = 888;
    /** 法轮转格 / 进化阶段突破金光脉冲。 */
    public static final int FX_ADAPT_SURGE = 889;
    /** 攻击适应满层：真伤禁疗斩光。 */
    public static final int FX_TRUE_STRIKE = 890;
    /** 神将飞跃起跳破地环与气流。 */
    public static final int FX_LEAP_TAKEOFF = 891;
    /** 不完全显现开启：脚下八芒黑金十影法阵与升腾星屑。 */
    public static final int FX_PARTIAL_OPEN = 892;
    /** 炫酷适应与演化 HUD 横幅信号（含解锁技能提示）。 */
    public static final int FX_ADAPT_BANNER = 893;
    /** 新战斗特效号段区间。 */
    public static final int COMBAT_FIRST = FX_SLASH_ARC, COMBAT_LAST = FX_ADAPT_BANNER;

    public static boolean handles(int kind) {
        return (kind >= FIRST && kind <= LAST) || (kind >= COMBAT_FIRST && kind <= COMBAT_LAST);
    }

    /** 仅在客户端由 {@link Client#receive} 调用。 */
    public static void receive(Network.Effect e) {
        if (e.kind() >= COMBAT_FIRST && e.kind() <= COMBAT_LAST) {
            MahoragaCombatVisuals.receive(e);
            return;
        }
        switch (e.kind()) {
            case WHEEL_BEAT -> MahoragaWheelClient.beat(e);
            case WHEEL_END -> MahoragaWheelClient.stop(e.owner());
            case WHEEL_ROTATE -> MahoragaWheelClient.rotate(e);
            case SPIN -> MahoragaWheelClient.spin(e.owner());
            default -> {}
        }
    }

    /** 服务端发送战斗/适应特效的统一入口（零客户端依赖）。 */
    public static void send(ServerLevel level, int kind, int ownerId, Vec3 p, Vec3 q, float size, int life, long seed) {
        if (level == null || p == null) return;
        Network.send(level, new Network.Effect(kind, ownerId, p, q == null ? Vec3.ZERO : q, size, life, seed));
    }

    /** 服务端：法轮适应/免疫/真伤触发时的表现广播。 */
    public static void adaptAt(ServerLevel level, int ownerId, Vec3 at, float radius, boolean shockwave) {
        send(level, FX_REPEL_SHIELD, ownerId, at, Vec3.ZERO, radius, shockwave ? 20 : 14, shockwave ? 1L : 0L);
    }

    /** 服务端：向客户端发送炫酷适应/演化 HUD 横幅信号（零客户端类依赖）。 */
    public static void banner(ServerLevel level, int ownerId, Vec3 at, int mode, int typeIndex, int cells, int left, float size) {
        long packed = (mode & 0xFL)
            | ((typeIndex & 0xFFL) << 4)
            | ((cells & 0xFL) << 12)
            | ((left & 0xFFL) << 16);
        send(level, FX_ADAPT_BANNER, ownerId, at, Vec3.ZERO, size, 1, packed);
    }

    /** 兼容旧签名（无 ServerLevel 时保持空实现避免崩溃）。 */
    public static void adaptAt(Vec3 at, double level) {}

    private MahoragaVisuals() {}
}
