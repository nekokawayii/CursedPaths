package cn.blockforge.generated.nnnnr1201forge2;

import character.kurisu.KurisuFx;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import java.util.HashMap;
import java.util.Map;

/**
 * 领域展开·天国之门（2810）与最后的晚餐全白天空（2809）渲染。
 * <ul>
 *   <li>纯白大教堂（大理石地、10 根立柱、拱顶、彩绘玻璃、玫瑰窗、开启的黄金之门、云海、经文光幕）</li>
 *   <li>AFTER_SKY 全白天空 + ComputeFogColor 白色插值（不修改雾距）</li>
 *   <li>敌对玩家在领域内时显示封印提示（轮盘变灰见 {@code CharacterWheel}）</li>
 * </ul>
 * 手动在 {@code ClientBootstrap} 注册，禁止加 {@code @Mod.EventBusSubscriber}。
 */
public final class KurisuDomainRender {
    private static final String NS="jujutsu_kaisen_cursed_paths";
    private static final ResourceLocation GLOW=new ResourceLocation(NS,"textures/effect/glow.png");
    private static final ResourceLocation RUNE1=new ResourceLocation(NS,"textures/effect/rune1.png");
    private static final ResourceLocation RUNE2=new ResourceLocation(NS,"textures/effect/rune2.png");
    private static final ResourceLocation RUNE3=new ResourceLocation(NS,"textures/effect/rune3.png");
    private static final ResourceLocation[] RUNES={RUNE1,RUNE2,RUNE3};

    private static final int RADIUS=30;
    private static final int GOLD=0xFFD77A, DARK_GOLD=0xB88428, WHITE=0xFFFDF6, MARBLE=0xF4F1EA;
    private static final int[] GLASS_COLORS={0xD8343A, 0x2E5BD8, 0xFFC94A, 0x3FA35A};

    private record DomainState(int ownerId, Vec3 center, Vec3 facing, long born, long end) {}
    private static final Map<Integer,DomainState> DOMAINS=new HashMap<>();
    private static long whiteSkyStart, whiteSkyUntil;
    private static long flashStart, flashUntil;

    public static void spawn(Network.Effect e){
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        long now=mc.level.getGameTime();
        int ownerId=e.kind()==KurisuFx.DOMAIN_SYNC?(int)e.seed():e.owner();
        if(e.life()<=0){
            DOMAINS.remove(ownerId);
            return;
        }
        Vec3 f=e.direction();
        if(f==null||f.multiply(1,0,1).lengthSqr()<1e-4)f=new Vec3(0,0,1);
        else f=f.multiply(1,0,1).normalize();
        DomainState prev=DOMAINS.get(ownerId);
        long born=prev!=null?prev.born():now-(e.kind()==KurisuFx.DOMAIN_SYNC?Math.max(0,600-e.life()):0);
        DOMAINS.put(ownerId,new DomainState(ownerId,e.position(),f,born,now+e.life()));
        if(e.kind()==KurisuFx.DOMAIN&&prev==null){
            KurisuPhoton.combat(KurisuFx.DOMAIN,e.position(),f,e.life(),e.size());
            if(mc.player!=null&&mc.player.position().distanceToSqr(e.position())<=RADIUS*RADIUS){
                flashStart=now;
                flashUntil=now+12;
            }
        }
    }

    public static void stop(int ownerId){ DOMAINS.remove(ownerId); }
    public static void stopAll(){ DOMAINS.clear(); }
    public static void clear(){
        DOMAINS.clear();
        whiteSkyStart=0;whiteSkyUntil=0;
        flashStart=0;flashUntil=0;
    }

    public static void whiteSky(int ticks){
        var level=Minecraft.getInstance().level;
        if(level==null)return;
        long now=level.getGameTime();
        if(now>=whiteSkyUntil)whiteSkyStart=now;
        whiteSkyUntil=Math.max(whiteSkyUntil,now+ticks);
    }

    public static boolean inside(Player p){
        if(p==null)return false;
        var level=Minecraft.getInstance().level;
        if(level==null)return false;
        long now=level.getGameTime();
        for(var d:DOMAINS.values()){
            if(d.end()>now&&p.position().distanceToSqr(d.center())<=RADIUS*RADIUS)return true;
        }
        return false;
    }

