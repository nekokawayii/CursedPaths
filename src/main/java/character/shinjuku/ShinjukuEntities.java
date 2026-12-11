package character.shinjuku;

import cn.blockforge.generated.nnnnr1201forge2.Content;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.RegistryObject;

/**
 * 新宿决战专属实体注册（复用 Content.ENTITIES，避免手改生成包核心实体逻辑）。
 */
public final class ShinjukuEntities {
    private ShinjukuEntities() {}

    public static final RegistryObject<EntityType<AgitoEntity>> AGITO = Content.ENTITIES.register(
        "shinjuku_agito",
        () -> EntityType.Builder.of(AgitoEntity::new, MobCategory.MONSTER)
            .sized(1.1f, 2.5f)
            .clientTrackingRange(10)
            .build("shinjuku_agito")
    );

    public static final RegistryObject<EntityType<GojoBisectedCorpseEntity>> GOJO_CORPSE = Content.ENTITIES.register(
        "shinjuku_gojo_corpse",
        () -> EntityType.Builder.of(GojoBisectedCorpseEntity::new, MobCategory.MISC)
            .sized(1.4f, 0.55f)
            .clientTrackingRange(10)
            .build("shinjuku_gojo_corpse")
    );

    public static void init(IEventBus modBus) {
        modBus.addListener(ShinjukuEntities::attributes);
    }

    private static void attributes(EntityAttributeCreationEvent e) {
        e.put(AGITO.get(), AgitoEntity.createAttributes().build());
        e.put(GOJO_CORPSE.get(), GojoBisectedCorpseEntity.createAttributes().build());
    }
}
