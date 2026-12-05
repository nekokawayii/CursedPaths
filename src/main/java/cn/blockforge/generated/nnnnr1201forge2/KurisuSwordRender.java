package cn.blockforge.generated.nnnnr1201forge2;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 裁决光剑（2804）客户端渲染：三层金白光刃 + 挥砍残影带（存活 50 刻）。
 * <p>手动在 {@code ClientBootstrap} 注册，禁止加 {@code @Mod.EventBusSubscriber}。
 */
public final class KurisuSwordRender {
    private static final ResourceLocation GLOW=new ResourceLocation("jujutsu_kaisen_cursed_paths","textures/effect/glow.png");
    private static final int GOLD=0xFFD77A, WHITE=0xFFF6D8, AMBER=0xFFE9A8;
    private static final int MAX_TRAIL=64, TRAIL_LIFE=50;

    private record Sample(Vec3 base, Vec3 tip, double time) {}
    private static final class State {
        long end;
        final ArrayDeque<Sample> trail=new ArrayDeque<>();
        double lastSample=-99;
        State(long end){this.end=end;}
    }
    private static final Map<Integer,State> ACTIVE=new HashMap<>();

    public static void start(int ownerId,int life){
        var level=Minecraft.getInstance().level;
        if(level==null)return;
        long end=level.getGameTime()+Math.max(10,life);
        ACTIVE.compute(ownerId,(k,v)->{
            if(v==null)return new State(end);
            v.end=end;
            return v;
        });
    }

