package character.shinjuku;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * 五条悟腰斩遗体自定义渲染器：
 * 复用五条悟贴图与玩家骨架，分离渲染倒地的上半身（头+躯干+双臂）与下半身（双腿），呈现被「斩断世界的斩击」腰斩后的遗体。
 */
public final class GojoBisectedCorpseRenderer extends EntityRenderer<GojoBisectedCorpseEntity> {
    private static final ResourceLocation GOJO_SKIN =
        new ResourceLocation("jujutsu_kaisen_cursed_paths", "textures/entity/gojo.png");
    private final PlayerModel<GojoBisectedCorpseEntity> model;

    public GojoBisectedCorpseRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.model = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        this.shadowRadius = 0.0f;
    }

    @Override
    public ResourceLocation getTextureLocation(GojoBisectedCorpseEntity entity) {
        return GOJO_SKIN;
    }

    @Override
    public void render(GojoBisectedCorpseEntity entity, float entityYaw, float partialTick,
                       PoseStack ps, MultiBufferSource buffers, int packedLight) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(GOJO_SKIN));
        int overlay = OverlayTexture.NO_OVERLAY;

        // 重置姿势
        model.setAllVisible(false);
        model.head.setRotation(0.08f, 0.12f, 0.0f);
        model.hat.copyFrom(model.head);
        model.body.setRotation(0.0f, 0.0f, 0.0f);
        model.jacket.copyFrom(model.body);
        model.leftArm.setRotation(-0.15f, 0.0f, -0.35f);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightArm.setRotation(-0.12f, 0.0f, 0.42f);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftLeg.setRotation(0.05f, 0.0f, -0.08f);
        model.leftPants.copyFrom(model.leftLeg);
        model.rightLeg.setRotation(-0.04f, 0.0f, 0.09f);
        model.rightPants.copyFrom(model.rightLeg);

        // 1. 渲染倒地分离的上半身（向一侧错开约 0.55 格，仰面平躺）
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(180.0f - entityYaw));
        ps.translate(0.0, 0.18, 0.42);
        ps.mulPose(Axis.XP.rotationDegrees(-90.0f));
        ps.scale(-1.0f, -1.0f, 1.0f);
        ps.translate(0.0, -0.75, 0.0);
        model.head.render(ps, vc, packedLight, overlay, 1.0f, 0.96f, 0.96f, 1.0f);
        model.hat.render(ps, vc, packedLight, overlay, 1.0f, 0.96f, 0.96f, 1.0f);
        model.body.render(ps, vc, packedLight, overlay, 1.0f, 0.92f, 0.92f, 1.0f);
        model.jacket.render(ps, vc, packedLight, overlay, 1.0f, 0.92f, 0.92f, 1.0f);
        model.leftArm.render(ps, vc, packedLight, overlay, 1.0f, 0.94f, 0.94f, 1.0f);
        model.leftSleeve.render(ps, vc, packedLight, overlay, 1.0f, 0.94f, 0.94f, 1.0f);
        model.rightArm.render(ps, vc, packedLight, overlay, 1.0f, 0.94f, 0.94f, 1.0f);
        model.rightSleeve.render(ps, vc, packedLight, overlay, 1.0f, 0.94f, 0.94f, 1.0f);
        ps.popPose();

        // 2. 渲染被腰斩分离的下半身（留在原位略偏后，与上半身形成清晰断口）
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(180.0f - entityYaw + 14.0f));
        ps.translate(0.08, 0.16, -0.45);
        ps.mulPose(Axis.XP.rotationDegrees(-90.0f));
        ps.scale(-1.0f, -1.0f, 1.0f);
        ps.translate(0.0, -0.75, 0.0);
        model.leftLeg.render(ps, vc, packedLight, overlay, 0.95f, 0.90f, 0.90f, 1.0f);
        model.leftPants.render(ps, vc, packedLight, overlay, 0.95f, 0.90f, 0.90f, 1.0f);
        model.rightLeg.render(ps, vc, packedLight, overlay, 0.95f, 0.90f, 0.90f, 1.0f);
        model.rightPants.render(ps, vc, packedLight, overlay, 0.95f, 0.90f, 0.90f, 1.0f);
        ps.popPose();

        super.render(entity, entityYaw, partialTick, ps, buffers, packedLight);
    }
}
