package character.toji;

/** 无游戏依赖的体术与快慢刀节奏规则，便于集中调参与构建时回归测试。 */
public final class TojiRules {
    // ── 体术动作类别（Physical.kind）────────────────────────
    public static final int KIND_DASH_CHAIN = 0;       // R：瞬影快慢三段切（快→快→慢）
    public static final int KIND_DELAY_HEAVY = 1;      // Shift+R：延迟蓄势慢刀重斩（可随时取消变招）
    public static final int KIND_LEAP = 2;             // 跳+R：跃身 / 空中滞空慢刀下劈
    public static final int KIND_CHARGE_START = 10;    // 常态 K 按下 / QTE 长按：进入自由控时慢刀蓄势
    public static final int KIND_CHARGE_RELEASE = 11;  // 松手释放蓄势慢刀（按实际蓄势刻数分档）
    public static final int KIND_FEINT_CANCEL = 12;    // 蓄势中途按 空格/J/左键：虚晃闪步·快刀变招
    public static final int KIND_FAST_STRIKE = 13;     // 常态 K 轻点：极速单发快刀试探
    public static final int KIND_NORMAL_ATTACK = 14;   // 甚尔魂游 6 段平 A（1A~6A 独立倍率与动作）
    // 段数派生触发入口（当前处于 1A~6A 连段窗内按对应派生键直接触发段数连招）
    public static final int KIND_STAGE_BRANCH_K = 20;  // 段数 + K（慢刀/重击派生）
    public static final int KIND_STAGE_BRANCH_H = 21;  // 段数 + H（咒具派生）
    public static final int KIND_STAGE_BRANCH_G = 22;  // 段数 + G（投技派生）
    public static final int KIND_STAGE_BRANCH_J = 23;  // 段数 + J（身法派生）

    // ── 魂游 6 段平 A 独立倍率与节奏参数（全部集中于此）───
    /** 平 A 总段数：1A, 2A, 3A(三连低倍率), 4A, 5A(起手加攻+上挑), 6A(终极重击)。 */
    public static final int NORMAL_STAGES = 6;
    /** 每段平 A 完成后保留的连段/段数派生窗口（1.6 秒）。 */
    public static final int NORMAL_CHAIN_WINDOW = 32;
    /** 5A 起手获得的「天与杀意」攻击力加成比例（+25%）与持续刻数（4 秒）。 */
    public static final double STAGE5_ATK_BUFF_PCT = 0.25;
    public static final int STAGE5_ATK_BUFF_TICKS = 80;
    /** 1A~6A 每段独立伤害倍率（3A 为三连低倍率，每段 0.42/0.42/0.48；6A 为终极最高倍率 2.65）。 */
    public static final double MULT_1A = 0.85;
    public static final double MULT_2A = 1.00;
    public static final double MULT_3A_HIT1 = 0.42;
    public static final double MULT_3A_HIT2 = 0.42;
    public static final double MULT_3A_HIT3 = 0.48;
    public static final double MULT_4A = 1.35;
    public static final double MULT_5A = 1.55;
    public static final double MULT_6A = 2.65;

    /** 各段平 A 的锁帧时长（单位：刻；慢衔接蓄势 → 1 帧极速出拳 → 命中卡肉，支持 7 刻输入缓冲）。 */
    public static int normalDuration(int stage) {
        return switch (stage) {
            case 1 -> 8;
            case 2 -> 8;
            case 3 -> 11;
            case 4 -> 12;
            case 5 -> 14;
            case 6 -> 18;
            default -> 8;
        };
    }

    /** 各段平 A 单段主倍率（3A 返回单次基准倍率，实际为三连 0.42/0.42/0.48）。 */
    public static double normalMultiplier(int stage) {
        return switch (stage) {
            case 1 -> MULT_1A;
            case 2 -> MULT_2A;
            case 3 -> MULT_3A_HIT1;
            case 4 -> MULT_4A;
            case 5 -> MULT_5A;
            case 6 -> MULT_6A;
            default -> 1.0;
        };
    }

