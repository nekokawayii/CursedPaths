package cn.blockforge.generated.nnnnr1201forge2;

import character.toji.TojiFx;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * 伏黑甚尔高张力动作库（走自绘姿态系统 {@link MotionFallbackClient}，与
 * {@code player_animations/toji_*.json} 双轨并行，无前置必生效且玩家与 NPC 共用）。
 *
 * <p>核心张力设计：
 * <ul>
 *   <li>非线性缓动（蓄势悬停 {@link Ease#HOLD}、爆发快切 {@link Ease#SNAP}、顿帧咬肉 {@link Ease#HITSTOP}、平滑回正 {@link Ease#SMOOTH}）；</li>
 *   <li>结合刚体旋身 {@code spin}、前倾/后仰 {@code flip} 与侧倾压身 {@code roll}，呈现真实的拉刀扭腰与快慢刀节奏反差；</li>
 *   <li>兼容原有连招 {@code toji_c1..toji_c20}，新增快慢刀连招 {@code toji_c21..toji_c24} 与主动体术 {@code toji_p101..toji_p110}。</li>
 * </ul>
 */
public final class TojiActions {
    private static final DismantlePose.Pose STAND = new DismantlePose.Pose(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

    private enum Ease { LINEAR, SMOOTH, HOLD, COIL, SNAP, WHIP, HITSTOP }

    private record Keyframe(double tick, DismantlePose.Pose pose, double flip, double spin, double roll, Ease ease) {}

    /** 统一将动作 ID（1~24 连招 / 101+ 主动快慢刀）映射为 MotionFallbackClient 注册名。 */
    public static String clipName(int id) {
        return id >= 100 ? ("jujutsu_kaisen_cursed_paths:toji_p" + id)
            : ("jujutsu_kaisen_cursed_paths:toji_c" + id);
    }

    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        registerLegacyCombos();
        registerTempoCombos();
        registerActiveMoves();
    }

    // ── 原有 1~20 连招（升级为带拧腰/爆发曲线的高张力版）────
    private static void registerLegacyCombos() {
        action(1, 16, pose(0.08, 16, -6, -55, 45, 10, -14, 14, 0, 26, 14), -22,
            pose(0.02, 28, 4, -20, 105, 6, -8, 18, 0, 14, 10), 34,
            pose(0.04, 6, 0, -35, 20, 6, -8, 8, 0, 12, 10));                      // 闪避反击：侧身蓄力重拳
        action(2, 20, pose(0.12, 24, -8, -75, -60, 18, -32, -30, 0, 65, 60), -14,
            pose(0.06, 32, 6, -100, -30, 20, -60, 12, 0, 95, 70), 22,
            pose(0.03, 14, 0, -40, 10, 8, -12, 6, 0, 30, 20));                    // 裂骨膝撞
        action(3, 18, pose(0.04, -10, 6, -32, 32, 12, -45, 22, 0, 42, 62), -16,
            pose(0.02, -18, 10, -22, 44, 14, -80, 32, 0, 18, 75), 18,
            pose(0.06, 4, 0, -25, 10, 6, -10, 8, 0, 20, 14));                     // 飞踢拉扯
        action(4, 24, pose(0.16, 28, -6, -88, -88, 20, -32, -32, 0, 74, 74), -28,
            pose(0.22, 44, 10, -118, -118, 26, -20, -20, 0, 85, 85), 32,
            pose(0.08, 16, 4, -30, -10, 10, -40, -40, 0, 40, 40));                // 过肩重摔
        action(5, 18, pose(0.34, -14, -4, -22, 22, 16, -85, 22, 0, 20, 34), -18,
            pose(0.28, -8, 8, -12, 66, 14, -90, 42, 0, 10, 85), 24,
            pose(0.16, 6, 0, -20, 20, 8, -40, 16, 0, 20, 30));                    // 滑铲切足
        action(6, 22, pose(0.06, 12, 0, -44, 66, 8, -10, 12, 0, 16, 12), -32,
            pose(0.02, 22, 6, -30, 118, 6, -8, 14, 0, 12, 10), 46,
            pose(0.04, 12, 2, -50, 80, 8, -8, 10, 0, 12, 10));                    // 天逆鉾·破魔
        action(7, 22, pose(0.06, 10, 0, -30, -110, 18, -12, 14, 14, 14, 12), -36,
            pose(0.02, 24, 6, -20, 78, 20, -8, 16, 20, 12, 10), 44,
            pose(0.04, 8, 0, -40, 10, 8, -10, 10, 0, 12, 10));                    // 游云破膝
        action(8, 20, pose(0.06, -6, 0, -74, 82, 10, -10, 12, 0, 12, 10), -18,
            pose(0.02, 14, 6, -50, 114, 6, -8, 14, 0, 10, 8), 26,
            pose(0.04, 6, 0, -60, 30, 8, -10, 10, 0, 12, 10));                    // 夺命挡箭牌
        action(9, 18, pose(0.10, 6, -6, -20, 20, 24, -72, -72, 0, 92, 92), 0,
            pose(0.06, 12, 6, -10, 10, 28, -82, -82, 0, 102, 102), 0,
            pose(0.04, 0, 0, -30, 30, 10, -12, -12, 0, 20, 20));                  // 踩头处决
        // 10. 蓄力破甲（与 7 刻延迟慢刀蓄势严格对齐！）
        timeline(clipName(10), 22,
            kf(0, pose(0.16, 14, -8, -115, -115, 12, -38, -38, 0, 68, 68), -5, -22, -5, Ease.LINEAR),
            kf(7, pose(0.26, 22, -14, -155, -155, 16, -52, -52, 0, 88, 88), -10, -34, -8, Ease.HOLD),
            kf(9, pose(0.08, 42, 10, 20, 20, 18, -12, -12, 0, 22, 22), 14, 24, 6, Ease.SNAP),
            kf(13, pose(0.12, 38, 8, 15, 15, 16, -16, -16, 0, 28, 28), 10, 20, 4, Ease.HITSTOP),
            kf(22, STAND, 0, 0, 0, Ease.SMOOTH));
        // 11. 极速切武·三连处决（第 1 / 5 / 11 刻：快 → 快 → 慢重斩！）
        timeline(clipName(11), 22,
            kf(0, pose(0.10, 14, -4, -55, -80, 12, -22, 12, 0, 34, 20), 2, -24, -6, Ease.LINEAR),
            kf(2, pose(0.08, 18, 4, -85, 70, 12, -18, 14, 0, 28, 18), 4, 42, 8, Ease.SNAP),
            kf(5, pose(0.08, 20, 4, 65, -95, 14, 14, -18, 0, 18, 30), 4, -46, -8, Ease.SNAP),
            kf(10, pose(0.22, 14, -10, -60, -148, 18, -42, -32, 0, 72, 60), -8, -58, -12, Ease.HOLD),
            kf(12, pose(0.06, 36, 8, -20, 55, 20, -14, 22, 0, 24, 34), 14, 68, 12, Ease.SNAP),
            kf(15, pose(0.08, 32, 6, -24, 45, 18, -16, 20, 0, 26, 32), 10, 62, 10, Ease.HITSTOP),
            kf(22, STAND, 0, 0, 0, Ease.SMOOTH));
        action(12, 20, pose(0.08, -10, 0, -40, 150, 12, -14, 14, 0, 14, 12), -24,
            pose(0.02, 20, 6, -30, 120, 8, -10, 12, 0, 12, 10), 36,
            pose(0.04, 8, 0, -30, 40, 8, -10, 10, 0, 12, 10));                    // 先之先·截击
        // 13. 浮空乱打（6 段疾速左右狂挥 + 第 16 刻重挑）
        timeline(clipName(13), 24,
            kf(0, pose(0.10, 14, 2, -58, 36, 12, -16, 12, 0, 26, 18), 2, -26, -6, Ease.LINEAR),
            kf(2, pose(0.08, 16, 4, -75, 55, 14, -18, 14, 0, 26, 18), 4, 38, 8, Ease.SNAP),
            kf(5, pose(0.08, 18, 4, 55, -85, 14, 14, -18, 0, 18, 26), 4, -38, -8, Ease.SNAP),
            kf(8, pose(0.10, 20, 4, -88, 65, 16, -20, 16, 0, 30, 20), 6, 46, 10, Ease.SNAP),
            kf(11, pose(0.10, 20, 4, 65, -95, 16, 16, -20, 0, 20, 30), 6, -46, -10, Ease.SNAP),
            kf(14, pose(0.24, 24, -10, -40, 40, 12, -48, -42, 0, 78, 72), -4, -32, -8, Ease.HOLD),
            kf(16, pose(0.02, -16, 10, -135, -135, 24, -22, 18, 0, 24, 20), -14, 42, 8, Ease.SNAP),
            kf(19, pose(0.04, -10, 6, -120, -120, 20, -18, 14, 0, 20, 16), -8, 34, 6, Ease.HITSTOP),
            kf(24, STAND, 0, 0, 0, Ease.SMOOTH));
        action(14, 22, pose(0.08, 18, 4, -104, -20, 14, -12, 14, 0, 14, 12), -18,
            pose(0.03, 32, 10, -134, 10, 16, -10, 12, 0, 12, 10), 28,
            pose(0.06, 10, 0, -60, 20, 8, -12, 10, 0, 12, 10));                   // 墙壁反杀
        action(15, 18, pose(0.04, -8, 8, -40, 40, 30, -60, -20, 0, 60, 30), -16,
            pose(0.02, -14, 12, -30, 50, 32, -84, -10, 0, 40, 20), 22,
            pose(0.06, 6, 0, -30, 20, 10, -14, 10, 0, 14, 12));                   // 蹬墙膝撞
        action(16, 16, pose(0.04, -6, 0, -30, 60, 8, -10, 12, 0, 12, 10), -26,
            pose(0.02, 4, 4, -20, 106, 6, -8, 14, 0, 10, 8), 32,
            pose(0.04, 2, 0, -30, 20, 8, -10, 10, 0, 12, 10));                    // 刀反
        action(17, 20, pose(0.06, -4, 0, -80, -80, 10, -10, 12, 0, 12, 10), -24,
            pose(0.02, 12, 6, -110, 95, 8, -8, 14, 0, 10, 8), 44,
            pose(0.04, 6, 0, -50, 30, 8, -10, 10, 0, 12, 10));                    // 夺刃反杀
        action(18, 20, pose(0.08, 12, -4, -40, -115, 20, -12, 14, 12, 12, 10), -46,
            pose(0.02, 28, 6, -20, 86, 24, -10, 16, 22, 10, 8), 64,
            pose(0.06, 8, 0, -40, 10, 10, -12, 10, 0, 12, 10));                   // 打棒球
        action(19, 22, pose(0.04, -10, 8, -30, 40, 14, -60, 20, 0, 40, 60), -18,
            pose(0.02, -16, 12, -20, 50, 16, -82, 30, 0, 20, 70), 28,
            pose(0.04, 10, 0, -30, 30, 10, -14, 10, 0, 12, 10));                  // 空中体操
        // 20. 暴君处决（8 刻极致蓄势慢刀 → 重砸定格）
        timeline(clipName(20), 24,
            kf(0, pose(0.20, 12, -10, -134, -134, 14, -42, -42, 0, 76, 76), -8, -26, -6, Ease.LINEAR),
            kf(8, pose(0.32, 22, -16, -165, -165, 18, -56, -56, 0, 96, 96), -14, -44, -10, Ease.HOLD),
            kf(10, pose(0.10, 46, 12, 28, 28, 22, -16, -16, 0, 28, 28), 18, 34, 8, Ease.SNAP),
            kf(15, pose(0.14, 42, 10, 22, 22, 20, -18, -18, 0, 32, 32), 14, 30, 6, Ease.HITSTOP),
            kf(24, STAND, 0, 0, 0, Ease.SMOOTH));
    }

    // ── 新增 21~24 快慢刀专属高张力连招动作 ─────────────────
    private static void registerTempoCombos() {
        // 21. 疾风骤雨 · 快慢三连（0~5t 极速双快刀 → 5~12t 深蹲压身拉刀悬停 → 12~14t 爆发大旋身重劈）
        timeline(clipName(21), 24,
            kf(0, pose(0.10, 14, -4, -44, -90, 12, -20, 14, 0, 30, 18), 2, -24, -6, Ease.LINEAR),
            kf(2, pose(0.08, 18, 4, -55, -110, 14, -22, 16, 0, 30, 18), 4, 44, 8, Ease.SNAP),
            kf(5, pose(0.08, 20, 4, -108, 52, 16, 16, -24, 0, 18, 32), 4, -42, -10, Ease.SNAP),
            kf(7, pose(0.24, 24, -10, -45, -142, 16, -48, -32, 0, 78, 64), -6, -54, -14, Ease.SNAP),
            kf(12, pose(0.30, 30, -14, -52, -158, 20, -54, -36, 0, 88, 72), -10, -64, -16, Ease.HOLD),
            kf(14, pose(0.06, 40, 10, -18, 62, 22, -16, 26, 0, 26, 36), 16, 72, 14, Ease.SNAP),
            kf(17, pose(0.08, 36, 8, -22, 52, 18, -18, 22, 0, 28, 34), 12, 66, 10, Ease.HITSTOP),
            kf(24, STAND, 0, 0, 0, Ease.SMOOTH));

        // 22. 虚实相生 · 假动作折返斩（0~5t 举刀假重劈 → 5~7t 侧倾 180° 瞬滑绕背 → 7~10t 极速背刺）
        timeline(clipName(22), 18,
            kf(0, pose(0.16, 14, -8, -56, -138, 14, -36, -30, 0, 66, 58), -6, -30, -8, Ease.LINEAR),
            kf(5, pose(0.22, 20, -12, -64, -154, 16, -44, -38, 0, 78, 68), -10, -42, -12, Ease.HOLD),
            kf(7, pose(0.26, 28, 8, -35, 38, 24, -68, 28, 0, 62, 34), 10, 165, 24, Ease.SNAP),
            kf(9, pose(0.08, 24, 6, -40, -118, 16, -24, 24, 0, 34, 24), 8, 215, 10, Ease.SNAP),
            kf(12, pose(0.10, 20, 4, -38, -105, 14, -22, 20, 0, 30, 22), 6, 205, 6, Ease.HITSTOP),
            kf(18, STAND, 0, 360, 0, Ease.SMOOTH));

        // 23. 游云 · 蓄势裂地拖刀斩（0~9t 沉肩低身拖刀蓄势 → 9~12t 270° 狂暴大旋身横扫）
        timeline(clipName(23), 24,
            kf(0, pose(0.24, 28, -6, -42, 48, 14, -48, -18, 0, 74, 46), 6, -38, -12, Ease.LINEAR),
            kf(9, pose(0.34, 38, -12, -52, 72, 20, -60, -28, 0, 94, 60), 10, -62, -20, Ease.HOLD),
            kf(12, pose(0.10, 26, 6, -72, -102, 54, -26, 28, 12, 34, 32), 6, 215, 16, Ease.SNAP),
            kf(16, pose(0.12, 24, 4, -64, -90, 42, -22, 24, 8, 30, 28), 4, 235, 10, Ease.HITSTOP),
            kf(24, STAND, 0, 360, 0, Ease.SMOOTH));

        // 24. 天与绝影 · 延时居合斩（0~10t 伏身按鞘静滞蓄势 → 10~12t 极速拔刀贯穿 → 12~17t 残心定格等二次裂斩）
        timeline(clipName(24), 24,
            kf(0, pose(0.28, 34, -10, -56, 38, 10, -56, -22, 0, 82, 56), 8, -28, -10, Ease.LINEAR),
            kf(10, pose(0.38, 44, -16, -68, 56, 12, -68, -32, 0, 100, 68), 12, -44, -15, Ease.HOLD),
            kf(12, pose(0.14, 32, 8, -22, -124, 28, -38, 40, 0, 44, 36), 22, 58, 16, Ease.SNAP),
            kf(17, pose(0.16, 26, 6, -26, -112, 24, -34, 34, 0, 40, 32), 16, 52, 12, Ease.HITSTOP),
            kf(24, STAND, 0, 0, 0, Ease.SMOOTH));
    }

    // ── 新增 10 个主动快慢刀体术动作（POSE_101..110）─────────
    private static void registerActiveMoves() {
        // 101. 快刀一段 · 掠影瞬刺
        timeline(clipName(TojiFx.POSE_FAST_1), 14,
            kf(0, pose(0.14, 24, -6, -40, 44, 12, -34, 20, 0, 52, 26), 8, -26, -8, Ease.LINEAR),
            kf(3, pose(0.08, 28, 6, -24, -115, 16, -24, 30, 0, 32, 26), 14, 46, 12, Ease.SNAP),
            kf(8, pose(0.08, 22, 4, -26, -100, 14, -20, 24, 0, 28, 22), 10, 40, 8, Ease.HITSTOP),
            kf(14, STAND, 0, 0, 0, Ease.SMOOTH));

        // 102. 快刀二段 · 回身二连挑（第 1 刻右斜快斩 + 第 4 刻 180° 旋身上挑）
        timeline(clipName(TojiFx.POSE_FAST_2), 16,
            kf(0, pose(0.10, 20, 4, -36, -96, 14, -20, 16, 0, 30, 20), 6, 38, 8, Ease.LINEAR),
            kf(2, pose(0.10, 22, 4, -46, -104, 18, -22, 18, 0, 32, 20), 6, 52, 12, Ease.SNAP),
            kf(5, pose(0.06, -8, 8, -112, -124, 24, -18, 24, 0, 26, 22), -10, 225, -14, Ease.SNAP),
            kf(10, pose(0.06, -4, 6, -98, -110, 20, -16, 20, 0, 24, 20), -6, 215, -8, Ease.HITSTOP),
            kf(16, STAND, 0, 360, 0, Ease.SMOOTH));

        // 103. 慢刀压身拉刀蓄势（悬停 + 微幅蓄力震颤，蓄势期间持续保持极强压迫感）
        MotionFallbackClient.register(clipName(TojiFx.POSE_SLOW_HOLD), 32, age -> {
            double enter = 0.55 + 0.45 * easeOutExpo(Math.min(1.0, age / 3.0));
            double pulse = Math.sin(age * 0.95) * 2.4;
            double deepen = Math.min(1.0, Math.max(0.0, (age - 3.0) / 14.0));
            DismantlePose.Pose hold = pose(
                0.24 + 0.12 * deepen,
                24 + 12 * deepen,
                -10 - 6 * deepen,
                -54 - 10 * deepen,
                -142 - 18 * deepen + pulse,
                16 + 6 * deepen,
                -48 - 10 * deepen,
                -30 - 8 * deepen,
                0,
                78 + 16 * deepen,
                62 + 14 * deepen);
            return new MotionFallbackClient.Frame(
                STAND.mix(hold, enter),
                (-6 - 6 * deepen) * enter,
                (-42 - 22 * deepen + pulse * 0.6) * enter,
                (-12 - 6 * deepen) * enter);
        });

        // 104. 延迟慢刀爆发 · 断魄重劈
        timeline(clipName(TojiFx.POSE_SLOW_CLEAVE), 16,
            kf(0, pose(0.28, 30, -12, -55, -155, 18, -50, -34, 0, 84, 68), -10, -56, -14, Ease.LINEAR),
            kf(2, pose(0.06, 42, 10, -16, 66, 22, -16, 28, 0, 28, 36), 18, 72, 16, Ease.SNAP),
            kf(7, pose(0.10, 38, 8, -20, 56, 18, -18, 24, 0, 30, 34), 14, 66, 12, Ease.HITSTOP),
            kf(16, STAND, 0, 0, 0, Ease.SMOOTH));

        // 105. 满蓄慢刀爆发 · 天与绝断斩（360° 狂暴旋劈 + 深度顿帧定格）
        timeline(clipName(TojiFx.POSE_SLOW_FULL), 20,
            kf(0, pose(0.34, 34, -14, -62, -162, 22, -56, -38, 0, 92, 74), -12, -64, -18, Ease.LINEAR),
            kf(3, pose(0.08, 44, 12, -24, 74, 34, -22, 34, 8, 32, 36), 20, 290, 20, Ease.SNAP),
            kf(9, pose(0.14, 40, 10, -28, 64, 28, -24, 30, 6, 36, 34), 16, 305, 14, Ease.HITSTOP),
            kf(20, STAND, 0, 360, 0, Ease.SMOOTH));

        // 106. 虚晃闪步 · 快刀变招反刺
        timeline(clipName(TojiFx.POSE_FEINT_STEP), 14,
            kf(0, pose(0.24, 26, -8, -48, -120, 14, -42, -28, 0, 72, 56), -4, -36, -12, Ease.LINEAR),
            kf(2, pose(0.26, 22, 6, -36, 42, 22, -62, 26, 0, 58, 30), 12, 95, 24, Ease.SNAP),
            kf(4, pose(0.08, 28, 6, -30, -118, 16, -22, 28, 0, 32, 24), 14, 125, 12, Ease.SNAP),
            kf(7, pose(0.10, 24, 4, -32, -106, 14, -20, 24, 0, 28, 22), 10, 115, 8, Ease.HITSTOP),
            kf(14, STAND, 0, 0, 0, Ease.SMOOTH));

        // 107. 跃身腾空
        timeline(clipName(TojiFx.POSE_LEAP_VAULT), 14,
            kf(0, STAND, 0, 0, 0, Ease.LINEAR),
            kf(3, pose(0.22, 24, -12, -70, -70, 12, -55, -55, 0, 92, 92), 6, 0, 0, Ease.SNAP),
            kf(8, pose(0.0, -16, 10, -36, -36, 48, -64, 24, 0, 88, 32), -14, 18, 6, Ease.SMOOTH),
            kf(14, STAND, 0, 0, 0, Ease.SMOOTH));

        // 108. 凌空滞空蓄势（坠星劈前摇）
        timeline(clipName(TojiFx.POSE_AIR_HOLD), 12,
            kf(0, STAND, 0, 0, 0, Ease.LINEAR),
            kf(2, pose(0.0, -14, -10, -142, -148, 20, -76, -54, 0, 105, 86), -20, -32, -10, Ease.SNAP),
            kf(8, pose(0.0, -18, -14, -158, -162, 24, -84, -62, 0, 114, 94), -26, -42, -14, Ease.HOLD),
            kf(12, STAND, 0, 0, 0, Ease.SMOOTH));

        // 109. 坠星劈（空中俯冲重劈 → 单膝震地定格）
        timeline(clipName(TojiFx.POSE_AIR_PLUNGE), 16,
            kf(0, pose(0.0, -16, -12, -155, -160, 22, -80, -60, 0, 110, 90), -22, -38, -12, Ease.LINEAR),
            kf(3, pose(0.32, 44, 12, 32, 38, 22, -84, 8, 0, 88, 96), 30, 32, 10, Ease.SNAP),
            kf(9, pose(0.36, 38, 8, 24, 28, 18, -82, 6, 0, 86, 94), 14, 24, 6, Ease.HITSTOP),
            kf(16, STAND, 0, 0, 0, Ease.SMOOTH));

        // 110. 试探极速快斩
        timeline(clipName(TojiFx.POSE_FAST_POKE), 10,
            kf(0, STAND, 0, 0, 0, Ease.LINEAR),
            kf(2, pose(0.10, 22, 4, -36, -112, 14, -22, 20, 0, 32, 20), 8, 42, 10, Ease.SNAP),
            kf(5, pose(0.08, 18, 2, -32, -96, 12, -18, 16, 0, 26, 18), 6, 34, 6, Ease.HITSTOP),
            kf(10, STAND, 0, 0, 0, Ease.SMOOTH));

        // ── 魂游 6 段平 A 持刀专属动作（战斗漫变速：慢衔接蓄势 COIL → 1 帧闪电爆冲 WHIP → 极限姿态死停卡肉 HITSTOP）──
        // 111. 1A 持刀：慢沉肩蓄刃 3.5t → 1 帧极速斜斩 → 定格卡肉
        timeline(clipName(TojiFx.POSE_A1), 16,
            kf(0, pose(0.14, 16, -6, -42, -110, 14, -26, 12, 0, 44, 24), 4, -28, -8, Ease.LINEAR),
            kf(3.5, pose(0.24, 26, -10, -50, -142, 16, -42, -10, 0, 68, 38), 6, -54, -16, Ease.COIL),
            kf(4.5, pose(0.10, 36, 10, -24, 68, 22, -20, 40, 0, 28, 30), 18, 66, 20, Ease.WHIP),
            kf(10.0, pose(0.12, 32, 8, -26, 58, 18, -18, 34, 0, 26, 26), 14, 60, 14, Ease.HITSTOP),
            kf(16, STAND, 0, 0, 0, Ease.SMOOTH));

        // 112. 2A 持刀：顺势慢拉刀 3.5t → 1 帧反转 135° 暴切 → 定格卡肉
        timeline(clipName(TojiFx.POSE_A2), 16,
            kf(0, pose(0.12, 26, 6, -26, 54, 16, -18, 30, 0, 28, 26), 10, 56, 12, Ease.LINEAR),
            kf(3.5, pose(0.26, 30, -8, -16, 76, 18, -32, 42, 0, 56, 44), 10, 74, 18, Ease.COIL),
            kf(4.5, pose(0.18, 38, 12, -132, -38, 30, 24, -40, 0, 24, 50), 16, -74, -22, Ease.WHIP),
            kf(10.0, pose(0.16, 32, 8, -118, -30, 24, 20, -32, 0, 22, 42), 10, -66, -16, Ease.HITSTOP),
            kf(16, STAND, 0, 0, 0, Ease.SMOOTH));

        // 113. 3A 持刀：慢沉身蓄势 2.5t → 极速三连疾刺（每刺 0.8t 瞬发！）→ 卡肉定格
        timeline(clipName(TojiFx.POSE_A3), 18,
            kf(0, pose(0.18, 24, 4, -92, -24, 18, 14, -24, 0, 28, 36), 8, -52, -12, Ease.LINEAR),
            kf(2.4, pose(0.28, 34, -8, -110, -42, 20, -34, -18, 0, 62, 52), 12, -62, -16, Ease.COIL),
            kf(3.2, pose(0.16, 28, 8, -106, 56, 20, -30, 26, 0, 44, 24), 12, 58, 16, Ease.WHIP),
            kf(4.4, pose(0.20, 30, 4, -84, 34, 18, -24, 18, 0, 40, 28), 10, 40, 10, Ease.COIL),
            kf(5.2, pose(0.16, 30, 8, 56, -118, 20, 24, -30, 0, 24, 44), 14, -62, -16, Ease.WHIP),
            kf(6.4, pose(0.22, 34, 4, 28, -90, 22, 16, -24, 0, 32, 42), 14, -36, -10, Ease.COIL),
            kf(7.4, pose(0.10, 40, 12, -128, -128, 34, -28, 38, 0, 32, 30), 22, 22, 8, Ease.WHIP),
            kf(12.5, pose(0.14, 34, 8, -112, -112, 28, -22, 30, 0, 28, 26), 16, 16, 4, Ease.HITSTOP),
            kf(18, STAND, 0, 0, 0, Ease.SMOOTH));

        // 114. 4A 持刀：慢压步沉肩拉满 5.5t → 1.3t 190° 重炮横劈 → 死停卡肉
        timeline(clipName(TojiFx.POSE_A4), 22,
            kf(0, pose(0.22, 30, -6, -54, 42, 16, -42, -16, 0, 66, 44), 8, -26, -10, Ease.LINEAR),
            kf(5.5, pose(0.38, 44, -14, -66, 86, 20, -64, -36, 0, 100, 72), 10, -82, -24, Ease.COIL),
            kf(6.8, pose(0.10, 36, 10, -76, -120, 52, -26, 38, 12, 34, 34), 18, 134, 22, Ease.WHIP),
            kf(14.5, pose(0.14, 30, 8, -66, -104, 40, -22, 30, 8, 30, 30), 12, 122, 14, Ease.HITSTOP),
            kf(22, STAND, 0, 0, 0, Ease.SMOOTH));

        // 115. 5A 持刀：深蹲死沉蓄势爆气 6.8t → 1.2t 蹬地碎地冲天巨挑 → 指天死停卡肉
        timeline(clipName(TojiFx.POSE_A5), 24,
            kf(0, pose(0.28, 34, -10, -56, 58, 18, -54, -28, 0, 86, 64), 8, -38, -12, Ease.LINEAR),
            kf(6.8, pose(0.44, 48, -18, -72, 92, 24, -74, -44, 0, 112, 88), 14, -66, -22, Ease.COIL),
            kf(8.0, pose(0.0, -30, 16, -100, -168, 36, -28, 42, 0, 18, 42), -24, 58, 18, Ease.WHIP),
            kf(16.0, pose(0.06, -18, 12, -92, -158, 28, -24, 32, 0, 26, 36), -16, 46, 12, Ease.HITSTOP),
            kf(24, STAND, 0, 0, 0, Ease.SMOOTH));

        // 116. 6A 持刀：慢高举倒悬蓄力 9.8t（天地屏息）→ 1.2t 360° 闪电绝断重劈 → 砸地死停卡肉
        timeline(clipName(TojiFx.POSE_A6), 28,
            kf(0, pose(0.22, 12, -10, -138, -152, 20, -44, -34, 0, 74, 62), -14, -26, -10, Ease.LINEAR),
            kf(9.8, pose(0.42, 32, -20, -176, -178, 26, -68, -54, 0, 108, 92), -22, -78, -24, Ease.COIL),
            kf(11.0, pose(0.20, 54, 16, 48, 66, 40, -36, 40, 12, 52, 46), 34, 308, 26, Ease.WHIP),
            kf(19.5, pose(0.26, 48, 14, 40, 54, 32, -38, 34, 8, 58, 42), 26, 316, 18, Ease.HITSTOP),
            kf(28, STAND, 0, 360, 0, Ease.SMOOTH));

        // ── 魂游 6 段纯体术平 A 专属拳脚动作（慢衔接蓄势 COIL → 1 帧极限瞬拳/瞬踢 WHIP → 卡肉定格 HITSTOP）──
        // 121. 1A 体术：慢沉肩拉拳蓄势 3.5t → 1 帧闪电爆冲直拳（拳臂极度前探扭腰！）→ 死停卡肉
        timeline(clipName(TojiFx.POSE_B1), 16,
            kf(0, pose(0.14, 18, -4, -72, 28, 10, -26, 14, 0, 44, 26), 6, -26, -8, Ease.LINEAR),
            kf(3.5, pose(0.26, 28, -10, -88, 62, 14, -44, -12, 0, 72, 44), 8, -56, -16, Ease.COIL),
            kf(4.5, pose(0.12, 32, 10, -78, -128, 18, -28, 42, 0, 36, 24), 18, 64, 18, Ease.WHIP),
            kf(10.0, pose(0.14, 26, 6, -72, -114, 14, -24, 34, 0, 32, 22), 12, 56, 12, Ease.HITSTOP),
            kf(16, STAND, 0, 0, 0, Ease.SMOOTH));

        // 122. 2A 体术：顺势慢沉肩拧腰 3.5t → 1 帧狂暴左摆拳甩爆空气 → 死停卡肉
        timeline(clipName(TojiFx.POSE_B2), 16,
            kf(0, pose(0.14, 24, 6, -72, -102, 12, -22, 30, 0, 32, 24), 10, 52, 10, Ease.LINEAR),
            kf(3.5, pose(0.26, 32, -8, -52, -118, 16, -34, 42, 0, 58, 44), 10, 72, 18, Ease.COIL),
            kf(4.5, pose(0.18, 36, 12, -126, 48, 30, 26, -40, 0, 24, 50), 18, -76, -24, Ease.WHIP),
            kf(10.0, pose(0.16, 30, 8, -112, 38, 22, 20, -32, 0, 22, 42), 12, -66, -16, Ease.HITSTOP),
            kf(16, STAND, 0, 0, 0, Ease.SMOOTH));

        // 123. 3A 体术：慢蹲蓄势 2.4t → 三连闪电重拳（每拳 0.8t 极速瞬发 + 拳间短顿蓄力！）→ 死停卡肉
        timeline(clipName(TojiFx.POSE_B3), 18,
            kf(0, pose(0.18, 24, 4, -92, 24, 16, 14, -22, 0, 28, 36), 8, -48, -10, Ease.LINEAR),
            kf(2.4, pose(0.28, 34, -8, 44, -92, 18, -32, -16, 0, 62, 50), 10, 56, 14, Ease.COIL),
            kf(3.2, pose(0.16, 28, 8, -122, 46, 18, -28, 26, 0, 42, 24), 14, -56, -16, Ease.WHIP),
            kf(4.4, pose(0.20, 30, 4, -84, 28, 16, -20, 18, 0, 38, 28), 10, -34, -10, Ease.COIL),
            kf(5.2, pose(0.16, 30, 8, 46, -126, 18, 26, -30, 0, 24, 42), 14, 58, 16, Ease.WHIP),
            kf(6.4, pose(0.24, 36, -6, 32, 32, 20, -26, -24, 0, 58, 56), 12, 16, 4, Ease.COIL),
            kf(7.4, pose(0.08, 38, 12, -122, -122, 28, -94, 28, 0, 106, 24), 22, 18, 8, Ease.WHIP),
            kf(12.5, pose(0.12, 32, 8, -108, -108, 22, -78, 22, 0, 88, 22), 14, 12, 4, Ease.HITSTOP),
            kf(18, STAND, 0, 0, 0, Ease.SMOOTH));

        // 124. 4A 体术：慢深蹲蓄腿拧腰 5.5t → 1.3t 暴起 360° 闪电鞭腿暴踢 → 死停卡肉
        timeline(clipName(TojiFx.POSE_B4), 22,
            kf(0, pose(0.22, 28, -6, -54, -40, 16, -42, -20, 0, 72, 48), 6, -32, -10, Ease.LINEAR),
            kf(5.5, pose(0.38, 42, -14, -72, -56, 24, -64, -38, 0, 104, 74), 10, -74, -22, Ease.COIL),
            kf(6.8, pose(0.0, -28, 16, -42, 40, 62, -112, 38, 0, 4, 62), -20, 308, 24, Ease.WHIP),
            kf(14.5, pose(0.08, -14, 8, -36, 30, 44, -84, 28, 0, 18, 50), -10, 332, 12, Ease.HITSTOP),
            kf(22, STAND, 0, 360, 0, Ease.SMOOTH));

        // 125. 5A 体术：慢深蹲双拳死死收腰爆气 6.8t → 1.2t 蹬地碎地冲天升龙拳 → 指天死停卡肉
        timeline(clipName(TojiFx.POSE_B5), 24,
            kf(0, pose(0.28, 32, -10, 24, 30, 18, -52, -30, 0, 86, 66), 8, -32, -10, Ease.LINEAR),
            kf(6.8, pose(0.46, 48, -18, 44, 54, 28, -74, -50, 0, 114, 92), 14, -62, -20, Ease.COIL),
            kf(8.0, pose(0.0, -30, 18, 46, -176, 32, -88, 36, 0, 102, 22), -24, 56, 16, Ease.WHIP),
            kf(16.0, pose(0.06, -16, 12, 30, -164, 24, -70, 28, 0, 82, 24), -16, 42, 10, Ease.HITSTOP),
            kf(24, STAND, 0, 0, 0, Ease.SMOOTH));

        // 126. 6A 体术：慢腾空高举重拳蓄力 9.8t（压迫拉满）→ 1.2t 泰山压顶闪电暴砸碎地 → 砸地死停卡肉
        timeline(clipName(TojiFx.POSE_B6), 28,
            kf(0, pose(0.22, 12, -10, -132, -154, 18, -46, -34, 0, 74, 62), -14, -28, -10, Ease.LINEAR),
            kf(9.8, pose(0.42, 30, -20, -172, -176, 26, -68, -56, 0, 108, 94), -22, -72, -22, Ease.COIL),
            kf(11.0, pose(0.46, 58, 18, 56, -92, 34, -92, 16, 0, 102, 104), 32, 68, 18, Ease.WHIP),
            kf(19.5, pose(0.46, 52, 14, 48, -86, 28, -90, 12, 0, 102, 104), 24, 58, 12, Ease.HITSTOP),
            kf(28, STAND, 0, 0, 0, Ease.SMOOTH));
    }

    // ── 核心非线性采样器与缓动工具 ─────────────────────────
    private static void timeline(String name, int duration, Keyframe... frames) {
        MotionFallbackClient.register(name, duration, age -> {
            double t = Math.max(0.0, Math.min(duration, age));
            for (int i = 1; i < frames.length; i++) {
                Keyframe a = frames[i - 1], b = frames[i];
                if (t <= b.tick() || i == frames.length - 1) {
                    double span = Math.max(0.0001, b.tick() - a.tick());
                    double raw = Math.max(0.0, Math.min(1.0, (t - a.tick()) / span));
                    double w = curve(raw, b.ease());
                    DismantlePose.Pose p = a.pose().mix(b.pose(), w);
                    return new MotionFallbackClient.Frame(p,
                        lerp(a.flip(), b.flip(), w),
                        lerp(a.spin(), b.spin(), w),
                        lerp(a.roll(), b.roll(), w));
                }
            }
            Keyframe last = frames[frames.length - 1];
            return new MotionFallbackClient.Frame(last.pose(), last.flip(), last.spin(), last.roll());
        });
    }

    private static void action(int combo, int duration, DismantlePose.Pose windup, double windSpin,
                               DismantlePose.Pose strike, double strikeSpin, DismantlePose.Pose recover) {
        double t1 = duration * 0.24;
        double t2 = duration * 0.42;
        double t3 = duration * 0.72;
        timeline(clipName(combo), duration,
            kf(0, STAND.mix(windup, 0.55), -2, windSpin * 0.55, windSpin * 0.14, Ease.LINEAR),
            kf(t1, windup, -4, windSpin, windSpin * 0.25, Ease.HOLD),
            kf(t2, strike, 8, strikeSpin, strikeSpin * 0.22, Ease.SNAP),
            kf(t3, strike.mix(recover, 0.25), 5, strikeSpin * 0.85, strikeSpin * 0.16, Ease.HITSTOP),
            kf(duration, STAND, 0, 0, 0, Ease.SMOOTH));
    }

    private static Keyframe kf(double tick, DismantlePose.Pose pose, double flip, double spin, double roll, Ease ease) {
        return new Keyframe(tick, pose, flip, spin, roll, ease);
    }

    private static double curve(double t, Ease ease) {
        return switch (ease) {
            case LINEAR -> t;
            case SMOOTH -> t * t * (3.0 - 2.0 * t);
            case HOLD -> t * t * t;                                  // 先缓停蓄势，末尾猛提拉
            case COIL -> 1.0 - Math.pow(1.0 - t, 2.2) * (1.0 - 0.15 * t); // 战斗漫慢衔接蓄势：先沉稳到位并紧绷悬停
            case SNAP -> easeOutExpo(t);                             // 瞬间爆发抽刀
            case WHIP -> t >= 1.0 ? 1.0 : 1.0 - Math.pow(2.0, -14.0 * t); // 1 帧闪电瞬出！前 20% 就打到 90% 极限
            case HITSTOP -> t < 0.72 ? t * 0.16 : 0.1152 + (t - 0.72) / 0.28 * 0.8848; // 极限咬肉死停顿帧
        };
    }

    private static double easeOutExpo(double t) {
        return t >= 1.0 ? 1.0 : 1.0 - Math.pow(2.0, -9.0 * t);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static DismantlePose.Pose pose(double sink, double body, double head, double leftArm, double rightArm,
                                           double spread, double leftLeg, double rightLeg, double legZ,
                                           double leftKnee, double rightKnee) {
        return new DismantlePose.Pose(sink, body, head, leftArm, rightArm, spread, leftLeg, rightLeg, legZ,
            leftKnee, rightKnee);
    }

    private TojiActions() {}
}
