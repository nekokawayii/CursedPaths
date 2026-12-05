package character.yuki;

/**
 * 九十九由基 · 星之怒与式神凰轮的客户端特效通道号（850–857，未与任何已有号段冲突）。
 * <p>纯常量类，服务端可安全引用；客户端由 {@link YukiVisuals} 渲染 3D 特效。
 */
public final class YukiFx {
    /** 碎星拳：金色冲拳风锥与压裂环（seed=1 表示撞墙二次震荡）。 */
    public static final int PUNCH = 850;
    /** 凰轮·裂空长鞭：骨白节段 + 琥珀金 130° 弧形长鞭轨迹（seed=0 右→左，seed=1 左→右）。 */
    public static final int WHIP = 851;
    /** 凰轮·陨星踢：高速自转骨白球状凰轮与音爆环（seed=1 表示缠缚联动星震波）。 */
    public static final int KICK_BALL = 852;
    /** 凰轮·重压缠缚：多圈骨白节段蛇环与脚下琥珀金重力沉陷环（seed=目标实体 id，0 表示地面伏击陷阱）。 */
    public static final int BIND_COIL = 853;
    /** 星之怒·假想质量：周身星轨质量光环（size=层数 0~10，seed=1 表示潜行卸重扩散）。 */
    public static final int MASS_AURA = 854;
    /** 星之怒·天崩重轰蓄势：拳锋白金黑边奇点聚缩。 */
    public static final int BREAKER_CHARGE = 855;
    /** 星之怒·天崩重轰爆发：多层金红空间断裂环与前冲裂地冲击波。 */
    public static final int BREAKER_BLAST = 856;
    /** 质量坍缩黑洞：螺旋吸入流与终末内爆冲击环（seed=1 表示终爆；主黑洞透镜由 YukiBlackHole 799 负责）。 */
    public static final int HOLE_PULSE = 857;

    public static final int FIRST = PUNCH;
    public static final int LAST = HOLE_PULSE;

    private YukiFx() {}
}
