package character.yuki;

import character.CharacterDefinition;
import character.CharacterDefinition.Family;
import character.CharacterDefinition.Resource;
import java.util.List;

/**
 * 九十九由基：特级咒术师，术式「星之怒」与式神「凰轮」。
 * <p>给自身与式神叠加不拖累行动的假想质量：近身碎星拳与天崩重轰、凰轮三形态（长鞭/陨星踢/重压缠缚）、质量坍缩黑洞与领域「星轨坠亡」。
 */
public final class YukiCharacter {
    public static CharacterDefinition create() {
        return new CharacterDefinition(
            "yuki", "九十九由基", "星之怒",
            "特级咒术师。向自身与式神「凰轮」赋予不降移速的假想质量：碎星拳、凰轮三形态（长鞭/陨星踢/缠缚）、天崩重轰、质量坍缩黑洞与星轨坠亡。",
            Family.CUSTOM, Resource.CURSED_ENERGY, 0xFFFFC46B,
            List.of(
                YukiSkills.STAR_FIST,
                YukiSkills.GARUDA_WHIP,
                YukiSkills.GARUDA_KICK,
                YukiSkills.GARUDA_BIND,
                YukiSkills.VIRTUAL_MASS,
                YukiSkills.HEAVEN_BREAKER,
                YukiSkills.BLACK_HOLE,
                YukiSkills.DOMAIN
            ),
            YukiStory.chapters(), YukiStyle.config());
    }

    private YukiCharacter() {}
}
