package character.shinjuku;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/**
 * 新宿决战持久化状态与单场战斗实例数据（服务端 SavedData）。
 * 保存已触发过的角色对子（防重复触发）以及当前阶段、法轮、封域、断臂、脑损伤等关键状态。
 */
public final class ShinjukuState extends SavedData {
    private static final String DATA_NAME = "shinjuku_gojo_sukuna_battles";

    public static final class Battle {
        public final UUID battleId;
        public final UUID sukunaId;
        public final UUID gojoId;

        /** 当前阶段 1..8（0 表示未开始，9 表示已结束）。 */
        public int phase = 1;
        /** 阶段内子步骤索引。 */
        public int subStep = 0;
        /** 当前子步骤已运行刻数。 */
        public int stepTicks = 0;
        /** 整场战斗总刻数。 */
        public int totalTicks = 0;

        /** 战斗中心坐标（用于领域展开、篮球压缩、高空茈定位）。 */
        public Vec3 arenaCenter = Vec3.ZERO;

        /** 关键剧情状态 */
        public int wheelTurns = 0;               // 法轮转数 0..4
        public int wheelAdaptProgress = 0;       // 当前这一转的受「苍」累计进度
        public boolean wheelVisible = false;     // 宿傩头顶是否显现法轮
        public boolean wheelBlack = false;       // 领域展延开启 → 法轮变黑并暂停适应
        public boolean wheelDropped = false;     // 第 4 转坠地完成
        public boolean mahoragaSecondAdapt = false; // 第二次适应（解锁远程飞翔斩击）

        public boolean gojoDomainSealed = false;     // 阶段 4 后双双封域
        public boolean sukunaDomainSealed = false;
        public int gojoBrainDamageCount = 0;         // 五条悟反转治脑次数
        public boolean sukunaBrainDamaged = false;   // 宿傩吃下 0.01 秒无量空处脑损伤

        public boolean gojoRightArmLost = false;     // 阶段 6 断右臂 / 阶段 7 黑闪再生
        public boolean sukunaArmLost = false;        // 阶段 7 无限制茈重创断臂
        public boolean sukunaRctLost = false;        // 阶段 7 失去反转术式与领域

        public boolean domainActive = false;         // 当前是否处于领域战可视化状态
        public int domainVisualMode = 0;             // 0=无, 1=双领域对撞, 2=外强内弱, 3=极大扩张, 4=篮球压缩
        public int tinyDomainTicksLeft = 0;          // 极小领域战剩余观演刻数（1200 -> 0）

        public UUID mahoragaId = null;
        public UUID agitoId = null;
        public long shrineOpenTick = 0L;
        public long skyBlueOrbId = 0L;
        public boolean fusionTriggered = false;
        public boolean finished = false;

        public Battle(UUID battleId, UUID sukunaId, UUID gojoId, Vec3 center) {
            this.battleId = battleId;
            this.sukunaId = sukunaId;
            this.gojoId = gojoId;
            this.arenaCenter = center;
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("BattleId", battleId);
            t.putUUID("SukunaId", sukunaId);
            t.putUUID("GojoId", gojoId);
            t.putInt("Phase", phase);
            t.putInt("SubStep", subStep);
            t.putInt("StepTicks", stepTicks);
            t.putInt("TotalTicks", totalTicks);
            t.putDouble("Cx", arenaCenter.x);
            t.putDouble("Cy", arenaCenter.y);
            t.putDouble("Cz", arenaCenter.z);
            t.putInt("WheelTurns", wheelTurns);
            t.putInt("WheelAdaptProgress", wheelAdaptProgress);
            t.putBoolean("WheelVisible", wheelVisible);
            t.putBoolean("WheelBlack", wheelBlack);
            t.putBoolean("WheelDropped", wheelDropped);
            t.putBoolean("MahoSecondAdapt", mahoragaSecondAdapt);
            t.putBoolean("GojoDomainSealed", gojoDomainSealed);
            t.putBoolean("SukunaDomainSealed", sukunaDomainSealed);
            t.putInt("GojoBrainDamageCount", gojoBrainDamageCount);
            t.putBoolean("SukunaBrainDamaged", sukunaBrainDamaged);
            t.putBoolean("GojoRightArmLost", gojoRightArmLost);
            t.putBoolean("SukunaArmLost", sukunaArmLost);
            t.putBoolean("SukunaRctLost", sukunaRctLost);
            t.putBoolean("DomainActive", domainActive);
            t.putInt("DomainVisualMode", domainVisualMode);
            t.putInt("TinyDomainTicksLeft", tinyDomainTicksLeft);
            if (mahoragaId != null) t.putUUID("MahoragaId", mahoragaId);
            if (agitoId != null) t.putUUID("AgitoId", agitoId);
            t.putBoolean("Finished", finished);
            return t;
        }