    public static boolean sealedLocal(){
        var mc=Minecraft.getInstance();
        if(mc.player==null||!mc.player.isAlive()||mc.level==null)return false;
        long now=mc.level.getGameTime();
        for(var d:DOMAINS.values()){
            if(d.end()>now&&d.ownerId()!=mc.player.getId()
                &&mc.player.position().distanceToSqr(d.center())<=RADIUS*RADIUS)return true;
        }
        return false;
    }

    private static float whiteFactor(Vec3 cam,long now){
        float max=0f;
        for(var d:DOMAINS.values()){
            if(d.end()>now&&cam.distanceToSqr(d.center())<=RADIUS*RADIUS){
                float in=Math.min(1f,(now-d.born())/10f);
                float out=Math.min(1f,(d.end()-now)/16f);
                max=Math.max(max,Math.min(in,out));
            }
        }
        if(now<whiteSkyUntil){
            float in=Math.min(1f,(now-whiteSkyStart)/10f);
            float out=Math.min(1f,(whiteSkyUntil-now)/20f);
            max=Math.max(max,Math.min(in,out));
        }
        return max;
    }

    // ---------------------------------------------------------------- 雾色与 HUD
    @SubscribeEvent public static void fogColor(ViewportEvent.ComputeFogColor e){
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        float f=whiteFactor(e.getCamera().getPosition(),mc.level.getGameTime())*0.82f;
        if(f<=0.01f)return;
        e.setRed(e.getRed()+(0.96f-e.getRed())*f);
        e.setGreen(e.getGreen()+(0.94f-e.getGreen())*f);
        e.setBlue(e.getBlue()+(0.88f-e.getBlue())*f);
    }

    @SubscribeEvent public static void guiPre(RenderGuiEvent.Pre e){
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        long now=mc.level.getGameTime();
        if(now>=flashUntil)return;
        float f=1f-(now-flashStart)/12f;
        int alpha=Math.max(0,Math.min(160,(int)(160*f)));
        GuiGraphics g=e.getGuiGraphics();
        g.fill(0,0,g.guiWidth(),g.guiHeight(),(alpha<<24)|0xFFFFFF);
    }

    @SubscribeEvent public static void guiPost(RenderGuiEvent.Post e){
        if(!sealedLocal())return;
        var mc=Minecraft.getInstance();
        if(mc.options.hideGui)return;
        GuiGraphics g=e.getGuiGraphics();
        int w=g.guiWidth(), h=g.guiHeight();
        String msg="天国之门 · 生得术式已封印（只能平A）";
        int tw=mc.font.width(msg);
        int x=(w-tw)/2, y=h-46;
        g.fill(x-6,y-3,x+tw+6,y+11,0xAA2A2A2E);
        g.drawString(mc.font,msg,x,y,0xFFFFD77A,true);
    }

    // ---------------------------------------------------------------- 天空盒与大教堂
    @SubscribeEvent public static void renderLevel(RenderLevelStageEvent e){
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        long now=mc.level.getGameTime();
        Vec3 cam=e.getCamera().getPosition();

        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_SKY){
            float f=whiteFactor(cam,now);
            if(f>0.01f)drawWhiteSky(e.getPoseStack(),f);
            return;
        }
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        DOMAINS.values().removeIf(d->now>=d.end());
        if(DOMAINS.isEmpty())return;

        float partial=e.getPartialTick();
        double time=now+partial;
        PoseStack ps=e.getPoseStack();
        ps.pushPose();
        ps.translate(-cam.x,-cam.y,-cam.z);
        Matrix4f m=ps.last().pose();

        for(DomainState d:DOMAINS.values()){
            if(cam.distanceToSqr(d.center())>96*96)continue;
            double age=time-d.born();
            float fade=Math.min(1f,Math.min((float)(age/10.0),(float)((d.end()-now)/20.0)));
            if(fade<=0.01f)continue;
            drawCathedral(m,d,age,time,fade,cam);
        }

