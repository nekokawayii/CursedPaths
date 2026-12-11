package character.megumi;

import character.CharacterConfig;
import character.CharacterConfig.*;
import java.util.LinkedHashMap;
import java.util.Map;

/** 伏黑惠的轮盘配色与开局属性（幽暗影渊 + 冰靛银辉）。 */
public final class MegumiStyle {
    public static CharacterConfig config() {
        Map<Integer, Integer> unlocks = new LinkedHashMap<>();
        for (int id : MegumiSkills.wheel()) unlocks.put(id, 0);
        return new CharacterConfig(
            new Wheel("伏黑惠", "十种影法术", 0xE60B0D16, 0xE61B2336, 0xE65C84D6, 0xB82E3B58, 0xFFE6F0FF),
            new Stats(1800, 14, 4, 8, 16),
            Stats.ZERO,
            MegumiSkills.all(),
            unlocks,
            Map.of()
        );
    }
    private MegumiStyle() {}
}
