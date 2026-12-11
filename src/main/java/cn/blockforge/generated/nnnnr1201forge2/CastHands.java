package cn.blockforge.generated.nnnnr1201forge2;

import java.util.*;
import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraft.world.InteractionHand;

/** 复用玩家皮肤与原版手臂，施法时保留盔甲、名字和其他渲染层。 */
public final class CastHands {
    private record Pose(int kind,int skill,long start,int life){}
    private static final Map<Integer,Pose> poses=new HashMap<>();
    public static void clear(){poses.clear();}
    public static void receive(Network.Effect e){var l=Minecraft.getInstance().level;if(l==null)return;if(e.life()<=0){poses.remove(e.owner());return;}poses.put(e.owner(),new Pose(e.kind(),(int)e.size(),l.getGameTime(),e.life()));}
    static void hakari(int owner,int skill,int life){var l=Minecraft.getInstance().level;if(l!=null)poses.put(owner,new Pose(-1,skill,l.getGameTime(),life));}
    private static Pose active(int id){if(FinaleClient.active(id)||DismantleMotionClient.active(id)||DismantleMotionClient.simpleDomain(id)||MeleeComboClient.active(id))return null;var mc=Minecraft.getInstance();Pose pose=poses.get(id);if(mc.level==null||pose==null)return null;if(mc.level.getGameTime()-pose.start>=pose.life){poses.remove(id);return null;}return pose;}
    public static boolean hasPose(int id){return active(id)!=null;}
    public static float sinkOffset(int id){Pose p=active(id);return p!=null&&p.kind==character.domain.DomainSealManager.FX_SEAL_POSE&&p.skill==character.domain.DomainSealManager.CODE_HAKARI?0.18f:0f;}
    public static boolean isMahitoSeal(int id){Pose p=active(id);return p!=null&&p.kind==character.domain.DomainSealManager.FX_SEAL_POSE&&p.skill==character.domain.DomainSealManager.CODE_MAHITO;}
    /** 领域结印姿态还在吗（御厨子 kind=70/size=5、无量空处 kind=71/size=7 或任意通用领域结印前摇）：本地玩家据此锁住左键空挥/攻击。 */
    public static boolean sealing(){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null)return false;
        if(character.domain.DomainIntroClient.hasSealVisual(mc.player.getId()))return true;
        Pose pose=poses.get(mc.player.getId());
        if(pose==null||mc.level.getGameTime()-pose.start>=pose.life)return false;
        return pose.kind==70&&pose.skill==5||pose.kind==71&&pose.skill==7||pose.kind==character.domain.DomainSealManager.FX_SEAL_POSE;
    }
    /** 结印期间不能攻击：连空挥一起取消（与动作锁同一套做法）。 */
    @SubscribeEvent public static void interaction(InputEvent.InteractionKeyMappingTriggered e){if(sealing()||DeathStarClient.charging()){e.setCanceled(true);e.setSwingHand(false);}}
    /** 统一交给动作绘制链，不再隐藏原模型手臂后指望 Post 事件恢复。 */
    public static boolean apply(PlayerModel<AbstractClientPlayer> m,int id){
        Pose pose=active(id);if(pose==null)return false;
        if(pose.kind==-1){
            double t=(Minecraft.getInstance().level.getGameTime()-pose.start)/(double)pose.life;
            switch(pose.skill){
                case 3001 -> {m.rightArm.xRot=-1.6f;m.rightArm.yRot=-.12f;m.leftArm.xRot=-.68f;m.body.yRot=-.26f;}
                case 3003 -> {m.leftArm.xRot=m.rightArm.xRot=-1.55f;m.leftArm.yRot=.14f;m.rightArm.yRot=-.14f;}
                case 3004 -> {m.rightArm.xRot=-.75f-(float)Math.sin(Math.PI*Math.min(1,t*1.8))*1.7f;}
                case 3005 -> {m.rightArm.xRot=-1.9f+(float)Math.min(1,t*2.8)*1.35f;m.rightArm.zRot=.47f;}
                case 3011 -> {m.leftArm.xRot=m.rightArm.xRot=-2.55f+(float)t*2.45f;m.body.xRot=(float)t*.58f;}
                default -> { }
            }
        }
        else if(BloodRules.skill(pose.skill)){
            double age=Minecraft.getInstance().level.getGameTime()-pose.start;float weight=(float)Math.sin(Math.min(1,age/Math.max(1,pose.life))*Math.PI);
            switch(pose.skill){
                case BloodRules.DEATH_STAR -> {float push=pose.life<=10?1:0;m.leftArm.xRot=m.rightArm.xRot=-1.25f-push*.35f;m.leftArm.yRot=.5f-push*.3f;m.rightArm.yRot=-.5f+push*.3f;}
                case BloodRules.BIND -> {m.body.xRot=.35f;m.rightArm.xRot=-.7f;m.rightArm.yRot=-.2f;m.leftArm.xRot=-.25f;}
                case BloodRules.RINGS,BloodRules.CANAL,BloodRules.BLADE -> {m.rightArm.xRot=-1.5f;m.rightArm.zRot=-.2f;m.leftArm.xRot=-.55f;}
                case BloodRules.THORNS -> {m.rightArm.xRot=-.3f-weight*2;m.leftArm.xRot=-.4f;}
                case BloodRules.MIST,BloodRules.WINGS,BloodRules.FLOW -> {m.leftArm.xRot=m.rightArm.xRot=-.7f;m.leftArm.zRot=-.95f;m.rightArm.zRot=.95f;}
                default -> {m.leftArm.xRot=m.rightArm.xRot=-1.25f;m.leftArm.yRot=.65f;m.rightArm.yRot=-.65f;}
            }
        }
        else if(pose.kind==character.domain.DomainSealManager.FX_SEAL_POSE){
            switch(pose.skill){
                case character.domain.DomainSealManager.CODE_JOGO -> {
                    // 盖棺铁围山：两手竖直高举、指尖交叉
                    m.leftArm.xRot=m.rightArm.xRot=-2.05f;
                    m.leftArm.yRot=0.42f;m.rightArm.yRot=-0.42f;
                    m.leftArm.zRot=-0.32f;m.rightArm.zRot=0.32f;
                    MotionPlayerGeometry.elbows(m,0.35f,0.35f);
                }
                case character.domain.DomainSealManager.CODE_HAKARI -> {
                    // 秤金次：半蹲，左手斜上、右手斜下
                    m.body.xRot=0.28f;m.head.xRot-=0.14f;
                    m.leftLeg.xRot=-0.72f;m.rightLeg.xRot=-0.72f;
                    m.leftLeg.zRot=-0.14f;m.rightLeg.zRot=0.14f;
                    MotionPlayerGeometry.knees(m,1.36f,1.36f);
                    m.leftArm.xRot=-2.18f;m.leftArm.yRot=0.30f;m.leftArm.zRot=-0.38f;
                    m.rightArm.xRot=-0.78f;m.rightArm.yRot=-0.18f;m.rightArm.zRot=0.34f;
                    MotionPlayerGeometry.elbows(m,0.35f,0.28f);
                }
                case character.domain.DomainSealManager.CODE_YUTA -> {
                    // 乙骨忧太：左手竖直，右手横在左手根部
                    m.leftArm.xRot=-2.35f;m.leftArm.yRot=0.22f;m.leftArm.zRot=-0.06f;
                    m.rightArm.xRot=-1.25f;m.rightArm.yRot=-1.15f;m.rightArm.zRot=0.15f;
                    MotionPlayerGeometry.elbows(m,0.22f,0.85f);
                }
                case character.domain.DomainSealManager.CODE_RYU -> {
                    // 石流龙：两手前伸指尖交叉
                    m.leftArm.xRot=m.rightArm.xRot=-1.52f;
                    m.leftArm.yRot=0.44f;m.rightArm.yRot=-0.44f;
                    m.leftArm.zRot=-0.08f;m.rightArm.zRot=0.08f;
                }
                case character.domain.DomainSealManager.CODE_BLOOD -> {
                    // 胀相：两手臂在胸前交叉
                    m.leftArm.xRot=m.rightArm.xRot=-1.12f;
                    m.leftArm.yRot=0.96f;m.rightArm.yRot=-0.96f;
                    m.leftArm.zRot=0.42f;m.rightArm.zRot=-0.42f;
                    MotionPlayerGeometry.elbows(m,0.72f,0.72f);
                }
                case character.domain.DomainSealManager.CODE_MAHITO -> {
                    // 真人：原双手作下方指尖交叉，另有幻化双臂渲染上方指尖交叉
                    m.leftArm.xRot=m.rightArm.xRot=-1.35f;
                    m.leftArm.yRot=0.48f;m.rightArm.yRot=-0.48f;
                    m.leftArm.zRot=-0.18f;m.rightArm.zRot=0.18f;
                    MotionPlayerGeometry.elbows(m,0.45f,0.45f);
                }
                case character.domain.DomainSealManager.CODE_KURISU -> {
                    // 来栖华：双手前伸不交叉
                    m.leftArm.xRot=m.rightArm.xRot=-1.55f;
                    m.leftArm.yRot=0f;m.rightArm.yRot=0f;
                    m.leftArm.zRot=-0.08f;m.rightArm.zRot=0.08f;
                }
                default -> {m.leftArm.xRot=m.rightArm.xRot=-1.2f;m.leftArm.yRot=.6f;m.rightArm.yRot=-.6f;}
            }
        }
        else if(pose.kind==2){m.leftArm.xRot=-1.55f;m.leftArm.yRot=.25f;m.rightArm.xRot=-1.4f;m.rightArm.yRot=-.8f;}
        else if(pose.kind==71){m.rightArm.xRot=-2.7f;m.rightArm.yRot=-.3f;}
        else if(pose.kind==70&&pose.skill==3){m.leftArm.xRot=-.3f;m.leftArm.yRot=.15f;m.rightArm.xRot=-2.4f;m.rightArm.yRot=-.25f;}
        else{m.leftArm.xRot=m.rightArm.xRot=-1.2f;m.leftArm.yRot=.6f;m.rightArm.yRot=-.6f;}
        return true;
    }
    @SubscribeEvent public static void hand(RenderHandEvent e){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.level==null)return;
        Pose pose=active(mc.player.getId());if(pose==null)return;
        float age=mc.level.getGameTime()-pose.start+e.getPartialTick();
        e.setCanceled(true);if(e.getHand()!=InteractionHand.MAIN_HAND)return;
        var ps=e.getPoseStack();var base=mc.getEntityRenderDispatcher().getRenderer(mc.player);
        if(!(base instanceof PlayerRenderer renderer)){Client.watchRenderers(mc);return;} // 渲染表被换掉时本帧不画手，绝不 NPE
        if(pose.kind==character.domain.DomainSealManager.FX_SEAL_POSE){
            renderCustomDomainHands(ps,renderer,e.getMultiBufferSource(),e.getPackedLight(),mc.player,pose.skill,e.getPartialTick());
            return;
        }
        float draw=Math.min(1,age/Math.max(1,pose.life));
        for(int side:new int[]{-1,1}){
            if(BloodRules.skill(pose.skill)&&(pose.skill==BloodRules.BIND||pose.skill==BloodRules.THORNS||pose.skill==BloodRules.CANAL)&&side<0)continue;
            if(pose.kind==71&&side<0)continue;   // 无量空处是单手印：只渲染右手
            if(pose.kind==-1&&side<0&&(pose.skill==3001||pose.skill==3004||pose.skill==3005))continue;
            ps.pushPose();
            if(pose.kind==-1){
                switch(pose.skill){
                    case 3001 -> ps.translate(.28,-.50,-.45-Math.sin(draw*Math.PI)*.33);
                    case 3003 -> ps.translate(side*.32,-.49,-.71-.25*Math.sin(draw*Math.PI));
                    case 3004 -> ps.translate(.32,-.60+.30*Math.sin(draw*Math.PI),-.69);
                    case 3005 -> ps.translate(.53,-.20-draw*.46,-.62);
                    case 3011 -> ps.translate(side*.28,-.18-draw*.67,-.69);
                    default -> { }
                }
                ps.mulPose(Axis.YP.rotationDegrees(side*-12));
                ps.mulPose(Axis.XP.rotationDegrees(-68));
            }else if(pose.kind==71){
                // 第一人称单手竖印：右手抬到屏幕正中央（x 先把右臂枢轴的 -5/16 偏移抵消掉），几乎不旋转、只轻微前倾
                // y 由 -0.5 下调到 -0.72（用户反馈"手往下一点"）：只动这一处平移，角度与第三人称一律不动
                double gojoSweep=character.domain.DomainIntroClient.sealHandTremor(mc.player.getId(),e.getPartialTick());
                ps.translate(0.375+gojoSweep,-0.72+Math.abs(gojoSweep)*0.45,-0.55);
                ps.mulPose(Axis.XP.rotationDegrees(-15));
            }else{
                if(BloodRules.skill(pose.skill)){
                    boolean spread=pose.skill==BloodRules.MIST||pose.skill==BloodRules.WINGS||pose.skill==BloodRules.FLOW;
                    double reach=pose.skill==BloodRules.THORNS?-.35+Math.sin(draw*Math.PI)*.4:pose.skill==BloodRules.BIND?-.7:-.4;
                    ps.translate(side*(spread?.55:.16),reach,pose.skill==BloodRules.DEATH_STAR&&pose.life<=10?-.72-.35*Math.sin(draw*Math.PI):-.72);ps.mulPose(Axis.YP.rotationDegrees(side*(spread?12:-28)));ps.mulPose(Axis.ZP.rotationDegrees(side*(spread?-35:28)));
                }
                else if(pose.kind==2){ps.translate(side<0?-0.42:0.32,-0.38,side<0?-0.95:-0.62+draw*0.28);ps.mulPose(Axis.YP.rotationDegrees(side<0?22:-30));ps.mulPose(Axis.ZP.rotationDegrees(side<0?-12:25));}
                else if(pose.kind==70&&pose.skill==3){ps.translate(side>0?0.32:-0.42,side>0?-0.08:-0.55,side>0?-0.7:-0.52);ps.mulPose(Axis.YP.rotationDegrees(side*-12));ps.mulPose(Axis.ZP.rotationDegrees(side>0?-20:8));}
                else {double sweep=pose.skill==5?(character.sukuna.SukunaDomainVisuals.sealHandTremor(mc.player.getId(),e.getPartialTick())+character.domain.DomainIntroClient.sealHandTremor(mc.player.getId(),e.getPartialTick())):Math.sin(draw*Math.PI)*0.18;ps.translate(side*(pose.skill==5?0.13:0.3)+sweep,-0.4+(pose.skill==5?Math.abs(sweep)*0.6:0),-0.72);ps.mulPose(Axis.YP.rotationDegrees(side*-24));ps.mulPose(Axis.ZP.rotationDegrees(side*(pose.skill==5?38:18)));}
                ps.mulPose(Axis.XP.rotationDegrees(-75));
            }
            if(side>0)renderer.renderRightHand(ps,e.getMultiBufferSource(),e.getPackedLight(),mc.player);else renderer.renderLeftHand(ps,e.getMultiBufferSource(),e.getPackedLight(),mc.player);
            ps.popPose();
        }
    }
    private static void renderCenteredArm(PoseStack ps,PlayerRenderer renderer,MultiBufferSource buffers,int light,AbstractClientPlayer player,int side,double tx,double ty,double tz,float yawDeg,float rollDeg,float pitchDeg){
        ps.pushPose();
        ps.translate(tx,ty,tz);
        ps.mulPose(Axis.YP.rotationDegrees(yawDeg));
        ps.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        ps.mulPose(Axis.XP.rotationDegrees(pitchDeg));
        ps.translate(side>0?0.375:-0.375,-0.125,0.0);
        if(side>0)renderer.renderRightHand(ps,buffers,light,player);else renderer.renderLeftHand(ps,buffers,light,player);
        ps.popPose();
    }
    private static void renderCustomDomainHands(PoseStack ps,PlayerRenderer renderer,MultiBufferSource buffers,int light,AbstractClientPlayer player,int code,float partial){
        double tremor=character.domain.DomainIntroClient.sealHandTremor(player.getId(),partial);
        switch(code){
            case character.domain.DomainSealManager.CODE_JOGO -> {
                for(int side:new int[]{-1,1}){
                    renderCenteredArm(ps,renderer,buffers,light,player,side,
                        side*0.20+tremor,-0.58+Math.abs(tremor)*0.45,-0.58+(side>0?0.012:-0.012),
                        side*6f,side*24f,-18f);
                }
            }
            case character.domain.DomainSealManager.CODE_HAKARI -> {
                // 左手斜上
                renderCenteredArm(ps,renderer,buffers,light,player,-1,
                    -0.28+tremor,-0.36+Math.abs(tremor)*0.45,-0.58,
                    -10f,-28f,-28f);
                // 右手斜下
                renderCenteredArm(ps,renderer,buffers,light,player,1,
                    0.44+tremor,-0.24+Math.abs(tremor)*0.45,-0.58,
                    8f,124f,-44f);
            }
            case character.domain.DomainSealManager.CODE_YUTA -> {
                // 左手竖直
                renderCenteredArm(ps,renderer,buffers,light,player,-1,
                    -0.05+tremor,-0.52+Math.abs(tremor)*0.45,-0.62,
                    -8f,-3f,-14f);
                // 右手横在左手根部
                renderCenteredArm(ps,renderer,buffers,light,player,1,
                    0.36+tremor,-0.26+Math.abs(tremor)*0.45,-0.56,
                    8f,88f,-14f);
            }
            case character.domain.DomainSealManager.CODE_RYU -> {
                for(int side:new int[]{-1,1}){
                    renderCenteredArm(ps,renderer,buffers,light,player,side,
                        side*0.24+tremor,-0.28+Math.abs(tremor)*0.45,-0.50+(side>0?0.012:-0.012),
                        side*26f,side*14f,-76f);
                }
            }
            case character.domain.DomainSealManager.CODE_BLOOD -> {
                for(int side:new int[]{-1,1}){
                    renderCenteredArm(ps,renderer,buffers,light,player,side,
                        side*0.34+tremor,-0.44+Math.abs(tremor)*0.45,-0.58+(side>0?0.024:-0.024),
                        side*18f,side*46f,-34f);
                }
            }
            case character.domain.DomainSealManager.CODE_MAHITO -> {
                // 下方一对：指尖交叉
                for(int side:new int[]{-1,1}){
                    renderCenteredArm(ps,renderer,buffers,light,player,side,
                        side*0.22+tremor,-0.64+Math.abs(tremor)*0.45,-0.58+(side>0?0.012:-0.012),
                        side*10f,side*26f,-20f);
                }
                // 上方幻化的另一对：在屏幕上方指尖交叉（领域开启/取消时立即随 pose 一起消失）
                for(int side:new int[]{-1,1}){
                    renderCenteredArm(ps,renderer,buffers,light,player,side,
                        side*0.22-tremor,0.64-Math.abs(tremor)*0.45,-0.58+(side>0?-0.012:0.012),
                        side*10f,180f-side*26f,-20f);
                }
            }
            case character.domain.DomainSealManager.CODE_KURISU -> {
                for(int side:new int[]{-1,1}){
                    renderCenteredArm(ps,renderer,buffers,light,player,side,
                        side*0.24+tremor,-0.28+Math.abs(tremor)*0.45,-0.52,
                        0f,side*-4f,-80f);
                }
            }
            default -> { }
        }
    }
    /** 真人开领域结印时在第三人称身上额外幻化出的另一对手臂，领域开启/取消立即消失。 */
    public static final class ExtraDomainArmsLayer extends RenderLayer<AbstractClientPlayer,PlayerModel<AbstractClientPlayer>> {
        public ExtraDomainArmsLayer(RenderLayerParent<AbstractClientPlayer,PlayerModel<AbstractClientPlayer>> parent){super(parent);}
        @Override public void render(PoseStack ps,MultiBufferSource buffers,int light,AbstractClientPlayer player,
                                     float limbSwing,float limbSwingAmount,float partial,float age,
                                     float netHeadYaw,float headPitch){
            if(!isMahitoSeal(player.getId()))return;
            PlayerModel<AbstractClientPlayer> model=getParentModel();
            var vc=buffers.getBuffer(RenderType.entityTranslucent(player.getSkinTextureLocation()));
            renderPhantomArm(ps,vc,light,model.leftArm,model.leftSleeve,true);
            renderPhantomArm(ps,vc,light,model.rightArm,model.rightSleeve,false);
        }
        private static void renderPhantomArm(PoseStack ps,com.mojang.blaze3d.vertex.VertexConsumer vc,int light,ModelPart arm,ModelPart sleeve,boolean left){
            float ox=arm.x,oy=arm.y,oz=arm.z,rx=arm.xRot,ry=arm.yRot,rz=arm.zRot;
            float sx=sleeve.x,sy=sleeve.y,sz=sleeve.z,srx=sleeve.xRot,sry=sleeve.yRot,srz=sleeve.zRot;
            ModelPart elbow=arm.hasChild("elbow")?arm.getChild("elbow"):null;
            ModelPart selbow=sleeve.hasChild("elbow")?sleeve.getChild("elbow"):null;
            float erx=elbow!=null?elbow.xRot:0f,serx=selbow!=null?selbow.xRot:0f;
            try{
                arm.x=left?6.2f:-6.2f;arm.y=-1.2f;arm.z=-0.8f;
                arm.xRot=-2.28f;arm.yRot=left?0.48f:-0.48f;arm.zRot=left?-0.32f:0.32f;
                if(elbow!=null)elbow.xRot=0.45f;
                sleeve.copyFrom(arm);
                if(selbow!=null)selbow.xRot=0.45f;
                arm.render(ps,vc,light,OverlayTexture.NO_OVERLAY,0.88f,0.82f,0.98f,0.88f);
                sleeve.render(ps,vc,light,OverlayTexture.NO_OVERLAY,0.88f,0.82f,0.98f,0.88f);
            }finally{
                arm.x=ox;arm.y=oy;arm.z=oz;arm.xRot=rx;arm.yRot=ry;arm.zRot=rz;
                sleeve.x=sx;sleeve.y=sy;sleeve.z=sz;sleeve.xRot=srx;sleeve.yRot=sry;sleeve.zRot=srz;
                if(elbow!=null)elbow.xRot=erx;
                if(selbow!=null)selbow.xRot=serx;
            }
        }
    }
}
