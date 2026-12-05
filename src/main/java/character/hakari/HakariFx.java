package character.hakari;

/** 秤金次的特效号段（540–554，客户端 HakariClient 分派）。 */
public final class HakariFx {
    /** 老虎机滚动：size=luck，life=持续刻数。 */
    public static final int SLOT = 540;
    /** 中奖：金色/绿色爆发，life=中奖持续刻数。 */
    public static final int JACKPOT = 541;
    /** 中奖结束。 */
    public static final int JACKPOT_END = 542;
    /** 车门砸击：position=落地点，direction=水平前方，size=门宽。 */
    public static final int DOOR = 543;
    /** 钢珠散射：position=眼睛，direction=实际瞄准，size=射程。 */
    public static final int SPARK = 544;
    /** 列车冲撞：position=冲刺前脚点，direction=水平前方，size=实际冲刺距离。 */
    public static final int TRAIN = 545;
    /** 车门格挡：固定脚点和水平朝向，size=1.6 开门、1 产生裂痕。 */
    public static final int BLOCK = 546;
    /** 幸运硬币：position=脚下，life=抛掷与增益的总刻数。 */
    public static final int COIN = 547;
    /** 出老千：position=脚下，direction=视线，life=加速刻数。 */
    public static final int CHEAT = 548;
    /** 逆转反击：position=脚下，不改动中奖倒计时。 */
    public static final int REVERSAL = 549;
    /** 中奖同步：size=剩余比例，life=剩余刻数；不重播演出。 */
    public static final int JACKPOT_SYNC = 550;
    /** 纯爱列车：position=起点脚下，direction=水平前方，size=射程。 */
    public static final int LOVE_TRAIN = 551;
    /** 列车冲撞确认命中：position=目标受击中心。 */
    public static final int TRAIN_HIT = 552;
    /** 无限咒力平推：position=攻击者脚下，direction=攻击者视线。 */
    public static final int ENDLESS_HIT = 553;
    /** 钢珠确认命中：position=目标受击中心。 */
    public static final int BALL_HIT = 554;
    public static final int FIRST = SLOT, LAST = BALL_HIT;

    private HakariFx() {}
}
