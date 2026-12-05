package character.yuki;

import character.CharacterSkill;
import java.util.List;

/**
 * 九十九由基 · 星之怒（重做版）。
 * <p>保留原有技能 ID（2000–2003、领域 2004），新增式神凰轮形态与独立黑洞（2005–2007），共 8 槽对称轮盘：
 * <ul>
 *   <li>2000 星之怒·碎星拳（近战高频冲拳、命中叠层、撞墙震荡）</li>
 *   <li>2005 凰轮·裂空长鞭（130° 骨节长鞭横扫、外圈鞭锋甜点、命中叠层）</li>
 *   <li>2001 凰轮·陨星踢（高速球体抽射贯穿、命中缠缚引爆星震）</li>
 *   <li>2006 凰轮·重压缠缚（3.5 秒定点强控碾压、无目标时布设地面伏击圈）</li>
 *   <li>2002 星之怒·假想质量（主动叠层上限 ×3.5、无自减速、潜行卸重）</li>
 *   <li>2003 星之怒·天崩重轰（蓄势绝杀重击 + 保底 6% 最大生命真伤 + 概念突破）</li>
 *   <li>2007 终极奥义·质量坍缩黑洞（独立终极黑洞，5 秒持续引力牵引与三段撕裂）</li>
 *   <li>2004 领域展开·星轨坠亡（原样保留）</li>
 * </ul>
 */
public final class YukiSkills {
    /** 2000：星之怒·碎星拳（保留旧 ID）。 */
    public static final int STAR_FIST = 2000;
    /** 2001：凰轮·陨星踢（保留旧 ID）。 */
    public static final int GARUDA_KICK = 2001;
    /** 2002：星之怒·假想质量（保留旧 ID）。 */
    public static final int VIRTUAL_MASS = 2002;
    /** 2003：星之怒·天崩重轰（保留旧 ID）。 */
    public static final int HEAVEN_BREAKER = 2003;
    /** 2004：领域展开·星轨坠亡（领域技能，原样保留）。 */
    public static final int DOMAIN = 2004;
    /** 2005：凰轮·裂空长鞭（新增）。 */
    public static final int GARUDA_WHIP = 2005;
    /** 2006：凰轮·重压缠缚（新增）。 */
    public static final int GARUDA_BIND = 2006;
    /** 2007：终极奥义·质量坍缩黑洞（新增，从旧叠层第 11 次独立拆出）。 */
    public static final int BLACK_HOLE = 2007;

    public static List<CharacterSkill> all() {
        return List.of(
            // 编号、全名、轮盘短名、说明、颜色、消耗、冷却、形状、距离、半径、半角、伤害、每章加伤、目标数、每章加目标、减速刻数、减速等级
            new CharacterSkill(STAR_FIST, "星之怒·碎星拳", "碎星拳",
                "向前踏步轰出假想质量重拳：锥形高击退，命中自动叠加 1 层假想质量；敌人撞墙额外触发 20% 碎岩震荡。",
                0xFFFFD27F, 200, 10, CharacterSkill.Shape.CONE, 7, 3.5, 55, 28, 6, 8, 1, 20, 1),
            new CharacterSkill(GARUDA_WHIP, "凰轮·裂空长鞭", "凰轮长鞭",
                "挥舞骨节化作的长鞭「凰轮」横扫前方 130°：外圈 7–11 格鞭锋触发 1.25 倍暴击与迟滞，命中叠加 1 层假想质量。",
                0xFFF5E6C8, 320, 50, CharacterSkill.Shape.CONE, 11, 2.8, 65, 24, 5, 10, 1, 30, 2),
            new CharacterSkill(GARUDA_KICK, "凰轮·陨星踢", "陨星踢",
                "将式神「凰轮」蜷缩成高密度球体一脚抽射贯穿 22 格；命中被「凰轮缠缚」的目标时额外引爆 4.5 格星震波。",
                0xFFFFE9A8, 400, 60, CharacterSkill.Shape.RAY, 22, 2.6, 12, 36, 8, 10, 1, 0, 0),
            new CharacterSkill(GARUDA_BIND, "凰轮·重压缠缚", "凰轮缠缚",
                "指挥「凰轮」扑出死死缠绕目标 3.5 秒并灌注假想质量持续碾压禁跳；前方无目标时在落点布设重力伏击圈。",
                0xFFE8C882, 450, 160, CharacterSkill.Shape.RAY, 16, 3.0, 18, 33, 7.9, 3, 0, 70, 4),
            new CharacterSkill(VIRTUAL_MASS, "星之怒·假想质量", "假想质量",
                "主动凝聚 +2 层假想质量（上限 10 层、伤害最高 ×3.5），不降移速并震开贴身敌人；潜行释放可瞬间卸重归零。",
                0xFFFFC46B, 500, 20, CharacterSkill.Shape.BURST, 4, 0.05, 180, 0, 0, 1, 0, 0, 0),
            new CharacterSkill(HEAVEN_BREAKER, "星之怒·天崩重轰", "天崩重轰",
                "短暂聚力后全力轰出裂地重击：无视护甲与限伤，保底造成目标 6% 最大生命真实伤害并击碎抗性状态；冷却 30 秒。",
                0xFFFF9F4A, 800, 600, CharacterSkill.Shape.CONE, 8, 4, 60, 140, 30, 10, 1, 40, 3),
            new CharacterSkill(BLACK_HOLE, "终极奥义·质量坍缩黑洞", "质量黑洞",
                "突破假想质量阈值在准星处引爆 5 秒黑洞：消耗全部层数（倍率 ×2.0–×3.5），24 格持续引力牵引与三段撕裂；自身承受 45%–90% 非致死反噬。",
                0xFF69C6FF, 1000, 1200, CharacterSkill.Shape.BURST, 24, 4, 180, 90, 20, 32, 0, 40, 3),
            new CharacterSkill(DOMAIN, "领域展开·星轨坠亡", "星轨坠亡",
                "展开星空领域（内外两层星轨壁 + 星空地板）；领域内敌人无法移动且虚弱，生命低于你的会被压扁致死。",
                0xFF1B2A6B, 1000, 1200, CharacterSkill.Shape.BURST, 1, 1, 180, 0, 0, 1, 0, 0, 0)
        );
    }

    private YukiSkills() {}
}