    public static void clear(){ ACTIVE.clear(); }

    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES||ACTIVE.isEmpty())return;
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        long now=mc.level.getGameTime();
        float partial=e.getPartialTick();
        double time=now+partial;

        Vec3 cam=e.getCamera().getPosition();
        PoseStack ps=e.getPoseStack();
        ps.pushPose();
        ps.translate(-cam.x,-cam.y,-cam.z);
        Matrix4f m=ps.last().pose();

        // Pass 1：刀身三层纯色 + 挥砍残影带
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(org.lwjgl.opengl.GL11.GL_SRC_ALPHA,org.lwjgl.opengl.GL11.GL_ONE);
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor(1,1,1,1);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b=Tesselator.getInstance().getBuilder();
        try{
            b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            Iterator<Map.Entry<Integer,State>> it=ACTIVE.entrySet().iterator();
            while(it.hasNext()){
                var entry=it.next();
                State st=entry.getValue();
                if(now>=st.end){it.remove();continue;}
                Entity ent=mc.level.getEntity(entry.getKey());
                if(!(ent instanceof LivingEntity le)||!le.isAlive()){continue;}
                long rem=st.end-now;
                float blink=rem<=20&&((now/2)%2==1)?0.35f:1.0f;
                float pulse=(float)(0.88+0.12*Math.sin(time*0.45))*blink;

                boolean fp=le==mc.player&&mc.options.getCameraType().isFirstPerson();
                Vec3 look=le.getViewVector(partial).normalize();
                Vec3 up=new Vec3(0,1,0);
                Vec3 right=look.cross(up);
                if(right.lengthSqr()<1e-4)right=new Vec3(1,0,0);
                right=right.normalize();
                Vec3 camUp=right.cross(look).normalize();

                Vec3 base;
                Vec3 bladeDir;
                if(fp){
                    base=cam.add(right.scale(0.42)).add(camUp.scale(-0.38)).add(look.scale(0.55));
                    bladeDir=look.add(camUp.scale(0.28)).normalize();
                }else{
                    double bodyYaw=Math.toRadians(le.yBodyRotO+(le.yBodyRot-le.yBodyRotO)*partial);
                    Vec3 bodyFwd=new Vec3(-Math.sin(bodyYaw),0,Math.cos(bodyYaw));
                    Vec3 bodyRight=new Vec3(-bodyFwd.z,0,bodyFwd.x);
                    base=le.getPosition(partial).add(0,1.25,0).add(bodyRight.scale(0.38)).add(bodyFwd.scale(0.30));
                    bladeDir=look;
                }

                float swing=le.getAttackAnim(partial);
                if(swing>0f){
                    double roll=Math.toRadians(60.0-120.0*swing);
                    Vec3 swept=bladeDir.scale(Math.cos(roll)*0.65).add(right.scale(Math.sin(roll)*0.75)).add(camUp.scale(Math.cos(roll)*0.35-0.15)).normalize();
                    bladeDir=swept;
                }
                Vec3 tip=base.add(bladeDir.scale(1.7));

                if(swing>0.01f&&time-st.lastSample>=0.45){
                    st.lastSample=time;
                    if(st.trail.size()>=MAX_TRAIL)st.trail.pollFirst();
                    st.trail.addLast(new Sample(base,tip,time));
                }
                while(!st.trail.isEmpty()&&time-st.trail.peekFirst().time()>TRAIL_LIFE){
                    st.trail.pollFirst();
                }

                // 三层刀身
                beam(b,m,base,tip,0.22,col(AMBER,75*pulse),cam);
                beam(b,m,base,tip,0.08,col(GOLD,200*pulse),cam);
                beam(b,m,base,tip,0.025,col(WHITE,250*pulse),cam);

                // 挥砍残影带
                if(st.trail.size()>=2){
                    Sample prev=null;
                    for(Sample cur:st.trail){
                        if(prev!=null){
                            float a0=(float)Math.max(0,1.0-(time-prev.time())/TRAIL_LIFE);
                            float a1=(float)Math.max(0,1.0-(time-cur.time())/TRAIL_LIFE);
                            int c0=col(GOLD,170*a0), c1=col(GOLD,170*a1);
                            v(b,m,prev.base(),c0);v(b,m,prev.tip(),c0);v(b,m,cur.tip(),c1);v(b,m,cur.base(),c1);
                        }
                        prev=cur;
                    }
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

        // Pass 2：刀刃外晕 glow
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(org.lwjgl.opengl.GL11.GL_SRC_ALPHA,org.lwjgl.opengl.GL11.GL_ONE);
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor(1,1,1,1);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0,GLOW);
        try{
            b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            for(var entry:ACTIVE.entrySet()){
                State st=entry.getValue();
                if(now>=st.end)continue;
                Entity ent=mc.level.getEntity(entry.getKey());
                if(!(ent instanceof LivingEntity le)||!le.isAlive())continue;
                boolean fp=le==mc.player&&mc.options.getCameraType().isFirstPerson();
                Vec3 look=le.getViewVector(partial).normalize();
                Vec3 right=look.cross(new Vec3(0,1,0));
                if(right.lengthSqr()<1e-4)right=new Vec3(1,0,0);
                right=right.normalize();
                Vec3 camUp=right.cross(look).normalize();
                Vec3 base=fp?cam.add(right.scale(0.42)).add(camUp.scale(-0.38)).add(look.scale(0.55))
                    :le.getPosition(partial).add(0,1.25,0).add(right.scale(0.38)).add(look.scale(0.30));
                Vec3 mid=base.add(look.scale(0.85));
                float pulse=(float)(0.85+0.15*Math.sin(time*0.45));
                billboard(b,m,mid,0.9f,col(GOLD,95*pulse),cam);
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

        ps.popPose();
    }

    private static int col(int rgb,double a){return ((int)Math.max(0,Math.min(255,a))<<24)|(rgb&0xFFFFFF);}
    private static void v(BufferBuilder b,Matrix4f m,Vec3 p,int c){
        b.vertex(m,(float)p.x,(float)p.y,(float)p.z).color(c>>16&255,c>>8&255,c&255,c>>>24).endVertex();
    }
    private static void beam(BufferBuilder b,Matrix4f m,Vec3 a,Vec3 z,double width,int col,Vec3 cam){
        Vec3 d=z.subtract(a);if(d.lengthSqr()<1e-5)return;
        Vec3 side=cam.subtract(a).cross(d);
        if(side.lengthSqr()<1e-6)side=new Vec3(1,0,0);
        side=side.normalize().scale(width);
        v(b,m,a.subtract(side),col);v(b,m,a.add(side),col);v(b,m,z.add(side),col);v(b,m,z.subtract(side),col);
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
        for(int i=0;i<4;i++){
            b.vertex(m,(float)pts[i].x,(float)pts[i].y,(float)pts[i].z).uv(uv[i][0],uv[i][1]).color(color).endVertex();
        }
    }

    private KurisuSwordRender(){}
}
