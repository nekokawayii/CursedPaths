package character.shinjuku;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

/**
 * 阶段 8 结束后保留的五条悟腰斩遗体实体。
 * 永久留存场景、无 AI、免疫常规伤害与推挤、持续散发微弱血痕与无下限咒力残渣粒子。
 */
public class GojoBisectedCorpseEntity extends Mob {
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.65f, 0.03f, 0.05f), 0.9f);
    private static final DustParticleOptions CURSED_RESIDUE = new DustParticleOptions(new Vector3f(0.35f, 0.72f, 1.0f), 0.75f);

    public GojoBisectedCorpseEntity(EntityType<? extends Mob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoAi(true);
        setInvulnerable(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
            .add(Attributes.MAX_HEALTH, 20.0)
            .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(0, getDeltaMovement().y < 0 ? getDeltaMovement().y : 0, 0);
        if (level() instanceof ServerLevel sl && tickCount % 8 == 0) {
            sl.sendParticles(BLOOD, getX(), getY() + 0.12, getZ(), 2, 0.35, 0.04, 0.35, 0.0);
            if (tickCount % 16 == 0) {
                sl.sendParticles(CURSED_RESIDUE, getX(), getY() + 0.22, getZ(), 2, 0.45, 0.12, 0.45, 0.01);
            }
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurt(source, amount);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean attackable() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }
}
