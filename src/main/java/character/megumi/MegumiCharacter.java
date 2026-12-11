package character.megumi;

import character.CharacterDefinition;
import character.CharacterDefinition.Family;
import character.CharacterDefinition.Resource;

/** 伏黑惠：十种影法术（完整影法术实战轮盘 + 十影目录界面 + 领域展开·嵌合暗翳庭）。 */
public final class MegumiCharacter {
    public static CharacterDefinition create() {
        return new CharacterDefinition(
            "megumi", "伏黑惠", "十种影法术",
            "禅院家的影术师，以漆黑影渊统御十种式神与领域「嵌合暗翳庭」。长按 N 切招、R 释放，轮盘首格或快捷键打开十影目录。",
            Family.CUSTOM, Resource.CURSED_ENERGY, 0xFF4B68A8,
            MegumiSkills.wheel(),
            MegumiStory.chapters(), MegumiStyle.config());
    }
    private MegumiCharacter() {}
}
