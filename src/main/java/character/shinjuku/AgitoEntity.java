package character.shinjuku;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;

/**
 * 嵌合兽·颚吐（阶段 6：以「鵺」为主体融合大蛇、圆鹿、虎葬召唤）。
 * 渲染侧复用僵尸骨架模型并放大、叠加雷电/再生粒子；具备圆鹿自动再生与大蛇尾断尾状态。
 */
public class AgitoEntity extends Monster {
    private static final EntityDataAccessor<Boolean> TAIL_SEVERED =
        SynchedEntityData.defineId(AgitoEntity.class, EntityDataSerializers.BOOLEAN);

    public AgitoEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, 450.0)
            .add(Attributes.ATTACK_DAMAGE, 12.0)
            .add(Attributes.MOVEMENT_SPEED, 0.36)
            .add(Attributes.FOLLOW_RANGE, 64.0)
            .add(Attributes.KNOCKBACK_RESISTANCE, 0.6);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(TAIL_SEVERED, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.35, true));
    }

    public boolean isTailSevered() {
        return entityData.get(TAIL_SEVERED);
    }

    public void setTailSevered(boolean severed) {
        entityData.set(TAIL_SEVERED, severed);
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel sl && isAlive()) {
            // 圆鹿再生机制：未断尾时快速回血并散发治疗/雷电粒子
            if (!isTailSevered() && tickCount % 10 == 0 && getHealth() < getMaxHealth()) {
                heal(8.0f);
                sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 1.4, getZ(), 4, 0.4, 0.6, 0.4, 0.02);
            }
            if (tickCount % 6 == 0) {
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1.5, getZ(), 3, 0.45, 0.6, 0.45, 0.05);
            }
        }
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }
}
