package cn.blockforge.generated.nnnnr1201forge2;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** 魔虚罗渲染：原始 bbmodel + 完全适应后的免疫光环。
 *  光环颜色与纹样按攻击类型区分（斩击=白刀纹、火焰=赤火纹、徒手=白水纹…），玩家据此判断还剩几种类型可用。
 *
 *  <p><b>法轮不给魔虚罗本体</b>：它是召唤者头顶的东西（见 {@link MahoragaWheelRenderer}），
 *  每受击 6 次转 1 格、转满 4 格完全适应。</p> */
public final class MahoragaRenderer<T extends MahoragaEntity> extends EntityRenderer<T> {
    private static final BbModel BODY=new BbModel("mahoraga","mahoraga");
    private static final BbModel WHEEL=new BbModel("mahoraga_wheel","mahoraga_wheel");
    private static final java.util.Map<MahoragaEntity,float[]> turns=new java.util.WeakHashMap<>();
    private static final ResourceLocation RING=new ResourceLocation("jujutsu_kaisen_cursed_paths","textures/effect/ring.png");
    private static final ResourceLocation STREAK=new ResourceLocation("jujutsu_kaisen_cursed_paths","textures/effect/streak.png");
    /** 模型高 3.69 格。 */
    private static final float MODEL_HEIGHT=3.69f;
    public MahoragaRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=1.7f;}
    @Override public ResourceLocation getTextureLocation(T entity){return new ResourceLocation("jujutsu_kaisen_cursed_paths","textures/entity/mahoraga_0.png");}
    @Override public boolean shouldRender(T entity,net.minecraft.client.renderer.culling.Frustum frustum,double x,double y,double z){return frustum.isVisible(entity.getBoundingBox().inflate(9));}
    @Override public void render(T entity,float yaw,float partial,PoseStack ps,MultiBufferSource buffers,int light){
        float age=entity.tickCount+partial;
        ps.pushPose();ps.mulPose(Axis.YP.rotationDegrees(180-yaw));
        // 断界裂斩蓄力期间叠加轻微白金神辉提示，其余保持原色
        boolean chargingWorld=entity.action()==MahoragaEntity.ACT_WORLD_SLASH&&entity.actionAge()<23;
        float glow=chargingWorld?0.12f+0.10f*(float)Math.sin(age*0.65f):0f;
        BODY.render(ps,buffers,chargingWorld?15728880:light,animationOf(entity),secondsOf(entity,age,partial),1,Math.min(1,1-glow*0.2f),Math.min(1,1-glow*0.45f),1);
        ps.popPose();
        int stage=entity.adaptStage();
        float state=entity.wheelCells()+Integer.bitCount(entity.ownMask())+stage*2;float[] turn=turns.computeIfAbsent(entity,k->new float[]{state,age,0});
        if(turn[0]!=state){turn[0]=state;turn[1]=age;turn[2]+=90;}
        float spinRate=stage>=2?1.25f:(stage==1?0.80f:0.45f);
        float phase=Math.min(1,Math.max(0,(age-turn[1])/16)),angle=age*spinRate+turn[2]-90*(1-phase)*(1-phase);
        float pulseScale=1.5f+(phase<1?0.38f*(float)Math.sin(phase*Math.PI):0f);
        float wr=1f,wg=stage>=2?0.96f:(phase<1?0.98f:0.80f),wb=stage>=2?0.72f:(phase<1?0.76f:0.32f);
        ps.pushPose();ps.translate(0,entity.getBbHeight()+.38,0);ps.mulPose(Axis.XP.rotationDegrees(-90));ps.mulPose(Axis.ZP.rotationDegrees(angle));ps.scale(pulseScale,pulseScale,pulseScale);
        WHEEL.render(ps,buffers,15728880,"spin",0,wr,wg,wb,1);ps.popPose();
        super.render(entity,yaw,partial,ps,buffers,light);
    }
    /** 完全适应的类型数（免疫光环个数）。 */
    public static int adaptedCount(MahoragaEntity entity){return Integer.bitCount(entity.immuneMask());}
    /** 动画只跟**攻击动作**走：法轮转动是叠加在头顶的表现，不再抢占动画、也不再让本体定住。 */
    private static <T extends MahoragaEntity> String animationOf(T entity){
        return switch(entity.action()){
            case MahoragaEntity.ACT_EMERGE->"emerge";
            case MahoragaEntity.ACT_CLEAVE->"cleave";
            case MahoragaEntity.ACT_SWEEP->"sweep";
            case MahoragaEntity.ACT_SLAM->"slam";
            case MahoragaEntity.ACT_THRUST->"thrust";
            case MahoragaEntity.ACT_LEAP->entity.leapAirborne()&&entity.actionAge()>12?"fall":"leap";
            case MahoragaEntity.ACT_RUSH_COMBO->"rush_combo";
            case MahoragaEntity.ACT_SWORD_WAVE->"sword_wave";
            case MahoragaEntity.ACT_WHEEL_PULSE->"wheel_pulse";
            case MahoragaEntity.ACT_BARRAGE->"barrage";
            case MahoragaEntity.ACT_WORLD_SLASH->"world_slash";
            default->far(entity)?"sprint":moving(entity)?"walk":"idle";
        };
    }
    private static <T extends MahoragaEntity> boolean far(T entity){
        LivingEntity target=entity.getTarget();
        return target!=null&&entity.distanceToSqr(target)>36;
    }
    private static <T extends MahoragaEntity> boolean moving(T entity){return entity.getDeltaMovement().horizontalDistanceSqr()>1.0e-4;}
    private static <T extends MahoragaEntity> float secondsOf(T entity,float age,float partial){
        float actSec=(entity.actionAge()+partial)/20f;
        return switch(entity.action()){
            case MahoragaEntity.ACT_EMERGE->Math.min(3f,actSec);
            case MahoragaEntity.ACT_CLEAVE,MahoragaEntity.ACT_SWEEP,MahoragaEntity.ACT_SLAM,MahoragaEntity.ACT_THRUST->Math.min(1.2f,actSec);
            case MahoragaEntity.ACT_LEAP->entity.leapAirborne()&&entity.actionAge()>12?Math.min(1f,(entity.actionAge()-12+partial)/20f):Math.min(1f,actSec);
            case MahoragaEntity.ACT_RUSH_COMBO->Math.min(1.4f,actSec);
            case MahoragaEntity.ACT_SWORD_WAVE->Math.min(1.25f,actSec);
            case MahoragaEntity.ACT_WHEEL_PULSE->Math.min(1.35f,actSec);
            case MahoragaEntity.ACT_BARRAGE->Math.min(1.65f,actSec);
            case MahoragaEntity.ACT_WORLD_SLASH->Math.min(1.85f,actSec);
            default->age/20f;
        };
    }
}
