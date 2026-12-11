package character.shinjuku;

/**
 * 新宿决战（宿傩 vs 五条悟，第 223–236 话）核心数值常量与可配置参数。
 * 所有用户规格中明确指出的原作数值均以常量保留。
 */
public final class ShinjukuConfig {
    private ShinjukuConfig() {}

    /** 阶段 1：200% 虚式「茈」出力倍率。 */
    public static final float PURPLE_200_PERCENT = 2.0f;

    /** 阶段 3 & 4：原作极小领域缠斗时长 = 3 分钟（3600 ticks）。 */
    public static final int TINY_DOMAIN_CANON_TICKS = 3 * 60 * 20;

    /** 阶段 3 & 4：实机观演时长 = 1 分钟（1200 ticks），注重高频打斗；HUD 倒计时按 3:1 映射 03:00 → 00:00。 */
    public static final int TINY_DOMAIN_PLAY_TICKS = 60 * 20;

    /** 阶段 4：第五次领域展开宿傩慢了 0.01 秒。 */
    public static final float DELAY_001_SECONDS = 0.01f;

    /** 阶段 5：法轮总计 4 转完成对无下限的适应。 */
    public static final int WHEEL_TOTAL_TURNS = 4;

    /** 阶段 5：五条悟释放八颗「苍」压缩走位。 */
    public static final int BLUE_ORB_COUNT = 8;

    /** 阶段 3 & 4：极限压缩至球体（篮球大小）的结界视觉半径（格）。 */
    public static final float BASKETBALL_RADIUS = 1.5f;

    /** 决战期间实体 PersistentData 标记键，用于接管默认 AI 防止乱放招。 */
    public static final String TAG_BATTLE_ACTIVE = "ShinjukuBattleActive";
    public static final String TAG_BATTLE_DONE = "ShinjukuBattleDone";
    public static final String TAG_DOMAIN_SEALED = "ShinjukuDomainSealed";
    public static final String TAG_AMPLIFICATION = "ShinjukuAmplification";

    /** 旁观玩家接收字幕/特效的同步半径（格）。 */
    public static final double SPECTATOR_RADIUS = 160.0;
}
