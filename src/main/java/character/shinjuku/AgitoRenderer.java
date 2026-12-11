package character.shinjuku;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

/**
 * 嵌合兽·颚吐渲染器：按用户确认方案复用原版僵尸模型与贴图，放大体型。
 */
public final class AgitoRenderer extends HumanoidMobRenderer<AgitoEntity, HumanoidModel<AgitoEntity>> {
    private static final ResourceLocation ZOMBIE_TEX = new ResourceLocation("minecraft", "textures/entity/zombie/zombie.png");

    public AgitoRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE)), 0.7f);
    }

    @Override
    public ResourceLocation getTextureLocation(AgitoEntity entity) {
        return ZOMBIE_TEX;
    }

    @Override
    protected void scale(AgitoEntity entity, PoseStack poses, float partialTick) {
        poses.scale(1.35f, 1.35f, 1.35f);
    }
}
