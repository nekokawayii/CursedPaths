package cn.blockforge.generated.nnnnr1201forge2;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** 「灶 · 最大功率 · 开」蓄力与射出期间的玩家全身动作渲染器（纯客户端，由 {@link ClientBootstrap} 显式注册）。
 *
 *  <p>四段手势与火焰形变严格同步：</p>
 *  <ol>
 *    <li>{@code 0.00..0.18}：双手胸前合拢凝聚火焰团；</li>
 *    <li>{@code 0.18..0.56}：像拉面条一样左右斜向反复拉扯 3 次，腰身随之摆动发力；</li>
 *    <li>{@code 0.56..0.76}：将拉长的火绳立起捏弯塑形为火焰长弓；</li>
 *    <li>{@code 0.76..1.00}：身体向右侧身 68°、左手笔直托弓、右手屈肘拉弦瞄准，射出后潇洒撒放收招。</li>
 *  </ol> */
public final class FurnaceMaxPoseClient {
    private static PoseRenderer normalRenderer;
    private static PoseRenderer slimRenderer;
    private static boolean rendering;

    private static PoseRenderer rendererFor(AbstractClientPlayer p) {
        if (normalRenderer == null || slimRenderer == null) {
            try {
                var ctx = EntityRendererRegistry.context(Minecraft.getInstance());
                if (ctx == null) return null;
                normalRenderer = new PoseRenderer(ctx, false);
                slimRenderer = new PoseRenderer(ctx, true);
            } catch (RuntimeException | LinkageError ex) {
                return null;
            }
        }
        return "slim".equals(p.getModelName()) ? slimRenderer : normalRenderer;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderPlayer(RenderPlayerEvent.Pre e) {
        if (rendering || !(e.getEntity() instanceof AbstractClientPlayer player)) return;
        if (!FurnaceMaxClient.posing(player.getId()) || player.isInvisible() || player.isSpectator()) return;
        var mc = Minecraft.getInstance();
        if (mc.getCameraEntity() == player && mc.options.getCameraType().isFirstPerson()) return;

        PoseRenderer renderer = rendererFor(player);
        if (renderer == null) return;

        e.setCanceled(true);
        rendering = true;
        PoseStack ps = e.getPoseStack();
        ps.pushPose();
        try {
            renderer.render(player, player.getYRot(), e.getPartialTick(), ps, e.getMultiBufferSource(), e.getPackedLight());
        } finally {
            ps.popPose();
            rendering = false;
        }
    }

    /** 蓄力各阶段的统一躯干侧转角度（弧度，>0 表示向右转体侧身使左肩朝前）。 */
    public static float bodyTurnRad(float progress, float releaseT) {
        if (releaseT >= 0.0F) {
            float hold = 1.0F - smooth01(Math.max(0.0F, (releaseT - 0.35F) / 0.65F));
            return (float)Math.toRadians(68.0) * hold;
        }
        if (progress < 0.18F) {
            return 0.0F;
        }
        if (progress < 0.56F) {
            float u = (progress - 0.18F) / 0.38F;
            return (float)Math.toRadians(14.0 * Math.sin(u * Math.PI * 3.0));
        }
        if (progress < 0.76F) {
            float m = smooth01((progress - 0.56F) / 0.20F);
            return (float)Math.toRadians(68.0 * m);
        }
        return (float)Math.toRadians(68.0);
    }

    private static float smooth01(float x) {
        float t = Mth.clamp(x, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static final class PoseRenderer extends LivingEntityRenderer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        PoseRenderer(EntityRendererProvider.Context ctx, boolean slim) {
            super(ctx, new BowModel(slim), 0.5F);
            this.layers.removeIf(l -> l instanceof HumanoidArmorLayer);
            this.addLayer(new HumanoidArmorLayer<>(this, MotionPlayerGeometry.armor(0.5F), MotionPlayerGeometry.armor(1.0F), ctx.getModelManager()));
            this.addLayer(new ItemInHandLayer<>(this, ctx.getItemInHandRenderer()));
            this.addLayer(new CapeLayer(this));
        }

        @Override
        public void render(AbstractClientPlayer p, float yaw, float partial, PoseStack ps, MultiBufferSource buffers, int light) {
            ps.pushPose();
            try {
                float lookYaw = Mth.rotLerp(partial, p.yHeadRotO, p.yHeadRot);
                float pitch = Mth.lerp(partial, p.xRotO, p.getXRot());
                float age = p.tickCount + partial;
                float progress = FurnaceMaxClient.poseProgress(p.getId(), partial);
                float releaseT = FurnaceMaxClient.releaseProgress(p.getId(), partial);
                float turnDeg = (float)Math.toDegrees(bodyTurnRad(progress, releaseT));
                float bodyYaw = lookYaw + turnDeg;
                float headYaw = lookYaw - bodyYaw;

                this.model.attackTime = 0.0F;
                this.model.riding = false;
                this.model.young = false;
                this.model.crouching = false;
                this.model.leftArmPose = this.model.rightArmPose = net.minecraft.client.model.HumanoidModel.ArmPose.EMPTY;
                this.model.setAllVisible(true);
                this.model.prepareMobModel(p, 0, 0, partial);
                this.model.setupAnim(p, 0, 0, age, headYaw, pitch);

                this.setupRotations(p, ps, age, bodyYaw, partial);
                ps.scale(-0.9375F, -0.9375F, 0.9375F);
                ps.translate(0.0, -1.501, 0.0);

                this.model.renderToBuffer(
                    ps,
                    buffers.getBuffer(RenderType.entityCutoutNoCull(this.getTextureLocation(p))),
                    light,
                    getOverlayCoords(p, 0.0F),
                    1.0F, 1.0F, 1.0F, 1.0F
                );
                for (var layer : this.layers) {
                    ps.pushPose();
                    try {
                        layer.render(ps, buffers, light, p, 0, 0, partial, age, headYaw, pitch);
                    } catch (RuntimeException | LinkageError ignored) {
                    } finally {
                        ps.popPose();
                    }
                }
            } finally {
                ps.popPose();
            }
        }

        @Override
        protected void setupRotations(AbstractClientPlayer p, PoseStack ps, float age, float bodyYaw, float partial) {
            ps.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
        }

        @Override
        public ResourceLocation getTextureLocation(AbstractClientPlayer p) {
            return TenShadowsClient.skin(p);
        }

        @Override
        protected boolean shouldShowName(AbstractClientPlayer p) {
            return false;
        }

        @Override
        public Vec3 getRenderOffset(AbstractClientPlayer p, float partial) {
            return Vec3.ZERO;
        }
    }

    private static final class BowModel extends PlayerModel<AbstractClientPlayer> {
        BowModel(boolean slim) {
            super(MotionPlayerGeometry.player(slim), slim);
        }

        @Override
        public void copyPropertiesTo(net.minecraft.client.model.HumanoidModel<AbstractClientPlayer> target) {
            super.copyPropertiesTo(target);
            MotionPlayerGeometry.knees(target, this.leftLeg.getChild("knee").xRot, this.rightLeg.getChild("knee").xRot);
            MotionPlayerGeometry.elbows(target, this.leftArm.getChild("elbow").xRot, this.rightArm.getChild("elbow").xRot);
        }

        @Override
        public void setupAnim(AbstractClientPlayer p, float limb, float amount, float age, float headYaw, float pitch) {
            super.setupAnim(p, 0, 0, age, headYaw, pitch);
            float partial = age - p.tickCount;
            float prog = FurnaceMaxClient.poseProgress(p.getId(), partial);
            float rel = FurnaceMaxClient.releaseProgress(p.getId(), partial);
            float pitchRad = Mth.clamp((float)Math.toRadians(pitch), -0.75F, 0.75F);

            // 悬空霸气微曲膝站姿
            this.leftLeg.xRot = -0.18F;
            this.rightLeg.xRot = 0.22F;
            this.leftLeg.zRot = -0.10F;
            this.rightLeg.zRot = 0.10F;
            MotionPlayerGeometry.knees(this, 0.28F, 0.22F);

            float leftElbow = 0.0F, rightElbow = 0.0F;
            if (rel >= 0.0F) {
                // 射出撒放余韵：左臂保持托弓前指，右臂向后甩开撒放
                float follow = smooth01(Math.min(1.0F, rel * 2.2F));
                this.leftArm.xRot = -1.48F + pitchRad * 0.65F;
                this.leftArm.yRot = 1.12F;
                this.leftArm.zRot = -0.12F;
                this.rightArm.xRot = -1.15F + 0.65F * follow;
                this.rightArm.yRot = -0.55F - 0.75F * follow;
                this.rightArm.zRot = 0.35F + 0.45F * follow;
                leftElbow = -0.10F;
                rightElbow = -0.45F * (1.0F - follow);
            } else if (prog < 0.18F) {
                // 阶段 1：掌心合拢凝聚火焰团（轻轻揉搓聚集）
                float f = prog / 0.18F;
                float bob = (float)Math.sin(age * 0.38F) * 0.08F;
                this.leftArm.xRot = -1.28F + bob;
                this.rightArm.xRot = -1.28F - bob;
                this.leftArm.yRot = 0.46F - 0.06F * f;
                this.rightArm.yRot = -0.46F + 0.06F * f;
                this.leftArm.zRot = 0.12F;
                this.rightArm.zRot = -0.12F;
                leftElbow = -0.48F;
                rightElbow = -0.48F;
            } else if (prog < 0.56F) {
                // 阶段 2：像拉面条一样斜向往复拉扯 3 次！
                float u = (prog - 0.18F) / 0.38F;
                int cycle = Math.min(2, (int)(u * 3.0F));
                float local = (u * 3.0F) - cycle;
                float pull = (float)Math.sin(local * Math.PI); // 0 -> 1 -> 0，第 3 次保持拉满
                if (cycle == 2 && local > 0.5F) pull = 1.0F;
                float tilt = (cycle == 0) ? 0.32F : (cycle == 1 ? -0.32F : 0.08F);

                this.leftArm.xRot = -1.22F - tilt * pull;
                this.rightArm.xRot = -1.22F + tilt * pull;
                this.leftArm.yRot = 0.42F - 1.18F * pull;   // 向左外展拉开
                this.rightArm.yRot = -0.42F + 1.18F * pull; // 向右外展拉开
                this.leftArm.zRot = -0.62F * pull;
                this.rightArm.zRot = 0.62F * pull;
                leftElbow = -0.52F * (1.0F - 0.72F * pull);
                rightElbow = -0.52F * (1.0F - 0.72F * pull);
            } else if (prog < 0.76F) {
                // 阶段 3：把拉长的火焰绳竖起捏弯塑形成火焰长弓
                float m = smooth01((prog - 0.56F) / 0.20F);
                float stroke = (float)Math.sin(m * Math.PI * 2.0F) * 0.28F;
                this.leftArm.xRot = Mth.lerp(m, -1.25F, -1.52F + pitchRad * 0.65F);
                this.leftArm.yRot = Mth.lerp(m, -0.55F, 1.15F);
                this.leftArm.zRot = Mth.lerp(m, -0.45F, -0.08F);

                this.rightArm.xRot = Mth.lerp(m, -1.20F, -1.45F + stroke);
                this.rightArm.yRot = Mth.lerp(m, 0.55F, 0.35F);
                this.rightArm.zRot = Mth.lerp(m, 0.45F, 0.20F);
                leftElbow = Mth.lerp(m, -0.25F, -0.10F);
                rightElbow = Mth.lerp(m, -0.35F, -0.95F);
            } else {
                // 阶段 4：侧身 68° 拉满火焰大弓瞄准目标！
                float d = smooth01((prog - 0.76F) / 0.24F);
                float tremor = d > 0.7F ? (float)Math.sin(age * 1.9F) * 0.025F : 0.0F;
                // 左臂朝向目标（因身体向右转了 68°，左臂向体侧+前抬约 68° 即正指准星！）
                this.leftArm.xRot = -1.52F + pitchRad * 0.72F + tremor;
                this.leftArm.yRot = 1.16F;
                this.leftArm.zRot = -0.06F;
                // 右臂屈肘拉弦贴向右颊/肩后
                this.rightArm.xRot = -1.48F + pitchRad * 0.45F - 0.08F * d;
                this.rightArm.yRot = 0.28F - 0.88F * d;
                this.rightArm.zRot = 0.22F + 0.38F * d;
                leftElbow = -0.08F;
                rightElbow = -1.15F - 0.45F * d;
            }

            MotionPlayerGeometry.elbows(this, leftElbow, rightElbow);
            this.hat.copyFrom(this.head);
            this.jacket.copyFrom(this.body);
            this.leftSleeve.copyFrom(this.leftArm);
            this.rightSleeve.copyFrom(this.rightArm);
            this.leftPants.copyFrom(this.leftLeg);
            this.rightPants.copyFrom(this.rightLeg);
        }
    }

    private FurnaceMaxPoseClient() {}
}
