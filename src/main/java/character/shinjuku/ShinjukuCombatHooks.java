package character.shinjuku;

import cn.blockforge.generated.nnnnr1201forge2.SkillDestruction;
import cn.blockforge.generated.nnnnr1201forge2.SoulJourney;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 新宿决战战斗保护与真实地形破坏辅助。
 * 1) 决战期间锁血保护：避免宿傩或五条悟在阶段 1–7 因外部干扰或数值溢出提前死亡导致剧情中断。
 * 2) 地形破坏：直接破坏非保护方块且战后不复原（尊重基岩、BlockEntity、领域方块与灵魂遗迹保护）。
 */
public final class ShinjukuCombatHooks {
    private ShinjukuCombatHooks() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDamage(LivingDamageEvent e) {
        LivingEntity entity = e.getEntity();
        if (entity.level().isClientSide) return;
        if (!entity.getPersistentData().getBoolean(ShinjukuConfig.TAG_BATTLE_ACTIVE)) return;
        if (e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        // 锁血至至少保留 15% 生命，确保完整走完 8 个剧情阶段
        float minHp = Math.max(20.0f, entity.getMaxHealth() * 0.15f);
        if (entity.getHealth() - e.getAmount() < minHp) {
            e.setAmount(Math.max(0.0f, entity.getHealth() - minHp));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent e) {
        LivingEntity entity = e.getEntity();
        if (entity.level().isClientSide) return;
        if (!entity.getPersistentData().getBoolean(ShinjukuConfig.TAG_BATTLE_ACTIVE)) return;
        if (e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        e.setCanceled(true);
        entity.setHealth(Math.max(20.0f, entity.getMaxHealth() * 0.15f));
    }

    /**
     * 安全破坏球形区域内方块（战后不复原）。
     * 尊重不可破坏方块（基岩等）、方块实体（箱子/告示牌）、领域方块与灵魂遗迹保护。
     */
    public static void destroySphere(ServerLevel level, LivingEntity breaker, Vec3 center, double radius, int maxBlocks) {
        int r = (int) Math.ceil(radius);
        double r2 = radius * radius;
        BlockPos origin = BlockPos.containing(center);
        int broken = 0;
        for (int dx = -r; dx <= r && broken < maxBlocks; dx++) {
            for (int dy = -r; dy <= r && broken < maxBlocks; dy++) {
                for (int dz = -r; dz <= r && broken < maxBlocks; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    BlockPos pos = origin.offset(dx, dy, dz);
                    if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) continue;
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir() || state.getDestroySpeed(level, pos) < 0 || state.hasBlockEntity()) continue;
                    if (SoulJourney.protectedBlock(level, pos) || SkillDestruction.domainBlock(level, pos)) continue;
                    level.destroyBlock(pos, false, breaker);
                    broken++;
                }
            }
        }
    }

    /** 沿射线走廊破坏方块（如 200% 茈、解斩大楼、满象穿血等）。 */
    public static void destroyLine(ServerLevel level, LivingEntity breaker, Vec3 from, Vec3 to, double radius, int maxBlocks) {
        double dist = from.distanceTo(to);
        int steps = Math.max(1, (int) Math.ceil(dist / Math.max(1.0, radius * 0.7)));
        int perStep = Math.max(8, maxBlocks / steps);
        for (int i = 0; i <= steps; i++) {
            Vec3 p = from.lerp(to, i / (double) steps);
            destroySphere(level, breaker, p, radius, perStep);
        }
    }
}