        ps.popPose();
    }

    private static void drawWhiteSky(PoseStack ps,float factor){
        ps.pushPose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b=Tesselator.getInstance().getBuilder();
        try{
            b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            int c=(Math.min(255,(int)(255*factor))<<24)|0xFDF6E8;
            Matrix4f m=ps.last().pose();
            double r=180;
            quad(b,m,new Vec3(-r,-r,-r),new Vec3(r,-r,-r),new Vec3(r,r,-r),new Vec3(-r,r,-r),c);
            quad(b,m,new Vec3(-r,-r,r),new Vec3(-r,r,r),new Vec3(r,r,r),new Vec3(r,-r,r),c);
            quad(b,m,new Vec3(-r,-r,-r),new Vec3(-r,r,-r),new Vec3(-r,r,r),new Vec3(-r,-r,r),c);
            quad(b,m,new Vec3(r,-r,-r),new Vec3(r,-r,r),new Vec3(r,r,r),new Vec3(r,r,-r),c);
            quad(b,m,new Vec3(-r,r,-r),new Vec3(r,r,-r),new Vec3(r,r,r),new Vec3(-r,r,r),c);
            quad(b,m,new Vec3(-r,-r,-r),new Vec3(-r,-r,r),new Vec3(r,-r,r),new Vec3(r,-r,-r),c);
            var mesh=b.end();
            if(mesh!=null)BufferUploader.drawWithShader(mesh);
        }catch(Throwable t){
            try{b.endOrDiscardIfEmpty();}catch(Throwable ignored){}
        }finally{
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            ps.popPose();
        }
    }

    private static void drawCathedral(Matrix4f m,DomainState d,double age,double time,float fade,Vec3 cam){
        Vec3 C=d.center();
        Vec3 F=d.facing();
        Vec3 R=new Vec3(-F.z,0,F.x).normalize();

        // Pass 1：大理石地板 + 柱廊 + 拱顶 + 黄金之门（普通 Alpha + 深度测试）
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1,1,1,1);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b=Tesselator.getInstance().getBuilder();
        try{
            b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            // 1. 大理石地板（半径 30）
            int floorCol=col(MARBLE,210*fade);
            Vec3 fy=C.add(0,0.03,0);
            for(int i=0;i<48;i++){
                double a0=i*Math.PI*2/48, a1=(i+1)*Math.PI*2/48;
                Vec3 p1=fy.add(Math.cos(a0)*RADIUS,0,Math.sin(a0)*RADIUS);
                Vec3 p2=fy.add(Math.cos(a1)*RADIUS,0,Math.sin(a1)*RADIUS);
                quad(b,m,fy,p1,p2,fy,floorCol);
            }
            // 淡金色地板网格线（每 3 格一条）
            int gridCol=col(GOLD,70*fade);
            for(int g=-27;g<=27;g+=3){
                double half=Math.sqrt(Math.max(0,RADIUS*RADIUS-g*g));
                if(half<0.5)continue;
                Vec3 yoff=C.add(0,0.045,0);
                beamFlat(b,m,yoff.add(R.scale(g)).subtract(F.scale(half)),yoff.add(R.scale(g)).add(F.scale(half)),0.04,gridCol);
                beamFlat(b,m,yoff.add(F.scale(g)).subtract(R.scale(half)),yoff.add(F.scale(g)).add(R.scale(half)),0.04,gridCol);
            }
            // 2. 柱廊（两侧横向 ±8，纵向 -12..+12 间距 6）
            int colWhite=col(0xEAE4D6,225*fade);
            int colGold=col(GOLD,225*fade);
            double[] longs={-12,-6,0,6,12};
            for(double z:longs){
                for(int side=-1;side<=1;side+=2){
                    Vec3 base=C.add(F.scale(z)).add(R.scale(side*8));
                    cylinder(b,m,base,0.9,22.0,16,colWhite);
                    cylinder(b,m,base.add(0,21.4,0),1.08,0.8,16,colGold);
                }
                // 横向半圆拱肋
                archRib(b,m,C.add(F.scale(z)).add(R.scale(-8)).add(0,22,0),R,16.0,6.5,14,colWhite,cam);
            }
            // 纵向拱肋
            for(int i=0;i<longs.length-1;i++){
                double z0=longs[i];
                for(int side=-1;side<=1;side+=2){
                    archRib(b,m,C.add(F.scale(z0)).add(R.scale(side*8)).add(0,22,0),F,6.0,2.6,8,colWhite,cam);
                }
            }
            // 3. 中央穹顶（半径 26，底高 22，12 条经线 + 3 条纬线）
            Vec3 domeBase=C.add(0,22,0);
            double dr=26.0;
            for(int mIdx=0;mIdx<12;mIdx++){
                double az=mIdx*Math.PI*2/12;
                Vec3 dir=F.scale(Math.cos(az)).add(R.scale(Math.sin(az)));
                for(int s=0;s<10;s++){
                    double e0=(s/10.0)*Math.PI*0.5, e1=((s+1)/10.0)*Math.PI*0.5;
                    Vec3 p0=domeBase.add(dir.scale(Math.cos(e0)*dr)).add(0,Math.sin(e0)*dr*0.65,0);
                    Vec3 p1=domeBase.add(dir.scale(Math.cos(e1)*dr)).add(0,Math.sin(e1)*dr*0.65,0);
                    beam(b,m,p0,p1,0.16,s%2==0?colWhite:colGold,cam);
                }
            }
            for(int lat=1;lat<=3;lat++){
                double el=lat*Math.PI*0.5/4.0;
                double lr=Math.cos(el)*dr, ly=Math.sin(el)*dr*0.65;
                for(int s=0;s<36;s++){
                    double a0=s*Math.PI*2/36, a1=(s+1)*Math.PI*2/36;
                    Vec3 p0=domeBase.add(F.scale(Math.cos(a0)*lr)).add(R.scale(Math.sin(a0)*lr)).add(0,ly,0);
                    Vec3 p1=domeBase.add(F.scale(Math.cos(a1)*lr)).add(R.scale(Math.sin(a1)*lr)).add(0,ly,0);
                    beam(b,m,p0,p1,0.14,colGold,cam);
                }
            }
            // 4. 尽头黄金之门（C + F*24，宽 10，高 14，前 60 刻 0°→80° 缓出打开）
            double openT=Math.min(1.0,age/60.0);
            double ease=1.0-(1.0-openT)*(1.0-openT);
            double openAng=Math.toRadians(80.0*ease);
            Vec3 gateCenter=C.add(F.scale(24));
            int doorFill=col(GOLD,235*fade);
            int doorTrim=col(DARK_GOLD,245*fade);
            for(int side=-1;side<=1;side+=2){
                Vec3 hinge=gateCenter.add(R.scale(side*5.0));
                Vec3 inward=R.scale(-side);
                Vec3 doorDir=inward.scale(Math.cos(openAng)).add(F.scale(Math.sin(openAng))).normalize();
                Vec3 far=hinge.add(doorDir.scale(5.0));
                quad(b,m,hinge,far,far.add(0,14,0),hinge.add(0,14,0),doorFill);
                // 3×5 浮雕面板框
                for(int gx=0;gx<=3;gx++){
                    Vec3 gxPos=hinge.lerp(far,gx/3.0);
                    beam(b,m,gxPos,gxPos.add(0,14,0),0.09,doorTrim,cam);
                }
                for(int gy=0;gy<=5;gy++){
                    double y=gy*(14.0/5.0);
                    beam(b,m,hinge.add(0,y,0),far.add(0,y,0),0.09,doorTrim,cam);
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
        }

        // Pass 2：彩绘玻璃、玫瑰窗、门后光线、结界上下金环（加法混合纯色）
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(org.lwjgl.opengl.GL11.GL_SRC_ALPHA,org.lwjgl.opengl.GL11.GL_ONE);
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        try{
            b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            // 彩绘玻璃窗（两侧 ±14，柱间 -9,-3,+3,+9，宽 3、高 9、底高 4，4×6 格）
            double[] winZ={-9,-3,3,9};
            for(int wIdx=0;wIdx<winZ.length;wIdx++){
                double z=winZ[wIdx];
                for(int side=-1;side<=1;side+=2){
                    Vec3 wc=C.add(F.scale(z)).add(R.scale(side*14)).add(0,4,0);
                    double cellW=3.0/4.0, cellH=9.0/6.0;
                    for(int gx=0;gx<4;gx++){
                        for(int gy=0;gy<6;gy++){
                            double z0=(gx-2)*cellW, z1=(gx-1)*cellW;
                            double y0=gy*cellH, y1=(gy+1)*cellH;
                            int gcol=col(GLASS_COLORS[(gx+gy+wIdx)%GLASS_COLORS.length],185*fade);
                            quad(b,m,wc.add(F.scale(z0)).add(0,y0,0),wc.add(F.scale(z1)).add(0,y0,0),
                                wc.add(F.scale(z1)).add(0,y1,0),wc.add(F.scale(z0)).add(0,y1,0),gcol);
                        }
                    }
                    int frame=col(WHITE,200*fade);
                    beam(b,m,wc.add(F.scale(-1.5)),wc.add(F.scale(-1.5)).add(0,9,0),0.08,frame,cam);
                    beam(b,m,wc.add(F.scale(1.5)),wc.add(F.scale(1.5)).add(0,9,0),0.08,frame,cam);
                    beam(b,m,wc.add(F.scale(-1.5)),wc.add(F.scale(1.5)),0.08,frame,cam);
                    beam(b,m,wc.add(F.scale(-1.5)).add(0,9,0),wc.add(0,10.6,0),0.08,frame,cam);
                    beam(b,m,wc.add(F.scale(1.5)).add(0,9,0),wc.add(0,10.6,0),0.08,frame,cam);
                }
            }
            // 尽头玫瑰窗（C + F*24，高 16，半径 4，12 瓣）
            Vec3 rose=C.add(F.scale(24)).add(0,16,0);
            for(int i=0;i<12;i++){
                double a0=i*Math.PI*2/12, a1=(i+1)*Math.PI*2/12;
                Vec3 p1=rose.add(R.scale(Math.cos(a0)*4)).add(0,Math.sin(a0)*4,0);
                Vec3 p2=rose.add(R.scale(Math.cos(a1)*4)).add(0,Math.sin(a1)*4,0);
                int rcol=col(GLASS_COLORS[i%GLASS_COLORS.length],160*fade);
                quad(b,m,rose,p1,p2,rose,rcol);
                beam(b,m,rose,p1,0.06,col(GOLD,210*fade),cam);
            }
            // 门后射向中殿的 6 道白金光线
            double openT=Math.min(1.0,age/60.0);
            double ease=1.0-(1.0-openT)*(1.0-openT);
            Vec3 gateBack=C.add(F.scale(25.5)).add(0,7,0);
            for(int i=0;i<6;i++){
                double spread=(i-2.5)*3.2;
                Vec3 end=C.add(F.scale(-6)).add(R.scale(spread)).add(0,2.5+(i%2)*2.0,0);
                beam(b,m,gateBack,end,0.35,col(WHITE,135*ease*fade),cam);
            }
            // 结界顶部与底部亮金环
            for(int i=0;i<64;i++){
                double a0=i*Math.PI*2/64, a1=(i+1)*Math.PI*2/64;
                Vec3 p0=C.add(Math.cos(a0)*RADIUS,0,Math.sin(a0)*RADIUS);
                Vec3 p1=C.add(Math.cos(a1)*RADIUS,0,Math.sin(a1)*RADIUS);
                beam(b,m,p0.add(0,0.2,0),p1.add(0,0.2,0),0.22,col(GOLD,220*fade),cam);
                beam(b,m,p0.add(0,40,0),p1.add(0,40,0),0.22,col(GOLD,200*fade),cam);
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
        }

        // Pass 3：门后强白光 + 云海（glow.png）
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(org.lwjgl.opengl.GL11.GL_SRC_ALPHA,org.lwjgl.opengl.GL11.GL_ONE);
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0,GLOW);
        try{
            b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            double openT=Math.min(1.0,age/60.0);
            double ease=1.0-(1.0-openT)*(1.0-openT);
            Vec3 gateBack=C.add(F.scale(25.5)).add(0,7,0);
            billboard(b,m,gateBack,16f,col(WHITE,235*ease*fade),cam);
            // 云海（80 团，半径 20..34，高度 -1..+1，缓慢漂移）
            for(int i=0;i<80;i++){
                double h1=hash(i*19+3), h2=hash(i*37+11), h3=hash(i*59+17);
                double ang=h1*Math.PI*2+time*0.002;
                double r=20.0+h2*14.0;
                double y=-1.0+h3*2.0;
                Vec3 p=C.add(Math.cos(ang)*r,y,Math.sin(ang)*r);
                float sz=(float)(6.0+h3*4.0);
                billboard(b,m,p,sz,col(WHITE,70*fade),cam);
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
        }

        // Pass 4：结界光幕（流淌圣经文字 rune1/2/3，按条带分 3 批）
        int strips=72;
        float scroll=(float)((time*0.015)%1.0);
        int curtainCol=col(GOLD,70*fade);
        for(int rIdx=0;rIdx<3;rIdx++){
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(org.lwjgl.opengl.GL11.GL_SRC_ALPHA,org.lwjgl.opengl.GL11.GL_ONE);
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0,RUNES[rIdx]);
            try{
                b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
                for(int i=rIdx;i<strips;i+=3){
                    double a0=i*Math.PI*2/strips, a1=(i+1)*Math.PI*2/strips;
                    Vec3 p0=C.add(Math.cos(a0)*RADIUS,0,Math.sin(a0)*RADIUS);
                    Vec3 p1=C.add(Math.cos(a1)*RADIUS,0,Math.sin(a1)*RADIUS);
                    for(int ty=0;ty<20;ty++){
                        float y0=ty*2f, y1=y0+2f;
                        float v0=ty+scroll, v1=v0+1f;
                        tex(b,m,p0.add(0,y0,0),0f,v1,curtainCol);
                        tex(b,m,p1.add(0,y0,0),1f,v1,curtainCol);
                        tex(b,m,p1.add(0,y1,0),1f,v0,curtainCol);
                        tex(b,m,p0.add(0,y1,0),0f,v0,curtainCol);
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
            }
        }
        RenderSystem.setShaderColor(1,1,1,1);
    }

    // ---------------------------------------------------------------- 基础几何工具
    private static void cylinder(BufferBuilder b,Matrix4f m,Vec3 base,double r,double h,int seg,int col){
        for(int i=0;i<seg;i++){
            double a0=i*Math.PI*2/seg, a1=(i+1)*Math.PI*2/seg;
            Vec3 p0=base.add(Math.cos(a0)*r,0,Math.sin(a0)*r);
            Vec3 p1=base.add(Math.cos(a1)*r,0,Math.sin(a1)*r);
            quad(b,m,p0,p1,p1.add(0,h,0),p0.add(0,h,0),col);
        }
    }
    private static void archRib(BufferBuilder b,Matrix4f m,Vec3 start,Vec3 spanDir,double span,double height,int seg,int col,Vec3 cam){
        Vec3 prev=start;
        for(int i=1;i<=seg;i++){
            double f=i/(double)seg;
            Vec3 cur=start.add(spanDir.scale(f*span)).add(0,Math.sin(f*Math.PI)*height,0);
            beam(b,m,prev,cur,0.18,col,cam);
            prev=cur;
        }
    }
    private static void beamFlat(BufferBuilder b,Matrix4f m,Vec3 a,Vec3 z,double width,int col){
        Vec3 d=z.subtract(a);if(d.lengthSqr()<1e-5)return;
        Vec3 side=new Vec3(-d.z,0,d.x).normalize().scale(width);
        quad(b,m,a.subtract(side),a.add(side),z.add(side),z.subtract(side),col);
    }
    private static void beam(BufferBuilder b,Matrix4f m,Vec3 a,Vec3 z,double width,int col,Vec3 cam){
        Vec3 d=z.subtract(a);if(d.lengthSqr()<1e-5)return;
        Vec3 side=cam.subtract(a).cross(d);
        if(side.lengthSqr()<1e-6)side=new Vec3(1,0,0);
        side=side.normalize().scale(width);
        quad(b,m,a.subtract(side),a.add(side),z.add(side),z.subtract(side),col);
    }
    private static void quad(BufferBuilder b,Matrix4f m,Vec3 a,Vec3 c,Vec3 d,Vec3 e,int col){
        v(b,m,a,col);v(b,m,c,col);v(b,m,d,col);v(b,m,e,col);
    }
    private static void v(BufferBuilder b,Matrix4f m,Vec3 p,int c){
        b.vertex(m,(float)p.x,(float)p.y,(float)p.z).color(c>>16&255,c>>8&255,c&255,c>>>24).endVertex();
    }
    private static void tex(BufferBuilder b,Matrix4f m,Vec3 p,float u,float v,int color){
        b.vertex(m,(float)p.x,(float)p.y,(float)p.z).uv(u,v).color(color).endVertex();
    }
    private static void billboard(BufferBuilder b,Matrix4f m,Vec3 c,float size,int color,Vec3 cam){
        Vec3 view=cam.subtract(c);if(view.lengthSqr()<1e-4)view=new Vec3(0,0,1);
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
    private static int col(int rgb,double a){return ((int)Math.max(0,Math.min(255,a))<<24)|(rgb&0xFFFFFF);}
    private static double hash(long x){
        long z=(x*6364136223846793005L+1442695040888963407L);
        return ((z>>>16)&0xFFFF)/65535.0;
    }

    private KurisuDomainRender(){}
}
