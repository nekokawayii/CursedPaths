package cn.blockforge.generated.nnnnr1201forge2;

import character.kurisu.KurisuFx;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import java.util.ArrayList;
import java.util.List;

/**
 * 来栖华重做特效的自绘层（除光剑、领域、号角、剥夺洗礼外的所有场景）。
 * <p>手动在 {@code ClientBootstrap} 注册到游戏总线，禁止加 {@code @Mod.EventBusSubscriber}。
 */
public final class KurisuSkillRender {
    private static final String NS="jujutsu_kaisen_cursed_paths";
    private static final ResourceLocation GLOW=new ResourceLocation(NS,"textures/effect/glow.png");
    private static final ResourceLocation STREAK=new ResourceLocation(NS,"textures/effect/streak.png");
    private static final ResourceLocation RING=new ResourceLocation(NS,"textures/effect/ring.png");
    private static final ResourceLocation FEATHER=new ResourceLocation(NS,"textures/effect/feather.png");
    private static final ResourceLocation SIGIL=new ResourceLocation(NS,"textures/effect/sigil.png");
    private static final ResourceLocation FLAME_TEX=new ResourceLocation(NS,"textures/effect/flame.png");
    private static final ResourceLocation DUST=new ResourceLocation(NS,"textures/effect/dust.png");
    private static final ResourceLocation RUNE1=new ResourceLocation(NS,"textures/effect/rune1.png");
    private static final ResourceLocation RUNE2=new ResourceLocation(NS,"textures/effect/rune2.png");
    private static final ResourceLocation RUNE3=new ResourceLocation(NS,"textures/effect/rune3.png");
    private static final ResourceLocation[] RUNES={RUNE1,RUNE2,RUNE3};

    private static final int GOLD=0xFFD77A, WHITE=0xFFF6D8, AMBER=0xFFE9A8, PURE_WHITE=0xFFFFFF;
    private record Scene(int kind, Vec3 at, Vec3 dir, long born, int life, float size, int owner, long target) {}
    private static final List<Scene> SCENES=new ArrayList<>();
    private static long darkStart, darkUntil;

    public static void spawn(Network.Effect e){
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        long now=mc.level.getGameTime();
        int k=e.kind();
        if(k==KurisuFx.SUPPER_MARK&&e.size()>=32){
            KurisuDomainRender.whiteSky(Math.max(20,e.life())+20);
            return;
        }
        if(SCENES.size()>=220)SCENES.remove(0);
        Vec3 at=e.position();
        Vec3 dir=e.direction()==null||e.direction().lengthSqr()<1e-6?new Vec3(0,0,1):e.direction().normalize();
        SCENES.add(new Scene(k,at,dir,now,Math.max(4,e.life()),e.size(),e.owner(),e.seed()));

        KurisuPhoton.combat(k,at,dir,Math.max(8,e.life()),e.size());

        // 附加原版音效与客户端视觉联动
        switch(k){
            case KurisuFx.GATE -> playVanilla(SoundEvents.BELL_BLOCK,at,0.9f,0.6f);
            case KurisuFx.GATE_EAT -> playVanilla(SoundEvents.BELL_BLOCK,at,0.85f,0.5f);
            case KurisuFx.SWORD_HIT -> playMod("kurisu_sword_hit",at);
            case KurisuFx.THUNDER -> {
                playVanilla(SoundEvents.LIGHTNING_BOLT_THUNDER,at,1.0f,1.4f);
                if(mc.player!=null&&mc.player.distanceToSqr(at)<=64*64){
                    darkStart=now;
                    darkUntil=now+24;
                }
            }
            case KurisuFx.EXECUTE -> {
                playVanilla(SoundEvents.GLASS_BREAK,at,0.9f,0.6f);
                playVanilla(SoundEvents.ENDER_EYE_DEATH,at,0.6f,0.5f);
            }
            case KurisuFx.SUPPER_BLAST -> playVanilla(SoundEvents.AMETHYST_BLOCK_BREAK,at,1.0f,0.8f);
            default -> {}
        }
    }

    public static void clear(){
        SCENES.clear();
        darkStart=0;
        darkUntil=0;
    }

