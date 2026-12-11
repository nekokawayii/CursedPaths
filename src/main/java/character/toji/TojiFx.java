package character.toji;

/** 甚尔 QTE 与快慢刀的特效号段（480-489，客户端 TojiQteVisuals 分派）。 */
public final class TojiFx {
    /** 红光窗口：owner=玩家，position=玩家位置，size=威胁实体 id（-1 表示纯连招/节奏窗口），life=窗口刻数。 */
    public static final int QTE_ON = 480;
    /** 红圈标记：owner=被标记实体 id，position=实体位置，life=持续刻数。 */
    public static final int MARK = 481;
    /** 完美闪避：direction=闪避方向。 */
    public static final int DODGE = 482;
    /** 连招命中：size=连招编号(1~24)，position=命中点。 */
    public static final int COMBO = 483;
    /** 破甲/破魔的暗红裂纹。 */
    public static final int BREAK = 484;
    /** 慢刀蓄势/假动作寒芒：size=样式(1常规蓄势/2满蓄闪光/3拖刀/4居合/5滞空)，life=持续刻数，seed=强度。 */
    public static final int WINDUP = 485;
    /** 3D 刀弧斩光：size=样式(1~3快刀冷银赤线/10~14慢刀血金重弧)，life=刻数，seed=半径*100。 */
    public static final int SLASH = 486;
    /** 虚晃闪步残影：position=残影原点，direction=闪步方向，size=距离，life=残影时长。 */
    public static final int FEINT = 487;
    /** 动作同步包（玩家与 NPC 通用）：size=动作编号(1~24连招 / 101+主动快慢刀)，life=时长刻数。 */
    public static final int POSE = 488;
    /** HUD 轻量同步：size=操作码(0清已按键/1更新蓄势条/2隐藏蓄势条/3快慢段数提示)，life=时长，seed=进度0..100。 */
    public static final int HUD_SYNC = 489;

    public static final int FIRST = QTE_ON, LAST = HUD_SYNC;

    // ── 主动快慢刀动作编号（与 TojiActions 注册表一一对应）──
    public static final int POSE_FAST_1 = 101;        // 掠影瞬刺（快刀一段）
    public static final int POSE_FAST_2 = 102;        // 回身二连挑（快刀二段）
    public static final int POSE_SLOW_HOLD = 103;     // 压身拉刀蓄势（慢刀悬停）
    public static final int POSE_SLOW_CLEAVE = 104;   // 断魄重劈（慢刀爆发）
    public static final int POSE_SLOW_FULL = 105;     // 天与绝断斩（满蓄慢刀）
    public static final int POSE_FEINT_STEP = 106;    // 虚晃闪步·快刀反刺
    public static final int POSE_LEAP_VAULT = 107;    // 跃身腾空
    public static final int POSE_AIR_HOLD = 108;      // 凌空滞空蓄势
    public static final int POSE_AIR_PLUNGE = 109;    // 坠星劈（空中慢刀下砸）
    public static final int POSE_FAST_POKE = 110;     // 试探极速快斩
    // ── 魂游 6 段平 A 专属动作编号（toji_p111..toji_p116）──
    public static final int POSE_A1 = 111;            // 1A：快掠右斜斩
    public static final int POSE_A2 = 112;            // 2A：反手左横切
    public static final int POSE_A3 = 113;            // 3A：乱刃三连疾刺
    public static final int POSE_A4 = 114;            // 4A：沉肩回身重斩
    public static final int POSE_A5 = 115;            // 5A 持刀：起手加攻·破锋上挑
    public static final int POSE_A6 = 116;            // 6A 持刀：天与暴君·终极绝断重击
    // ── 魂游 6 段体术平 A（空手/非刀物品，toji_p121..toji_p126）──
    public static final int POSE_B1 = 121;            // 1A 体术：疾风直拳
    public static final int POSE_B2 = 122;            // 2A 体术：沉肩摆拳
    public static final int POSE_B3 = 123;            // 3A 体术：乱拳三连
    public static final int POSE_B4 = 124;            // 4A 体术：360°回旋重踢
    public static final int POSE_B5 = 125;            // 5A 体术：起手加攻·冲天升龙拳
    public static final int POSE_B6 = 126;            // 6A 体术：天与暴君·终极碎地重拳

    // ── 刀弧 / 体术气爆样式常量（TojiFx.SLASH 的 size）──────
    public static final int SLASH_FAST_LEFT = 1;
    public static final int SLASH_FAST_RIGHT = 2;
    public static final int SLASH_FAST_CROSS = 3;
    public static final int SLASH_SLOW_CLEAVE = 10;
    public static final int SLASH_SLOW_SWEEP = 11;
    public static final int SLASH_IAIDO_PIERCE = 12;
    public static final int SLASH_AIR_PLUNGE = 13;
    public static final int SLASH_FEINT_SNAP = 14;
    // 无刀痕纯体术气爆样式（>= 20，空手/非刀武器专用）
    public static final int IMPACT_PUNCH_FAST = 20;   // 快拳音爆环 + 拳风气锥
    public static final int IMPACT_PUNCH_FLURRY = 21; // 三连乱拳密集双音爆环
    public static final int IMPACT_KICK_HEAVY = 22;   // 回旋重踢 / 重击宽幅气浪震波
    public static final int IMPACT_UPPERCUT = 23;     // 升龙拳冲天气柱 + 脚底爆气环
    public static final int IMPACT_GROUND_SLAM = 24;  // 终极碎地重拳三层同心裂地气浪
    public static final int IMPACT_FEINT_ELBOW = 25;  // 虚晃变招寸劲气爆环

    // ── 蓄势寒芒样式常量（TojiFx.WINDUP 的 size）────────────
    public static final int WINDUP_SLOW = 1;
    public static final int WINDUP_FULL_FLASH = 2;
    public static final int WINDUP_DRAG = 3;
    public static final int WINDUP_IAIDO = 4;
    public static final int WINDUP_AIR = 5;

    // ── HUD 同步操作码（TojiFx.HUD_SYNC 的 size）────────────
    public static final int HUD_CLEAR_PRESSED = 0;
    public static final int HUD_CHARGE_UPDATE = 1;
    public static final int HUD_CHARGE_END = 2;
    public static final int HUD_CHAIN_STAGE = 3;
    /** 同步魂游 6A 当前段数（seed = 0..6，life = 剩余衔接刻数）。 */
    public static final int HUD_NORMAL_STAGE = 4;
    /** 同步 5A「天与杀意」加攻 Buff（seed = 25 表示 +25%，life = 持续刻数）。 */
    public static final int HUD_ATK_BUFF = 5;

    private TojiFx() {}
}