        public static Battle load(CompoundTag t) {
            Battle b = new Battle(
                t.getUUID("BattleId"),
                t.getUUID("SukunaId"),
                t.getUUID("GojoId"),
                new Vec3(t.getDouble("Cx"), t.getDouble("Cy"), t.getDouble("Cz"))
            );
            b.phase = t.getInt("Phase");
            b.subStep = t.getInt("SubStep");
            b.stepTicks = t.getInt("StepTicks");
            b.totalTicks = t.getInt("TotalTicks");
            b.wheelTurns = t.getInt("WheelTurns");
            b.wheelAdaptProgress = t.getInt("WheelAdaptProgress");
            b.wheelVisible = t.getBoolean("WheelVisible");
            b.wheelBlack = t.getBoolean("WheelBlack");
            b.wheelDropped = t.getBoolean("WheelDropped");
            b.mahoragaSecondAdapt = t.getBoolean("MahoSecondAdapt");
            b.gojoDomainSealed = t.getBoolean("GojoDomainSealed");
            b.sukunaDomainSealed = t.getBoolean("SukunaDomainSealed");
            b.gojoBrainDamageCount = t.getInt("GojoBrainDamageCount");
            b.sukunaBrainDamaged = t.getBoolean("SukunaBrainDamaged");
            b.gojoRightArmLost = t.getBoolean("GojoRightArmLost");
            b.sukunaArmLost = t.getBoolean("SukunaArmLost");
            b.sukunaRctLost = t.getBoolean("SukunaRctLost");
            b.domainActive = t.getBoolean("DomainActive");
            b.domainVisualMode = t.getInt("DomainVisualMode");
            b.tinyDomainTicksLeft = t.getInt("TinyDomainTicksLeft");
            if (t.hasUUID("MahoragaId")) b.mahoragaId = t.getUUID("MahoragaId");
            if (t.hasUUID("AgitoId")) b.agitoId = t.getUUID("AgitoId");
            b.finished = t.getBoolean("Finished");
            return b;
        }
    }

    private final Map<UUID, Battle> activeBattles = new LinkedHashMap<>();
    private final Set<String> triggeredPairs = new HashSet<>();

    public static ShinjukuState get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(ShinjukuState::load, ShinjukuState::new, DATA_NAME);
    }

    public static String pairKey(UUID sukuna, UUID gojo) {
        return sukuna.toString() + "|" + gojo.toString();
    }

    public boolean hasTriggered(UUID sukuna, UUID gojo) {
        return triggeredPairs.contains(pairKey(sukuna, gojo));
    }

    public boolean isInActiveBattle(UUID entityId) {
        for (Battle b : activeBattles.values()) {
            if (!b.finished && (b.sukunaId.equals(entityId) || b.gojoId.equals(entityId))) return true;
        }
        return false;
    }

    public Battle findByEntity(UUID entityId) {
        for (Battle b : activeBattles.values()) {
            if (!b.finished && (b.sukunaId.equals(entityId) || b.gojoId.equals(entityId)
                || entityId.equals(b.mahoragaId) || entityId.equals(b.agitoId))) {
                return b;
            }
        }
        return null;
    }

    public Battle startBattle(UUID sukuna, UUID gojo, Vec3 center) {
        triggeredPairs.add(pairKey(sukuna, gojo));
        Battle b = new Battle(UUID.randomUUID(), sukuna, gojo, center);
        activeBattles.put(b.battleId, b);
        setDirty();
        return b;
    }

    public Collection<Battle> battles() {
        return activeBattles.values();
    }

    public void removeFinished() {
        if (activeBattles.values().removeIf(b -> b.finished)) {
            setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Battle b : activeBattles.values()) {
            if (!b.finished) list.add(b.save());
        }
        tag.put("Battles", list);

        ListTag pairs = new ListTag();
        for (String key : triggeredPairs) {
            CompoundTag pt = new CompoundTag();
            pt.putString("K", key);
            pairs.add(pt);
        }
        tag.put("TriggeredPairs", pairs);
        return tag;
    }

    public static ShinjukuState load(CompoundTag tag) {
        ShinjukuState state = new ShinjukuState();
        ListTag list = tag.getList("Battles", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            Battle b = Battle.load(list.getCompound(i));
            if (!b.finished) state.activeBattles.put(b.battleId, b);
        }
        ListTag pairs = tag.getList("TriggeredPairs", Tag.TAG_COMPOUND);
        for (int i = 0; i < pairs.size(); i++) {
            String k = pairs.getCompound(i).getString("K");
            if (!k.isEmpty()) state.triggeredPairs.add(k);
        }
        return state;
    }
}