    private static void playVanilla(SoundEvent ev,Vec3 at,float vol,float pitch){
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(
            ev.getLocation(),SoundSource.PLAYERS,vol,pitch,SoundInstance.createUnseededRandom(),
            false,0,SoundInstance.Attenuation.LINEAR,at.x,at.y,at.z,false));
    }
    private static void playMod(String id,Vec3 at){
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(
            SoundEvent.createVariableRangeEvent(new ResourceLocation(NS,id)).getLocation(),
            SoundSource.PLAYERS,1f,1f,SoundInstance.createUnseededRandom(),
            false,0,SoundInstance.Attenuation.LINEAR,at.x,at.y,at.z,false));
    }

    // ---------------------------------------------------------------- 天空瞬间阴暗（落雷）
    @SubscribeEvent public static void fogColor(ViewportEvent.ComputeFogColor e){
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        float f=darkFactor(mc.level.getGameTime());
        if(f<=0.01f)return;
        float mul=1f-0.65f*f;
        e.setRed(e.getRed()*mul);
        e.setGreen(e.getGreen()*mul);
        e.setBlue(e.getBlue()*mul);
    }

    @SubscribeEvent public static void overlayDark(RenderGuiEvent.Pre e){
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        float f=darkFactor(mc.level.getGameTime());
        if(f<=0.01f)return;
        int alpha=(int)(90*f);
        GuiGraphics g=e.getGuiGraphics();
        g.fill(0,0,g.guiWidth(),g.guiHeight(),alpha<<24);
    }

    private static float darkFactor(long now){
        if(now>=darkUntil)return 0f;
        float in=Math.min(1f,(now-darkStart)/8f);
        float out=Math.min(1f,(darkUntil-now)/12f);
        return Math.max(0f,Math.min(in,out));
    }

    // ---------------------------------------------------------------- 世界渲染
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        long now=mc.level.getGameTime();
        SCENES.removeIf(s->now-s.born()>=s.life());
        if(SCENES.isEmpty())return;

        Vec3 cam=e.getCamera().getPosition();
        float partial=e.getPartialTick();
        PoseStack ps=e.getPoseStack();
        ps.pushPose();
        ps.translate(-cam.x,-cam.y,-cam.z);
        Matrix4f m=ps.last().pose();
        List<Scene> list=List.copyOf(SCENES);

        // Pass 1：普通 Alpha 混合（黑烟）
        renderAlphaPass(m,mc,list,now,partial,cam);
        // Pass 2：加法混合纯色（光柱/闪电/碎裂碎片/十字轮廓）
        renderAdditiveColorPass(m,mc,list,now,partial,cam);
        // Pass 3：加法混合贴图（按贴图分批绘制）
        renderAdditiveTexPass(m,mc,list,now,partial,cam);
        // Pass 4：「罪」字世界空间字体
        renderSinTextPass(ps,mc,list,now,partial);

        ps.popPose();
    }

    private static void renderAlphaPass(Matrix4f m,Minecraft mc,List<Scene> list,long now,float partial,Vec3 cam){
        boolean hasSmoke=false;
        for(Scene s:list)if(s.kind()==KurisuFx.SIN_SMOKE){hasSmoke=true;break;}
        if(!hasSmoke)return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor(1,1,1,1);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0,DUST);
        BufferBuilder b=Tesselator.getInstance().getBuilder();
        try{
            b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            for(Scene s:list){
                if(s.kind()!=KurisuFx.SIN_SMOKE)continue;
                Vec3 at=resolvePos(mc,s,partial);
                double age=(now-s.born())+partial;
                double t=Math.max(0,Math.min(1,age/s.life()));
                for(int i=0;i<6;i++){
                    double phase=(t+i*0.16)%1.0;
                    double ang=i*1.05+age*0.07;
                    double rad=0.22+phase*0.35;
                    Vec3 p=at.add(Math.cos(ang)*rad,-0.3+phase*1.5,Math.sin(ang)*rad);
                    float sz=(float)(0.42+phase*0.58);
                    int a=(int)(175*Math.sin(phase*Math.PI)*(1.0-0.3*t));
                    if(a>4)billboard(b,m,p,sz,(a<<24)|0x1A0D14,cam);
                }
            }
            var mesh=b.end();
            if(mesh!=null)BufferUploader.drawWithShader(mesh);
        }catch(Throwable t){
            try{b.endOrDiscardIfEmpty();}catch(Throwable ignored){}
        }finally{
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1,1,1,1);
        }
    }

    private static void renderAdditiveColorPass(Matrix4f m,Minecraft mc,List<Scene> list,long now,float partial,Vec3 cam){
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(org.lwjgl.opengl.GL11.GL_SRC_ALPHA,org.lwjgl.opengl.GL11.GL_ONE);
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor(1,1,1,1);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b=Tesselator.getInstance().getBuilder();
        try{
            b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            for(Scene s:list){
                double age=(now-s.born())+partial;
                double t=Math.max(0,Math.min(1,age/Math.max(1,s.life())));
                Vec3 at=resolvePos(mc,s,partial);
                switch(s.kind()){
                    case KurisuFx.SPEARS -> drawSpearColor(b,m,cam,s,at,age,t);
                    case KurisuFx.SPEAR_PIN -> drawPinSpears(b,m,cam,mc,s,at,t);
                    case KurisuFx.GATE -> drawGateColor(b,m,cam,s,at,age,t);
                    case KurisuFx.SWORD_HIT -> drawSwordHitColor(b,m,cam,at,t);
                    case KurisuFx.THUNDER -> drawThunderBolts(b,m,cam,at,now,age,t);
                    case KurisuFx.EXECUTE -> drawExecuteColor(b,m,cam,s,mc,at,t);
                    case KurisuFx.SUPPER_MARK -> drawSupperCross(b,m,cam,mc,s,at,age,t);
                    case KurisuFx.HIT -> { if(s.size()>=1.8f)drawCrossShatter(b,m,cam,at,age,t); }
                    case KurisuFx.PURE_MELEE -> drawPureMeleeColor(b,m,cam,s,at,t);
                    default -> {}
                }
            }
            var mesh=b.end();
            if(mesh!=null)BufferUploader.drawWithShader(mesh);
        }catch(Throwable t){
            try{b.endOrDiscardIfEmpty();}catch(Throwable ignored){}
        }finally{
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1,1,1,1);
        }
    }

    private static void renderAdditiveTexPass(Matrix4f m,Minecraft mc,List<Scene> list,long now,float partial,Vec3 cam){
        // 每次绑定一张贴图，避免在单个 BufferBuilder 内切贴图
        drawTexBatch(SIGIL,m,mc,list,now,partial,cam,(b,s,at,age,t)->{
            switch(s.kind()){
                case KurisuFx.FLAME -> {
                    float fade=fadeInOut(age,s.life(),8,20);
                    disc(b,m,at.add(0,0.04,0),8.0f,(float)(age*0.014),col(GOLD,170*fade));
                    disc(b,m,at.add(0,0.06,0),5.2f,(float)(-age*0.022),col(WHITE,135*fade));
                }
                case KurisuFx.SPEARS -> {
                    double delay=(s.size()%6)*2.0;
                    double loc=age-delay;
                    if(loc>=6.0){
                        float fade=(float)(1.0-Math.min(1.0,(loc-6.0)/Math.max(1,s.life()-6.0)));
                        disc(b,m,at.add(0,-0.4,0),1.6f,(float)(age*0.04),col(GOLD,125*fade));
                    }
                }
                case KurisuFx.SPEAR_PIN -> {
                    float fade=fadeInOut(age,s.life(),4,14);
                    disc(b,m,s.at().add(0,0.05,0),2.2f,(float)(age*0.05),col(GOLD,170*fade));
                }
                case KurisuFx.GATE -> {
                    float scale=(float)Math.min(1.0,age/8.0);
                    float fade=fadeInOut(age,s.life(),6,20);
                    orientedDisc(b,m,s.at(),s.dir(),3.0f*scale,(float)(age*0.025),col(AMBER,130*fade));
                }
                case KurisuFx.STORM -> {
                    float fade=fadeInOut(age,s.life(),10,15);
                    disc(b,m,s.at().add(0,0.06,0),9.8f,(float)(age*0.08),col(GOLD,105*fade));
                }
                default -> {}
            }
        });

        drawTexBatch(FLAME_TEX,m,mc,list,now,partial,cam,(b,s,at,age,t)->{
            if(s.kind()!=KurisuFx.FLAME)return;
            float fade=fadeInOut(age,s.life(),8,20);
            for(int i=0;i<60;i++){
                double h1=hash(i*17+3), h2=hash(i*31+7), h3=hash(i*47+11);
                double ang=h1*Math.PI*2;
                double r=Math.sqrt(h2)*7.5;
                Vec3 p=at.add(Math.cos(ang)*r,0.05,Math.sin(ang)*r);
                double flicker=0.68+0.32*Math.sin(age*0.35+i*1.7);
                double h=0.8+h3*1.0;
                int a=(int)(190*fade*flicker);
                verticalBillboard(b,m,p,0.42+h3*0.28,h,col(PURE_WHITE,a),cam);
            }
        });

        drawTexBatch(FEATHER,m,mc,list,now,partial,cam,(b,s,at,age,t)->{
            switch(s.kind()){
                case KurisuFx.FLAME -> {
                    float fade=fadeInOut(age,s.life(),8,20);
                    for(int i=0;i<14;i++){
                        double h1=hash(i*53+1), h2=hash(i*71+5);
                        double cycle=((age*0.045+h1*10)%1.0);
                        double ang=h2*Math.PI*2+Math.sin(age*0.08+i)*0.25;
                        double r=1.0+h1*6.6;
                        double y=5.5*(1.0-cycle)+0.15;
                        Vec3 p=at.add(Math.cos(ang)*r+Math.sin(age*0.12+i)*0.45,y,Math.sin(ang)*r);
                        featherQuad(b,m,cam.subtract(p).normalize(),p,new Vec3(0.35,-0.9,0.2).normalize(),0.55,0.22,col(WHITE,140*fade));
                    }
                }
                case KurisuFx.STORM -> {
                    float expand=(float)Math.min(1.0,age/10.0);
                    float fade=fadeInOut(age,s.life(),6,15)*expand;
                    for(int layer=0;layer<8;layer++){
                        double y=0.5+layer*1.85;
                        double r=(2.0+8.0*(layer/7.0))*expand;
                        for(int i=0;i<10;i++){
                            double ang=i*Math.PI*2/10+age*0.25+layer*0.45;
                            Vec3 p=at.add(Math.cos(ang)*r,y,Math.sin(ang)*r);
                            Vec3 tang=new Vec3(-Math.sin(ang),0.32,Math.cos(ang)).normalize();
                            featherQuad(b,m,cam.subtract(p).normalize(),p,tang,0.85,0.28,col(i%2==0?WHITE:GOLD,85*fade));
                        }
                    }
                }
                case KurisuFx.FEATHERS -> {
                    float fade=(float)Math.max(0,1.0-Math.max(0,age-100)/Math.max(1,s.life()-100));
                    for(int i=0;i<30;i++){
                        double h1=hash(i*19+2), h2=hash(i*37+9), h3=hash(i*61+13);
                        double ang=h1*Math.PI*2;
                        double r=0.3+h2*2.6;
                        double fall=Math.min(1.0,age/(14.0+h3*16.0));
                        double y=(1.0-fall)*(1.6+h3*0.7)+0.04;
                        Vec3 p=at.add(Math.cos(ang)*r+Math.sin(fall*Math.PI*2+i)*0.2*(1-fall),y,Math.sin(ang)*r);
                        Vec3 flatDir=new Vec3(Math.cos(h3*6.28),0,Math.sin(h3*6.28)).normalize();
                        flatFeather(b,m,p,flatDir,0.72,0.28,col(i%3==0?WHITE:GOLD,210*fade));
                    }
                }
                default -> {}
            }
        });

        drawTexBatch(STREAK,m,mc,list,now,partial,cam,(b,s,at,age,t)->{
            switch(s.kind()){
                case KurisuFx.STORM -> {
                    float expand=(float)Math.min(1.0,age/10.0);
                    float fade=fadeInOut(age,s.life(),6,15)*expand;
                    for(int layer=0;layer<8;layer++){
                        double y=0.7+layer*1.85;
                        double r=(2.0+8.0*(layer/7.0))*expand;
                        for(int i=0;i<6;i++){
                            double ang=i*Math.PI*2/6-age*0.25+layer*0.6;
                            Vec3 p=at.add(Math.cos(ang)*r,y,Math.sin(ang)*r);
                            Vec3 tang=new Vec3(-Math.sin(ang),0.4,Math.cos(ang)).normalize();
                            featherQuad(b,m,cam.subtract(p).normalize(),p,tang,1.65,0.22,col(AMBER,95*fade));
                        }
                    }
                }
                case KurisuFx.SPEARS -> {
                    double delay=(s.size()%6)*2.0;
                    double loc=age-delay;
                    if(loc<0||loc>20)return;
                    double prog=Math.min(1.0,loc/6.0);
                    float fade=loc<=6?1f:(float)Math.max(0,1.0-(loc-6)/14.0);
                    Vec3 tip=at.subtract(s.dir().scale(18.0*(1.0-prog)));
                    Vec3 tail=tip.subtract(s.dir().scale(8.0));
                    beam(b,m,tail,tip,0.22,col(GOLD,190*fade),cam);
                }
                default -> {}
            }
        });

        drawTexBatch(RING,m,mc,list,now,partial,cam,(b,s,at,age,t)->{
            switch(s.kind()){
                case KurisuFx.SPEAR_PIN -> {
                    float fade=fadeInOut(age,s.life(),4,14);
                    ringGround(b,m,s.at().add(0,0.08,0),2.2,0.16,col(AMBER,180*fade));
                }
                case KurisuFx.GATE_EAT -> {
                    float r=(float)(1.8*(1.0-t)+0.15);
                    billboard(b,m,at,r*2f,col(WHITE,135*(1-t)),cam);
                }
                case KurisuFx.SWORD_HIT -> {
                    float r=(float)(0.4+2.2*t);
                    billboard(b,m,at,r*2f,col(GOLD,170*(1-t)),cam);
                }
                case KurisuFx.THUNDER -> {
                    if(t<0.65){
                        double p=t/0.65;
                        ringGround(b,m,at.add(0,0.06,0),0.6+p*4.8,0.35,col(AMBER,170*(1-p)));
                    }
                }
                case KurisuFx.STORM -> {
                    float r=(float)(10.0*Math.min(1.0,age/16.0));
                    float fade=fadeInOut(age,s.life(),4,16);
                    ringGround(b,m,s.at().add(0,0.1,0),r,0.45,col(WHITE,120*fade));
                }
                case KurisuFx.SUPPER_BLAST -> {
                    double r=32.0*t;
                    ringGround(b,m,s.at().add(0,0.12,0),r,1.1,col(GOLD,210*(1-t)));
                }
                case KurisuFx.SIN_HALO -> {
                    Vec3 head=headPos(mc,s,partial,0.9);
                    float fade=fadeInOut(age,s.life(),4,12);
                    disc(b,m,head,0.95f,(float)(age*0.09),col(GOLD,210*fade));
                }
                case KurisuFx.HIT -> {
                    float r=s.size()>=1.8f?(float)(0.5+3.0*t):(float)(0.4+1.3*t);
                    billboard(b,m,at,r*2f,col(AMBER,220*(1-t)),cam);
                }
                default -> {}
            }
        });

        drawTexBatch(GLOW,m,mc,list,now,partial,cam,(b,s,at,age,t)->{
            switch(s.kind()){
                case KurisuFx.FLAME -> {
                    float fade=fadeInOut(age,s.life(),8,20);
                    disc(b,m,at.add(0,0.03,0),8.4f,0f,col(GOLD,68*fade));
                }
                case KurisuFx.SPEARS -> {
                    double delay=(s.size()%6)*2.0;
                    double loc=age-delay;
                    if(loc<0||loc>20)return;
                    Vec3 cloud=at.subtract(s.dir().scale(18.0));
                    float cloudA=loc<10?150f:(float)Math.max(0,150*(1-(loc-10)/10.0));
                    billboard(b,m,cloud,2.6f,col(AMBER,cloudA),cam);
                    if(loc>=6&&loc<=14){
                        float flash=(float)(1.0-(loc-6)/8.0);
                        billboard(b,m,at,2.2f,col(PURE_WHITE,125*flash),cam);
                    }
                }
                case KurisuFx.GATE_EAT -> billboard(b,m,at,(float)(1.5*(1-t)+0.35),col(PURE_WHITE,125*(1-t)),cam);
                case KurisuFx.SWORD_HIT -> billboard(b,m,at,(float)(2.1*(1-t*0.6)),col(PURE_WHITE,155*(1-t)),cam);
                case KurisuFx.THUNDER -> {
                    float flash=t<0.35?(float)(1.0-t/0.35):0f;
                    if(flash>0)billboard(b,m,at.add(0,0.4,0),4.5f,col(PURE_WHITE,135*flash),cam);
                    disc(b,m,at.add(0,0.05,0),2.8f,0f,col(AMBER,90*(1-t)));
                }
                case KurisuFx.EXECUTE -> {
                    float f=(float)(1.0-t);
                    float big=s.size()>0.5f?2.6f:1.8f;
                    billboard(b,m,at,big,col(PURE_WHITE,130*f),cam);
                    Vec3 eye=casterEye(mc,s,partial);
                    if(eye!=null)billboard(b,m,eye.add(s.dir().scale(0.6)),1.4f,col(GOLD,150*f),cam);
                }
                case KurisuFx.SUPPER_MARK -> {
                    Vec3 mark=headPos(mc,s,partial,1.2);
                    float pulse=(float)(0.4+0.6*t);
                    billboard(b,m,mark.add(0,0.7,0),2.6f,col(GOLD,170*pulse),cam);
                }
                case KurisuFx.SUPPER_BLAST -> {
                    float f=(float)(1.0-t);
                    billboard(b,m,s.at().add(0,6,0),16f,col(PURE_WHITE,190*f),cam);
                }
                case KurisuFx.SIN_HALO -> {
                    Vec3 head=headPos(mc,s,partial,0.9);
                    float fade=fadeInOut(age,s.life(),4,12);
                    billboard(b,m,head,1.9f,col(AMBER,120*fade),cam);
                }
                case KurisuFx.HIT -> {
                    if(s.size()>=1.8f){
                        float f=(float)(1.0-Math.min(1.0,age/14.0));
                        billboard(b,m,at.add(0,1.5,0),4.5f,col(PURE_WHITE,220*f),cam);
                    }else{
                        billboard(b,m,at,1.6f,col(WHITE,210*(1-t)),cam);
                    }
                }
                case KurisuFx.PURE_MELEE -> billboard(b,m,at,3.0f,col(WHITE,220*(1-t)),cam);
                default -> {}
            }
        });

        // 经文面片分 3 套 rune 贴图依次渲染
        for(int rIdx=0;rIdx<3;rIdx++){
            final int slot=rIdx;
            drawTexBatch(RUNES[rIdx],m,mc,list,now,partial,cam,(b,s,at,age,t)->{
                if(s.kind()==KurisuFx.FLAME){
                    float fade=fadeInOut(age,s.life(),8,20);
                    for(int i=slot;i<24;i+=3){
                        double ang=i*Math.PI*2/24+age*0.02;
                        double y=0.65+0.25*Math.sin(age*0.1+i);
                        Vec3 p=at.add(Math.cos(ang)*7.9,y,Math.sin(ang)*7.9);
                        verticalBillboard(b,m,p,0.9,1.1,col(GOLD,195*fade),cam);
                    }
                }else if(s.kind()==KurisuFx.GATE){
                    float scale=(float)Math.min(1.0,age/8.0);
                    float fade=fadeInOut(age,s.life(),6,20);
                    Vec3[] ax=ortho(s.dir());
                    for(int i=slot;i<12;i+=3){
                        double ang=i*Math.PI*2/12+age*0.04;
                        Vec3 p=s.at().add(ax[0].scale(Math.cos(ang)*2.75*scale)).add(ax[1].scale(Math.sin(ang)*2.75*scale));
                        orientedSquare(b,m,p,s.dir(),0.58f*scale,(float)ang,col(WHITE,210*fade));
                    }
                }else if(s.kind()==KurisuFx.SPEAR_PIN&&slot==0){
                    float fade=fadeInOut(age,s.life(),4,14);
                    for(int i=0;i<6;i++){
                        double ang=i*Math.PI/3+age*0.04;
                        Vec3 p=s.at().add(Math.cos(ang)*2.1,0.75,Math.sin(ang)*2.1);
                        verticalBillboard(b,m,p,0.6,0.75,col(WHITE,180*fade),cam);
                    }
                }else if(s.kind()==KurisuFx.SUPPER_MARK&&slot==0){
                    Vec3 base=footPos(mc,s,partial);
                    disc(b,m,base.add(0,0.06,0),1.35f,(float)(age*0.04),col(GOLD,210*(float)(0.5+0.5*t)));
                }
            });
        }
    }

    @FunctionalInterface private interface TexEmitter{
        void emit(BufferBuilder b,Scene s,Vec3 at,double age,double t);
    }

    private static void drawTexBatch(ResourceLocation tex,Matrix4f m,Minecraft mc,List<Scene> list,
                                     long now,float partial,Vec3 cam,TexEmitter fn){
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(org.lwjgl.opengl.GL11.GL_SRC_ALPHA,org.lwjgl.opengl.GL11.GL_ONE);
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor(1,1,1,1);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0,tex);
        BufferBuilder b=Tesselator.getInstance().getBuilder();
        try{
            b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            for(Scene s:list){
                double age=(now-s.born())+partial;
                double t=Math.max(0,Math.min(1,age/Math.max(1,s.life())));
                fn.emit(b,s,resolvePos(mc,s,partial),age,t);
            }
            var mesh=b.end();
            if(mesh!=null)BufferUploader.drawWithShader(mesh);
        }catch(Throwable t){
            try{b.endOrDiscardIfEmpty();}catch(Throwable ignored){}
        }finally{
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1,1,1,1);
        }
    }

    private static void renderSinTextPass(PoseStack ps,Minecraft mc,List<Scene> list,long now,float partial){
        boolean hasHalo=false;
        for(Scene s:list)if(s.kind()==KurisuFx.SIN_HALO){hasHalo=true;break;}
        if(!hasHalo)return;
        var buf=mc.renderBuffers().bufferSource();
        for(Scene s:list){
            if(s.kind()!=KurisuFx.SIN_HALO)continue;
            double age=(now-s.born())+partial;
            float fade=fadeInOut(age,s.life(),4,12);
            int a=Math.max(20,(int)(245*fade));
            Vec3 head=headPos(mc,s,partial,0.92);
            ps.pushPose();
            ps.translate(head.x,head.y,head.z);
            ps.mulPose(Axis.YP.rotationDegrees((float)(age*5.0)));
            ps.scale(-0.09f,-0.09f,0.09f);
            float w=mc.font.width("罪");
            mc.font.drawInBatch("罪",-w*0.5f,-4f,(a<<24)|GOLD,false,ps.last().pose(),buf,Font.DisplayMode.SEE_THROUGH,0,0xF000F0);
            ps.popPose();
        }
        buf.endBatch();
    }

    // ---------------------------------------------------------------- 各式纯色自绘
    private static void drawSpearColor(BufferBuilder b,Matrix4f m,Vec3 cam,Scene s,Vec3 at,double age,double t){
        double delay=(s.size()%6)*2.0;
        double loc=age-delay;
        if(loc<0)return;
        double prog=Math.min(1.0,loc/6.0);
        float fade=loc<=6?1f:(float)Math.max(0,1.0-(loc-6)/Math.max(1,s.life()-6.0-delay));
        if(fade<=0.01f)return;
        Vec3 dir=s.dir();
        Vec3 tip=at.subtract(dir.scale(18.0*(1.0-prog)));
        Vec3 tail=tip.subtract(dir.scale(3.5));
        beam(b,m,tail,tip,0.16,col(GOLD,210*fade),cam);
        beam(b,m,tail,tip,0.06,col(PURE_WHITE,245*fade),cam);
        // 螺旋金线
        Vec3[] ax=ortho(dir);
        Vec3 prev=null;
        for(int i=0;i<=12;i++){
            double f=i/12.0, ang=f*Math.PI*4+age*0.4;
            Vec3 p=tail.lerp(tip,f).add(ax[0].scale(Math.cos(ang)*0.22)).add(ax[1].scale(Math.sin(ang)*0.22));
            if(prev!=null)beam(b,m,prev,p,0.035,col(AMBER,190*fade),cam);
            prev=p;
        }
    }

    private static void drawPinSpears(BufferBuilder b,Matrix4f m,Vec3 cam,Minecraft mc,Scene s,Vec3 at,double t){
        float fade=(float)(1.0-Math.max(0,t-0.75)/0.25);
        Entity ent=s.target()>0&&mc.level!=null?mc.level.getEntity((int)s.target()):null;
        Vec3 center=ent!=null?ent.getBoundingBox().getCenter():s.at().add(0,0.8,0);
        for(int i=0;i<3;i++){
            double ang=i*Math.PI*2/3+0.4;
            Vec3 tip=center.add(Math.cos(ang)*0.2,-0.55,Math.sin(ang)*0.2);
            Vec3 tail=center.add(Math.cos(ang)*1.3,2.0,Math.sin(ang)*1.3);
            beam(b,m,tail,tip,0.11,col(GOLD,200*fade),cam);
            beam(b,m,tail,tip,0.04,col(PURE_WHITE,240*fade),cam);
        }
    }

    private static void drawGateColor(BufferBuilder b,Matrix4f m,Vec3 cam,Scene s,Vec3 at,double age,double t){
        float scale=(float)Math.min(1.0,age/8.0);
        float fade=fadeInOut(age,s.life(),6,20);
        Vec3[] ax=ortho(s.dir());
        double r=3.0*scale;
        // 十字圣光条
        beam(b,m,at.subtract(ax[0].scale(r*0.92)),at.add(ax[0].scale(r*0.92)),0.09,col(WHITE,200*fade),cam);
        beam(b,m,at.subtract(ax[1].scale(r*0.92)),at.add(ax[1].scale(r*0.92)),0.09,col(GOLD,210*fade),cam);
        // 时针与分针
        double minA=-age*0.08, hourA=-age*0.015;
        Vec3 minTip=at.add(ax[0].scale(Math.cos(minA)*r*0.78)).add(ax[1].scale(Math.sin(minA)*r*0.78));
        Vec3 hourTip=at.add(ax[0].scale(Math.cos(hourA)*r*0.48)).add(ax[1].scale(Math.sin(hourA)*r*0.48));
        beam(b,m,at,minTip,0.06,col(PURE_WHITE,230*fade),cam);
        beam(b,m,at,hourTip,0.09,col(GOLD,230*fade),cam);
    }

    private static void drawSwordHitColor(BufferBuilder b,Matrix4f m,Vec3 cam,Vec3 at,double t){
        float fade=(float)(1.0-t);
        for(int i=0;i<12;i++){
            double a=i*Math.PI/6+0.25, el=((i%3)-1)*0.45;
            Vec3 dir=new Vec3(Math.cos(a),el,Math.sin(a)).normalize();
            Vec3 p0=at.add(dir.scale(0.3+t*0.8));
            Vec3 p1=at.add(dir.scale(0.9+t*2.1));
            beam(b,m,p0,p1,0.055,col(i%2==0?PURE_WHITE:GOLD,235*fade),cam);
        }
    }

    private static void drawThunderBolts(BufferBuilder b,Matrix4f m,Vec3 cam,Vec3 at,long now,double age,double t){
        float fade=age<=12?1f:(float)Math.max(0,1.0-(age-12)/Math.max(1,40-12));
        if(fade<=0.01f)return;
        long seed=(now/2)*977L+13L;
        Vec3 prev=at.add(0,40,0);
        for(int seg=1;seg<=14;seg++){
            double f=seg/14.0;
            double ox=(seg==14)?0:(hash(seed+seg*17)-0.5)*2.4;
            double oz=(seg==14)?0:(hash(seed+seg*31)-0.5)*2.4;
            Vec3 next=at.add(ox,40.0*(1.0-f),oz);
            beam(b,m,prev,next,1.6,col(AMBER,48*fade),cam);
            beam(b,m,prev,next,0.55,col(GOLD,155*fade),cam);
            beam(b,m,prev,next,0.18,col(PURE_WHITE,245*fade),cam);
            // 树杈分叉
            if(seg>=3&&seg<=11&&seg%2==1){
                double bdx=(hash(seed+seg*53)-0.5)*7.5;
                double bdz=(hash(seed+seg*79)-0.5)*7.5;
                Vec3 mid=next.add(bdx*0.5,-3.2,bdz*0.5);
                Vec3 tip=next.add(bdx,-6.8,bdz);
                beam(b,m,next,mid,0.28,col(GOLD,140*fade),cam);
                beam(b,m,next,mid,0.09,col(PURE_WHITE,225*fade),cam);
                beam(b,m,mid,tip,0.20,col(GOLD,120*fade),cam);
                beam(b,m,mid,tip,0.07,col(PURE_WHITE,200*fade),cam);
                // 二级分叉
                Vec3 sub=mid.add(-bdx*0.35,-2.8,bdz*0.4);
                beam(b,m,mid,sub,0.06,col(AMBER,170*fade),cam);
            }
            prev=next;
        }
    }

    private static void drawExecuteColor(BufferBuilder b,Matrix4f m,Vec3 cam,Scene s,Minecraft mc,Vec3 at,double t){
        float fade=(float)(1.0-t);
        boolean exec=s.size()>0.5f;
        Vec3 dir=s.dir();
        Vec3 start=casterEye(mc,s,0f);
        if(start==null)start=at.subtract(dir.scale(3.0));
        Vec3 end=at.add(dir.scale(6.0));
        beam(b,m,start,end,exec?0.9:0.55,col(AMBER,85*fade),cam);
        beam(b,m,start,end,exec?0.3:0.2,col(GOLD,195*fade),cam);
        beam(b,m,start,end,exec?0.12:0.08,col(PURE_WHITE,250*fade),cam);
        // 空间破裂锯齿裂纹（垂直于光束平面）
        Vec3[] ax=ortho(dir);
        int cracks=exec?12:8;
        double crScale=exec?2.4:1.4;
        for(int i=0;i<cracks;i++){
            double ang=i*Math.PI*2/cracks+0.3;
            Vec3 rdir=ax[0].scale(Math.cos(ang)).add(ax[1].scale(Math.sin(ang))).normalize();
            Vec3 tang=ax[0].scale(-Math.sin(ang)).add(ax[1].scale(Math.cos(ang))).normalize();
            Vec3 p0=at.add(rdir.scale(0.18*crScale));
            Vec3 p1=at.add(rdir.scale(0.55*crScale)).add(tang.scale(0.18*crScale));
            Vec3 p2=at.add(rdir.scale(1.0*crScale)).add(tang.scale(-0.14*crScale));
            beam(b,m,p0,p1,0.055,col(PURE_WHITE,240*fade),cam);
            beam(b,m,p1,p2,0.04,col(WHITE,210*fade),cam);
        }
    }

    private static void drawSupperCross(BufferBuilder b,Matrix4f m,Vec3 cam,Minecraft mc,Scene s,Vec3 at,double age,double t){
        Vec3 base=headPos(mc,s,0f,1.2);
        float bright=(float)(0.45+0.55*t);
        double yaw=age*0.05;
        Vec3 r1=new Vec3(Math.cos(yaw),0,Math.sin(yaw));
        Vec3 r2=new Vec3(-Math.sin(yaw),0,Math.cos(yaw));
        // 纵杆高 2.2，横杆宽 1.4
        beam(b,m,base.add(0,0.0,0),base.add(0,2.2,0),0.14,col(GOLD,210*bright),cam);
        beam(b,m,base.add(0,0.0,0),base.add(0,2.2,0),0.05,col(PURE_WHITE,240*bright),cam);
        Vec3 mid=base.add(0,1.45,0);
        beam(b,m,mid.subtract(r1.scale(0.7)),mid.add(r1.scale(0.7)),0.13,col(GOLD,210*bright),cam);
        beam(b,m,mid.subtract(r1.scale(0.7)),mid.add(r1.scale(0.7)),0.045,col(PURE_WHITE,240*bright),cam);
        beam(b,m,mid.subtract(r2.scale(0.45)),mid.add(r2.scale(0.45)),0.10,col(AMBER,180*bright),cam);
    }

    private static void drawCrossShatter(BufferBuilder b,Matrix4f m,Vec3 cam,Vec3 at,double age,double t){
        float fade=(float)(1.0-t);
        // 14 片金色碎片受重力飞散
        for(int i=0;i<14;i++){
            double h1=hash(i*23+5), h2=hash(i*41+11);
            double ang=i*Math.PI*2/14+h1*0.4;
            double spd=0.14+h2*0.18;
            double vy=0.18+h1*0.16;
            Vec3 p=at.add(Math.cos(ang)*spd*age,vy*age-0.018*age*age+0.8,Math.sin(ang)*spd*age);
            Vec3 dir=new Vec3(Math.cos(ang),0.5-0.08*age,Math.sin(ang)).normalize();
            beam(b,m,p.subtract(dir.scale(0.16)),p.add(dir.scale(0.16)),0.08,col(i%2==0?GOLD:PURE_WHITE,230*fade),cam);
        }
        // 原位置向上爆光柱（高 6，持续 14 刻）
        if(age<=14){
            float pf=(float)(1.0-age/14.0);
            beam(b,m,at,at.add(0,6.0,0),0.55,col(AMBER,140*pf),cam);
            beam(b,m,at,at.add(0,6.0,0),0.18,col(PURE_WHITE,235*pf),cam);
        }
    }

    private static void drawPureMeleeColor(BufferBuilder b,Matrix4f m,Vec3 cam,Scene s,Vec3 at,double t){
        float fade=(float)(1.0-t);
        for(int i=0;i<10;i++){
            double a=i*Math.PI/5;
            Vec3 dir=new Vec3(Math.cos(a),0.35,Math.sin(a)).normalize();
            beam(b,m,at.add(dir.scale(0.2+t*1.0)),at.add(dir.scale(0.9+t*2.4)),0.08,col(i%2==0?PURE_WHITE:GOLD,230*fade),cam);
        }
    }

    // ---------------------------------------------------------------- 基础图元与坐标追踪
    private static Vec3 resolvePos(Minecraft mc,Scene s,float partial){
        if(s.target()>0&&mc.level!=null){
            Entity e=mc.level.getEntity((int)s.target());
            if(e!=null){
                return e.getPosition(partial).add(0,e.getBbHeight()*0.5,0);
            }
        }
        return s.at();
    }
    private static Vec3 headPos(Minecraft mc,Scene s,float partial,double above){
        if(s.target()>0&&mc.level!=null){
            Entity e=mc.level.getEntity((int)s.target());
            if(e!=null)return e.getPosition(partial).add(0,e.getBbHeight()+above,0);
        }
        return s.at().add(0,above+0.9,0);
    }
    private static Vec3 footPos(Minecraft mc,Scene s,float partial){
        if(s.target()>0&&mc.level!=null){
            Entity e=mc.level.getEntity((int)s.target());
            if(e!=null)return e.getPosition(partial);
        }
        return s.at().add(0,-0.9,0);
    }
    private static Vec3 casterEye(Minecraft mc,Scene s,float partial){
        if(s.owner()>0&&mc.level!=null){
            Entity e=mc.level.getEntity(s.owner());
            if(e!=null)return e.getEyePosition(partial).add(0,-0.4,0);
        }
        return null;
    }

    private static float fadeInOut(double age,int life,double inTicks,double outTicks){
        float in=(float)Math.min(1.0,age/Math.max(1.0,inTicks));
        float out=(float)Math.min(1.0,(life-age)/Math.max(1.0,outTicks));
        return Math.max(0f,Math.min(in,out));
    }
    private static double hash(long x){
        long z=(x*6364136223846793005L+1442695040888963407L);
        return ((z>>>16)&0xFFFF)/65535.0;
    }
    private static int col(int rgb,double a){return ((int)Math.max(0,Math.min(255,a))<<24)|(rgb&0xFFFFFF);}
    private static Vec3[] ortho(Vec3 dir){
        Vec3 n=dir==null||dir.lengthSqr()<1e-6?new Vec3(0,0,1):dir.normalize();
        Vec3 ref=Math.abs(n.y)>0.92?new Vec3(1,0,0):new Vec3(0,1,0);
        Vec3 u=n.cross(ref).normalize();
        Vec3 v=u.cross(n).normalize();
        return new Vec3[]{u,v};
    }
    private static void v(BufferBuilder b,Matrix4f m,Vec3 p,int c){
        b.vertex(m,(float)p.x,(float)p.y,(float)p.z).color(c>>16&255,c>>8&255,c&255,c>>>24).endVertex();
    }
    private static void tex(BufferBuilder b,Matrix4f m,Vec3 p,float u,float v,int color){
        b.vertex(m,(float)p.x,(float)p.y,(float)p.z).uv(u,v).color(color).endVertex();
    }
    private static void quad(BufferBuilder b,Matrix4f m,Vec3 a,Vec3 c,Vec3 d,Vec3 e,int col){
        v(b,m,a,col);v(b,m,c,col);v(b,m,d,col);v(b,m,e,col);
    }
    private static void beam(BufferBuilder b,Matrix4f m,Vec3 a,Vec3 z,double width,int col,Vec3 cam){
        Vec3 d=z.subtract(a);if(d.lengthSqr()<1e-5)return;
        Vec3 side=cam.subtract(a).cross(d);
        if(side.lengthSqr()<1e-6)side=new Vec3(1,0,0);
        side=side.normalize().scale(width);
        quad(b,m,a.subtract(side),a.add(side),z.add(side),z.subtract(side),col);
    }
    private static void ringGround(BufferBuilder b,Matrix4f m,Vec3 at,double r,double w,int col){
        for(int i=0;i<32;i++){
            double a=i*Math.PI/16,n=(i+1)*Math.PI/16;
            Vec3 p=new Vec3(Math.cos(a),0,Math.sin(a)),q=new Vec3(Math.cos(n),0,Math.sin(n));
            Vec3 p0=at.add(p.scale(Math.max(0.05,r-w))),p1=at.add(p.scale(r+w));
            Vec3 p2=at.add(q.scale(r+w)),p3=at.add(q.scale(Math.max(0.05,r-w)));
            tex(b,m,p0,0,0,col);tex(b,m,p1,1,0,col);tex(b,m,p2,1,1,col);tex(b,m,p3,0,1,col);
        }
    }
    private static void disc(BufferBuilder b,Matrix4f m,Vec3 c,float r,float spin,int color){
        double cos=Math.cos(spin),sin=Math.sin(spin);
        float[][] uv={{0,1},{1,1},{1,0},{0,0}};
        double[][] q={{-r,-r},{r,-r},{r,r},{-r,r}};
        for(int i=0;i<4;i++){
            double x=q[i][0],z=q[i][1];
            double rx=x*cos-z*sin,rz=x*sin+z*cos;
            b.vertex(m,(float)(c.x+rx),(float)c.y,(float)(c.z+rz)).uv(uv[i][0],uv[i][1]).color(color).endVertex();
        }
    }
    private static void orientedDisc(BufferBuilder b,Matrix4f m,Vec3 c,Vec3 normal,float r,float spin,int color){
        Vec3[] ax=ortho(normal);
        double cos=Math.cos(spin),sin=Math.sin(spin);
        float[][] uv={{0,1},{1,1},{1,0},{0,0}};
        double[][] q={{-r,-r},{r,-r},{r,r},{-r,r}};
        for(int i=0;i<4;i++){
            double x=q[i][0],y=q[i][1];
            double rx=x*cos-y*sin,ry=x*sin+y*cos;
            Vec3 p=c.add(ax[0].scale(rx)).add(ax[1].scale(ry));
            tex(b,m,p,uv[i][0],uv[i][1],color);
        }
    }
    private static void orientedSquare(BufferBuilder b,Matrix4f m,Vec3 c,Vec3 normal,float size,float spin,int color){
        orientedDisc(b,m,c,normal,size*0.5f,spin,color);
    }
    private static void billboard(BufferBuilder b,Matrix4f m,Vec3 c,float size,int color,Vec3 cam){
        Vec3 view=cam.subtract(c);
        if(view.lengthSqr()<1e-4)view=new Vec3(0,0,1);
        view=view.normalize();
        Vec3 right=new Vec3(0,1,0).cross(view);
        if(right.lengthSqr()<1e-4)right=new Vec3(1,0,0);
        right=right.normalize();
        Vec3 up=view.cross(right).normalize();
        float h=size*0.5f;
        Vec3[] pts={c.add(right.scale(-h)).add(up.scale(-h)),c.add(right.scale(h)).add(up.scale(-h)),
            c.add(right.scale(h)).add(up.scale(h)),c.add(right.scale(-h)).add(up.scale(h))};
        float[][] uv={{0,1},{1,1},{1,0},{0,0}};
        for(int i=0;i<4;i++)tex(b,m,pts[i],uv[i][0],uv[i][1],color);
    }
    private static void verticalBillboard(BufferBuilder b,Matrix4f m,Vec3 base,double width,double height,int color,Vec3 cam){
        Vec3 view=cam.subtract(base).multiply(1,0,1);
        if(view.lengthSqr()<1e-4)view=new Vec3(0,0,1);
        view=view.normalize();
        Vec3 right=new Vec3(0,1,0).cross(view).normalize().scale(width*0.5);
        Vec3 top=base.add(0,height,0);
        tex(b,m,base.subtract(right),0,1,color);
        tex(b,m,base.add(right),1,1,color);
        tex(b,m,top.add(right),1,0,color);
        tex(b,m,top.subtract(right),0,0,color);
    }
    private static void featherQuad(BufferBuilder b,Matrix4f m,Vec3 view,Vec3 base,Vec3 dir,double len,double wid,int color){
        Vec3 perp=view.cross(dir);
        if(perp.lengthSqr()<1e-6)perp=new Vec3(1,0,0);
        perp=perp.normalize();
        Vec3 outer=base.add(dir.scale(len));
        tex(b,m,base.subtract(perp.scale(wid)),0,1,color);
        tex(b,m,base.add(perp.scale(wid)),1,1,color);
        tex(b,m,outer.add(perp.scale(wid)),1,0,color);
        tex(b,m,outer.subtract(perp.scale(wid)),0,0,color);
    }
    private static void flatFeather(BufferBuilder b,Matrix4f m,Vec3 base,Vec3 dir,double len,double wid,int color){
        Vec3 perp=new Vec3(-dir.z,0,dir.x).normalize();
        Vec3 outer=base.add(dir.scale(len));
        tex(b,m,base.subtract(perp.scale(wid)),0,1,color);
        tex(b,m,base.add(perp.scale(wid)),1,1,color);
        tex(b,m,outer.add(perp.scale(wid)),1,0,color);
        tex(b,m,outer.subtract(perp.scale(wid)),0,0,color);
    }

    private KurisuSkillRender(){}
}