    // ── 快慢刀核心节奏参数（单位：游戏刻，20 刻 = 1 秒）─────
    /** 长按超过此刻数进入可见的慢刀蓄势姿态。 */
    public static final int CHARGE_START_TICKS = 5;
    /** 自由蓄势达到半蓄延迟慢刀的门槛。 */
    public static final int SLOW_MIN_CHARGE = 9;
    /** 自由蓄势达到满蓄「天与绝断斩」的门槛（红金闪光 + 刀鸣）。 */
    public static final int SLOW_FULL_CHARGE = 16;
    /** 自由蓄势最长保持时间，超时自动爆发避免卡死。 */
    public static final int SLOW_MAX_CHARGE = 26;
    /** Shift+R 延迟慢刀前摇刻数（蓄势拉满 → 第 9 刻瞬间爆发）。 */
    public static final int SHIFT_R_WINDUP = 9;
    /** R 三段连击第 3 段慢刀绝斩前摇刻数。 */
    public static final int CHAIN3_WINDUP = 10;
    /** 空中滞空慢刀（坠星劈）前摇刻数。 */
    public static final int AIR_PLUNGE_WINDUP = 6;
    /** R 快慢三段连击的续接窗口。 */
    public static final int FAST_CHAIN_WINDOW = 36;
    /** 输入缓冲窗口：收招/前摇末段提前按键自动顺延，杜绝吞键。 */
    public static final int INPUT_BUFFER_TICKS = 7;
    /** 主动体术命中或变招后开启的「战斗节奏窗」（可直接接 QTE 派生）。 */
    public static final int ACTIVE_FLOW_TICKS = 60;
    /** QTE 连招非唯一前缀的提交延迟（由旧版 5 刻优化为 3 刻）。 */
    public static final int QTE_COMMIT_TICKS = 3;
    /** 体术停手后恢复延迟（由旧版 30 刻优化为 22 刻，且每 2 刻平滑回复）。 */
    public static final int RECOVERY_DELAY_TICKS = 22;
    /** 临时破甲真实持续时长（到期自动清理）。 */
    public static final int ARMOR_BREAK_TICKS = 80;
    /** 虚晃闪步位移距离与短无敌帧。 */
    public static final double FEINT_DISTANCE = 3.2;
    public static final int FEINT_IFRAMES = 8;

    public static int rank(int value) { return Math.max(0, Math.min(3, value)); }
    public static double maximum(int rank) { return 100 + 20 * rank(rank); }
    public static double recover(int rank) { return 9 + 2 * rank(rank); }

    public static int cost(int kind) {
        return switch (kind) {
            case KIND_DASH_CHAIN -> 16;
            case KIND_DELAY_HEAVY -> 26;
            case KIND_LEAP -> 20;
            case KIND_CHARGE_START, KIND_CHARGE_RELEASE -> 22;
            case KIND_FEINT_CANCEL -> 12;
            case KIND_FAST_STRIKE -> 10;
            case KIND_NORMAL_ATTACK -> 0;
            case KIND_STAGE_BRANCH_K, KIND_STAGE_BRANCH_H, KIND_STAGE_BRANCH_G, KIND_STAGE_BRANCH_J -> 14;
            default -> Integer.MAX_VALUE;
        };
    }

    public static int cooldown(int kind) {
        return switch (kind) {
            case KIND_DASH_CHAIN -> 8;
            case KIND_DELAY_HEAVY -> 22;
            case KIND_LEAP -> 14;
            case KIND_CHARGE_RELEASE -> 20;
            case KIND_FEINT_CANCEL -> 6;
            case KIND_FAST_STRIKE -> 7;
            case KIND_NORMAL_ATTACK -> 0;
            case KIND_STAGE_BRANCH_K, KIND_STAGE_BRANCH_H, KIND_STAGE_BRANCH_G, KIND_STAGE_BRANCH_J -> 10;
            default -> 20;
        };
    }

    public static double current(double value, int rank) {
        return Double.isFinite(value) ? Math.max(0, Math.min(maximum(rank), value)) : 0;
    }

    public static double dash(int rank) { return 4.5 + rank(rank); }
    public static double reach(int rank) { return 3.2 + 0.4 * rank(rank); }

    public static boolean canSpend(double value, int rank, int kind) {
        int c = cost(kind);
        return c != Integer.MAX_VALUE && current(value, rank) >= c;
    }

    /** 自由蓄势倍率（0.0 = 未达半蓄快切，0.5~1.0 = 半蓄到满蓄慢刀）。 */
    public static double chargeRatio(int heldTicks) {
        if (heldTicks < SLOW_MIN_CHARGE) return 0.0;
        double span = Math.max(1.0, SLOW_FULL_CHARGE - SLOW_MIN_CHARGE);
        return 0.5 + 0.5 * Math.min(1.0, (heldTicks - SLOW_MIN_CHARGE) / span);
    }

    /** 快刀伤害加成（不含基础攻击力）。 */
    public static double fastBonus(int rank, int stage) {
        int r = rank(rank);
        return stage == 2 ? (5.5 + 1.5 * r) : (6.0 + 1.8 * r);
    }

    /** 延迟慢刀伤害加成（不含基础攻击力；chargeRatio ∈ [0.5, 1.0]）。 */
    public static double slowBonus(int rank, double chargeRatio) {
        int r = rank(rank);
        double ratio = Math.max(0.5, Math.min(1.0, chargeRatio));
        return (14.0 + 3.5 * r) * (0.75 + 0.65 * ratio);
    }

    /** 虚晃闪步变招快刀的伤害加成（破防追击）。 */
    public static double feintBonus(int rank) {
        return 9.0 + 2.2 * rank(rank);
    }

    /** 空中滞空慢刀「坠星劈」伤害加成。 */
    public static double airPlungeBonus(int rank) {
        return 18.0 + 4.0 * rank(rank);
    }

    private TojiRules() {}
}
