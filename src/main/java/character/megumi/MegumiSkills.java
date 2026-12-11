package character.megumi;

import character.CharacterSkill;
import java.util.List;

/** 伏黑惠：十种影法术全套实战轮盘技能（保留目录界面 + 5 招影法术主动技 + 领域展开「嵌合暗翳庭」）。 */
public final class MegumiSkills {
    public static final int TEN_SHADOWS = 2200;        // 打开十影式神目录界面（管理11式神与魔虚罗）
    public static final int SHADOW_STEP = 2201;        // 潜影瞬袭：化影切背 + 影刺爆发 + 全式神集火
    public static final int DOG_HUNT = 2202;           // 玉犬·影狩突袭：三重黑金破甲影爪 + 在场玉犬瞬移协同扑杀
    public static final int NUE_STORM = 2203;          // 鵺·雷降风暴：雷云汇聚降下5道苍白电紫天雷柱
    public static final int MAX_ELEPHANT_DROP = 2204;  // 满象·万象重压：高空影裂隙坠落砸地 + 360°震地水瀑巨浪
    public static final int SERPENT_AMBUSH = 2205;     // 大蛇·破土影缚：墨黑影潭破土冲天绞杀 + 2.5秒禁锢剧毒
    public static final int DOMAIN = 2206;             // 领域展开·嵌合暗翳庭：22格漆黑液态影海与暗影脊柱穹顶

    public static List<Integer> wheel() {
        return List.of(TEN_SHADOWS, SHADOW_STEP, DOG_HUNT, NUE_STORM, MAX_ELEPHANT_DROP, SERPENT_AMBUSH, DOMAIN);
    }

    public static List<CharacterSkill> all() {
        return List.of(
            // 编号、全名、轮盘短名、说明、颜色、消耗、冷却、形状、距离、半径、半角、伤害、每章加伤、目标数、每章加目标、减速刻数、减速等级
            new CharacterSkill(TEN_SHADOWS, "十影目录", "目录",
                "打开十种影法术目录，调服/召唤/收回全部 11 种式神与魔虚罗（不消耗咒力）。",
                0xFF5A6B7A, 0, 10, CharacterSkill.Shape.BURST, 8.0, 1.0, 180, 0, 0, 32, 0, 0, 0),
            new CharacterSkill(SHADOW_STEP, "潜影瞬袭", "潜影",
                "潜入漆黑液态影渊瞬移切入敌背（最远18格），现身炸开8道影刺造成24伤害，并令所有在场式神立刻集火目标。",
                0xFF4578FF, 90, 80, CharacterSkill.Shape.BURST, 18.0, 5.5, 180, 24, 0, 16, 0, 40, 1),
            new CharacterSkill(DOG_HUNT, "玉犬·影狩突袭", "影狩",
                "以玉犬浑之力挥出三重黑金破甲影爪（无视65%护甲，32伤害+流血），并令在场玉犬影传至目标身侧同步扑杀。",
                0xFFE6C86E, 130, 120, CharacterSkill.Shape.CONE, 14.0, 5.0, 55, 32, 0, 12, 0, 0, 0),
            new CharacterSkill(NUE_STORM, "鵺·雷降风暴", "雷降",
                "召唤鵺影掠空，在目标区域（半径10格）接连轰下5道苍白电紫立体天雷柱，造成高额雷击与强力麻痹。",
                0xFF9EBCFF, 180, 160, CharacterSkill.Shape.BURST, 26.0, 8.0, 180, 38, 0, 16, 0, 60, 2),
            new CharacterSkill(MAX_ELEPHANT_DROP, "满象·万象重压", "重压",
                "于高空撕裂影渊降下满象虚影万钧砸地，引爆半径11格地震级冲击波与360°高压水瀑巨浪（48伤害+强击飞）。",
                0xFF38B8FF, 240, 220, CharacterSkill.Shape.BURST, 24.0, 8.0, 180, 48, 0, 24, 0, 60, 2),
            new CharacterSkill(SERPENT_AMBUSH, "大蛇·破土影缚", "大蛇",
                "在敌足下铺开漆黑影潭，大蛇破土冲天绞杀（半径7.5格，34伤害+高抛+2.5秒影链禁锢与剧毒）。",
                0xFF8A52FF, 170, 180, CharacterSkill.Shape.BURST, 22.0, 7.5, 180, 34, 0, 16, 0, 50, 4),
            new CharacterSkill(DOMAIN, "领域展开·嵌合暗翳庭", "暗翳庭",
                "结印展开半径22格、持续20秒的漆黑液态影海：自身获影渊庇护且十影冷却减半，域内敌人深陷影沼并遭影刺与虚影式神轮番猛攻。",
                0xFF283C9E, 320, 900, CharacterSkill.Shape.BURST, 22.0, 1.0, 180, 0, 0, 32, 0, 0, 0)
        );
    }

    private MegumiSkills() {}
}
