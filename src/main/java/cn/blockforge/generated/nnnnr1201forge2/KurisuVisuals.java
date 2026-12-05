package cn.blockforge.generated.nnnnr1201forge2;

import character.kurisu.KurisuFx;
import character.kurisu.KurisuHorn;
import character.kurisu.KurisuSkills;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import java.io.File;

/** 来栖华的客户端表现：把 PLAY/STOP/HUD/WINGS/PILLAR 与战斗特效分派给各渲染器与 HUD。 */

public final class KurisuVisuals {
    private static int sanity=-1;
    // 805–824 本地常量映射与 KurisuFx 对齐
    private static final int FX_BAPTISM=805, FX_SWORD=809, FX_THUNDER=810, FX_EXECUTE=812,
        FX_SUPPER_MARK=813, FX_DOMAIN=815, FX_DOMAIN_SYNC=816;
    private record Scene(int kind, Vec3 at, Vec3 dir, long born, int life, float size, int owner, long target) {}
    private static final List<Scene> SCENES=new ArrayList<>();
    private static final int WHITE=0xFDF4D4, AMBER=0xFFD77A;
    // 视觉自检：-Dkurisu.selftest=true 时自动依次播放重做后的特效并截图
    private static final boolean SELFTEST=Boolean.getBoolean("kurisu.selftest");
    // 号角专项自检：-Dkurisu.hornselftest=true 只跑"举角 → 短按光柱 → 羽翼咏唱 → 圣光柱"并逐个截图
    private static final boolean HORN_TEST=Boolean.getBoolean("kurisu.hornselftest");
    private static int stTick, stIndex=-1, stCapture=-1;
    private static boolean stDone;
    private static final int[] ST_KINDS={
        KurisuFx.FLAME, KurisuFx.SPEARS, KurisuFx.GATE, KurisuFx.SWORD, KurisuFx.THUNDER,
        KurisuFx.STORM, KurisuFx.EXECUTE, KurisuFx.SUPPER_MARK, KurisuFx.SUPPER_BLAST,
        KurisuFx.FEATHERS, KurisuFx.DOMAIN
    };
    private static net.minecraft.world.level.Level lastLevel;
    private static int hornTick, hornShot=-1, hornStage=-1;
    private static Vec3 hornGround;

    public static void receive(Network.Effect e){
        switch(e.kind()){
            case KurisuFx.PLAY -> {
                int skill=(int)e.size(),variant=(int)e.seed();
                if(skill==KurisuSkills.HORN&&variant==KurisuHorn.V_TAP)
                    KurisuHornRender.tapBeam(e.position(),e.direction(),Math.max(8,e.life()));
                KurisuPhoton.play(skill,variant,e.position(),e.direction(),Math.max(20,e.life()),e.owner());
            }
            case KurisuFx.STOP -> {
                int skill=(int)e.size();
                KurisuPhoton.stop(skill);
                KurisuHornRender.clearFor(skill);
                if(skill==KurisuSkills.DOMAIN)KurisuDomainRender.stop(e.owner());
            }
            case KurisuFx.HUD -> sanity=(int)e.size();
            case KurisuFx.WINGS -> KurisuHornRender.channel(e.owner(),Math.max(10,e.life()));
            case KurisuFx.PILLAR -> KurisuHornRender.ritual(e.position(),Math.max(20,e.life()));
            default -> {
                var level=Minecraft.getInstance().level;
                if(level==null||e.kind()<KurisuFx.BAPTISM||e.kind()>KurisuFx.LAST)return;
                if(e.kind()==FX_BAPTISM){
                    if(SCENES.size()>=192)SCENES.remove(0);
                    SCENES.add(new Scene(e.kind(),e.direction(),e.direction(),now(),Math.max(4,e.life()),e.size(),e.owner(),e.seed()));
                    playSound(e.kind(),e.direction());
                }else if(e.kind()==FX_DOMAIN||e.kind()==FX_DOMAIN_SYNC){
                    KurisuDomainRender.spawn(e);
                }else if(e.kind()==FX_SWORD){
                    KurisuSwordRender.start(e.owner(),Math.max(20,e.life()));
                    playSound(e.kind(),e.position());
                }else{
                    KurisuSkillRender.spawn(e);
                    if(e.kind()!=FX_SUPPER_MARK||e.size()>=32)playSound(e.kind(),e.position());
                    var p=Minecraft.getInstance().player;
                    if(p!=null&&p.distanceToSqr(e.position())<22*22&&(e.kind()==FX_THUNDER||e.kind()==FX_EXECUTE))Client.shake(2);
                }
            }
        }
    }

    private static SimpleSoundInstance domainMusic;
    private static void updateDomainMusic(Minecraft mc, boolean inside){
        if(!inside){if(domainMusic!=null){mc.getSoundManager().stop(domainMusic);domainMusic=null;}return;}
        if(domainMusic==null&&mc.options.getSoundSourceVolume(SoundSource.MUSIC)>0&&mc.options.getSoundSourceVolume(SoundSource.MASTER)>0){
            domainMusic=new SimpleSoundInstance(new ResourceLocation("jujutsu_kaisen_cursed_paths","kurisu_domain_loop"),
                SoundSource.MUSIC,.72f,1f,SoundInstance.createUnseededRandom(),true,0,SoundInstance.Attenuation.NONE,0,0,0,true);
            mc.getSoundManager().play(domainMusic);
        }
    }

    private static void playSound(int kind,Vec3 at){
        String cue=switch(kind){
            case FX_BAPTISM -> "baptism"; case KurisuFx.FLAME -> "flame"; case KurisuFx.SPEARS -> "spear";
            case KurisuFx.GATE -> "gate"; case FX_SWORD -> "sword"; case FX_THUNDER -> "thunder";
            case KurisuFx.STORM -> "storm"; case FX_EXECUTE -> "execute"; case FX_SUPPER_MARK -> "supper_charge";
            case KurisuFx.SUPPER_BLAST -> "supper_blast"; case KurisuFx.PURE_MELEE -> "pure_melee";
            default -> null;
        };
        if(cue==null)return;
        var mc=Minecraft.getInstance();
        mc.getSoundManager().play(new SimpleSoundInstance(
            SoundEvent.createVariableRangeEvent(new ResourceLocation("jujutsu_kaisen_cursed_paths","kurisu_"+cue)).getLocation(),
            cue.equals("domain_loop")?SoundSource.MUSIC:SoundSource.PLAYERS, cue.equals("domain_loop")?0.72f:1f, 1f,
            SoundInstance.createUnseededRandom(), cue.equals("domain_loop"), 0, SoundInstance.Attenuation.LINEAR, at.x,at.y,at.z,false));
    }

    @SubscribeEvent public static void world(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES||SCENES.isEmpty())return;
        var mc=Minecraft.getInstance(); if(mc.level==null)return;
        Vec3 cam=e.getCamera().getPosition(); PoseStack ps=e.getPoseStack(); ps.pushPose(); ps.translate(-cam.x,-cam.y,-cam.z);
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableCull();RenderSystem.depthMask(false);RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b=Tesselator.getInstance().getBuilder();
        // 必须兜底：这里一旦抛异常，Tesselator 会停在“已 begin 未 end”、depthMask 也恢复不了，
        // 之后同一渲染阶段里别的角色特效（在 Client.render 之前注册）就全部画不出来。
        try{
            b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            long now=mc.level.getGameTime(); for(Scene s:List.copyOf(SCENES)) drawScene(b,ps,cam,s,now-s.born());
            var mesh=b.end(); if(mesh!=null)BufferUploader.drawWithShader(mesh);
        }catch(Throwable t){
            try{b.endOrDiscardIfEmpty();}catch(Throwable ignored){}
        }finally{
            RenderSystem.depthMask(true);RenderSystem.enableCull();RenderSystem.disableBlend();ps.popPose();
        }
    }

    private static int color(int rgb,double a){return ((int)Math.max(0,Math.min(255,a))<<24)|rgb;}
    private static Vec3 flat(Vec3 d){Vec3 v=d==null?new Vec3(0,0,1):d.multiply(1,0,1);return v.lengthSqr()<.01?new Vec3(0,0,1):v.normalize();}
    private static void v(BufferBuilder b,PoseStack ps,Vec3 p,int c){b.vertex(ps.last().pose(),(float)p.x,(float)p.y,(float)p.z).color(c>>16&255,c>>8&255,c&255,c>>>24).endVertex();}
    private static void quad(BufferBuilder b,PoseStack ps,Vec3 a,Vec3 c,Vec3 d,Vec3 e,int col){v(b,ps,a,col);v(b,ps,c,col);v(b,ps,d,col);v(b,ps,e,col);}
    private static void beam(BufferBuilder b,PoseStack ps,Vec3 a,Vec3 z,double width,int col,Vec3 cam){Vec3 d=z.subtract(a);if(d.lengthSqr()<.001)return;Vec3 side=cam.subtract(a).cross(d).normalize().scale(width);quad(b,ps,a.subtract(side),a.add(side),z.add(side),z.subtract(side),col);}
    private static void ring(BufferBuilder b,PoseStack ps,Vec3 at,double r,double w,int col){for(int i=0;i<32;i++){double a=i*Math.PI/16,n=(i+1)*Math.PI/16;Vec3 p=new Vec3(Math.cos(a),0,Math.sin(a)),q=new Vec3(Math.cos(n),0,Math.sin(n));quad(b,ps,at.add(p.scale(r-w)),at.add(p.scale(r+w)),at.add(q.scale(r+w)),at.add(q.scale(r-w)),col);}}
    private static void drawScene(BufferBuilder b,PoseStack ps,Vec3 cam,Scene s,long age){
        if(s.kind()!=FX_BAPTISM)return;
        double t=Math.max(0,Math.min(1,age/(double)Math.max(1,s.life())));
        Vec3 at=s.at();
        beam(b,ps,at.add(0,30,0),at,.055,color(WHITE,245*(1-t)),cam);
        ring(b,ps,at,1.2+t*1.1,.035,color(AMBER,220*(1-t)));
    }
    private static long now(){var level=Minecraft.getInstance().level;return level==null?0:level.getGameTime();}

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||!mc.player.isAlive()){
            KurisuPhoton.stopAll();KurisuHornRender.clear();KurisuSkillRender.clear();KurisuSwordRender.clear();KurisuDomainRender.clear();SCENES.clear();
        }else if(mc.player.level()!=lastLevel){if(lastLevel!=null){KurisuPhoton.stopAll();KurisuHornRender.clear();KurisuSkillRender.clear();KurisuSwordRender.clear();KurisuDomainRender.clear();SCENES.clear();}lastLevel=mc.player.level();}
        SCENES.removeIf(s->now()-s.born()>=s.life());
        updateDomainMusic(mc,mc.player!=null&&mc.player.isAlive()&&KurisuDomainRender.inside(mc.player));
        KurisuPhoton.tick();
        if(mc.player!=null&&mc.level!=null&&HORN_TEST)hornSelfTest(mc);
        else if(mc.player!=null&&mc.level!=null&&(SELFTEST||"Dev".equals(mc.player.getGameProfile().getName())))selfTest(mc);
        var d=character.CharacterClient.selected();
        if(d==null||!"kurisu".equals(d.id()))sanity=-1;
    }

    private static void selfTest(Minecraft mc){
        if(stDone)return;
        if(mc.screen!=null)mc.setScreen(null);
        if(!mc.player.isAlive()){
            try{mc.player.respawn();}catch(Throwable ignored){}
            return;
        }
        stTick++;
        if(stTick==2||stTick==100){
            mc.player.setXRot(12f);
            try{
                mc.player.connection.sendCommand("gamemode creative");
                mc.player.connection.sendCommand("effect give @s minecraft:resistance 9999 9 true");
                mc.player.connection.sendCommand("effect give @s minecraft:regeneration 9999 4 true");
            }catch(Throwable ignored){}
        }
        if(stIndex>=0&&stIndex<ST_KINDS.length&&stCapture>0&&--stCapture==0){
            shot(mc,"selftest_"+ST_KINDS[stIndex]);
        }
        if(stTick%60!=0)return;
        stIndex++;
        if(stIndex>=ST_KINDS.length){
            stDone=true;
            KurisuPhoton.stopAll();KurisuSkillRender.clear();KurisuSwordRender.clear();KurisuDomainRender.clear();
            return;
        }
        int kind=ST_KINDS[stIndex];
        KurisuPhoton.stopAll();KurisuSkillRender.clear();KurisuSwordRender.clear();KurisuDomainRender.clear();
        Vec3 look=mc.player.getLookAngle();
        Vec3 flat=new Vec3(look.x,0,look.z);
        flat=flat.lengthSqr()<1e-4?new Vec3(0,0,1):flat.normalize();
        Vec3 ground=groundPoint(mc,6);
        Vec3 nearGround=groundPoint(mc,4);
        int pid=mc.player.getId();
        switch(kind){
            case KurisuFx.FLAME -> receive(new Network.Effect(KurisuFx.FLAME,pid,nearGround,flat,8f,100,0));
            case KurisuFx.SPEARS -> {
                for(int i=0;i<6;i++){
                    double a=i*Math.PI/3;
                    Vec3 imp=ground.add(Math.cos(a)*1.3,0.8,Math.sin(a)*1.3);
                    Vec3 from=imp.add(Math.cos(a)*2.4,18,Math.sin(a)*2.4);
                    receive(new Network.Effect(KurisuFx.SPEARS,pid,imp,imp.subtract(from).normalize(),(float)i,30,0));
                }
                receive(new Network.Effect(KurisuFx.SPEAR_PIN,pid,ground,Vec3.ZERO,1f,60,0));
            }
            case KurisuFx.GATE -> {
                Vec3 g=mc.player.getEyePosition().add(flat.scale(3.5));
                receive(new Network.Effect(KurisuFx.GATE,pid,g,flat,3f,80,0));
                receive(new Network.Effect(KurisuFx.GATE_EAT,pid,g.add(0,0.4,0),flat,1f,16,0));
            }
            case KurisuFx.SWORD -> receive(new Network.Effect(KurisuFx.SWORD,pid,mc.player.getEyePosition(),look,1f,80,0));
            case KurisuFx.THUNDER -> {
                receive(new Network.Effect(KurisuFx.THUNDER,pid,ground,Vec3.ZERO,3.5f,40,0));
                receive(new Network.Effect(KurisuFx.SIN_HALO,pid,ground.add(0,1.2,0),Vec3.ZERO,1f,60,0));
            }
            case KurisuFx.STORM -> receive(new Network.Effect(KurisuFx.STORM,pid,mc.player.position(),Vec3.ZERO,10f,60,0));
            case KurisuFx.EXECUTE -> receive(new Network.Effect(KurisuFx.EXECUTE,pid,ground.add(0,1.2,0),look,1f,36,0));
            case KurisuFx.SUPPER_MARK -> {
                receive(new Network.Effect(KurisuFx.SUPPER_MARK,pid,mc.player.position(),look,32f,64,1));
                receive(new Network.Effect(KurisuFx.SUPPER_MARK,pid,ground.add(0,0.4,0),look,1f,64,0));
            }
            case KurisuFx.SUPPER_BLAST -> {
                receive(new Network.Effect(KurisuFx.SUPPER_BLAST,pid,mc.player.position(),Vec3.ZERO,32f,36,pid));
                receive(new Network.Effect(KurisuFx.HIT,pid,ground.add(0,1,0),Vec3.ZERO,2f,20,0));
            }
            case KurisuFx.FEATHERS -> receive(new Network.Effect(KurisuFx.FEATHERS,pid,ground,Vec3.ZERO,1f,80,0));
            case KurisuFx.DOMAIN -> receive(new Network.Effect(KurisuFx.DOMAIN,pid,mc.player.position(),flat,30,120,pid));
            default -> {}
        }
        stCapture=10;
    }

    /**
     * 号角专项自检：把四个阶段按时间轴跑一遍并各截一张图（第三视角，光柱侧看）。
     * <ol>
     *   <li>t=20 举角（READY）→ 28 截图；</li>
     *   <li>t=40 短按光柱（TAP）→ 46 转身 90° 侧看 → 54 截图；</li>
     *   <li>t=80 羽翼咏唱（WINGS）→ 92 / 122 两张；</li>
     *   <li>t=140 收羽翼 → t=150 圣光柱（PILLAR + 地面法阵/天裂）→ 158 / 182 / 208 三张。</li>
     * </ol>
     */
    private static final String[] HORN_STAGES={"ready","tap","wings","wings2","pillar_a","pillar_b","pillar_c",
        "live_wings","live_pillar_a","live_pillar_b"};
    private static void hornSelfTest(Minecraft mc){
        if(mc.screen!=null)mc.setScreen(null);
        if(!mc.player.isAlive()){
            try{mc.player.respawn();}catch(Throwable ignored){}
            return;
        }
        hornTick++;
        // r464：命令在测试存档里可能没开作弊，改用客户端侧控制（相机/视角都是客户端权威的）
        if(hornTick==2){
            try{mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);}catch(Throwable ignored){}
            mc.player.setXRot(22f);
            com.mojang.logging.LogUtils.getLogger().info("[来栖华自检] 起点 "+mc.player.position()+" 俯仰 "+mc.player.getXRot());
        }
        if(hornShot>0&&--hornShot==0)shot(mc,"horn_"+HORN_STAGES[Math.max(0,Math.min(HORN_STAGES.length-1,hornStage))]);
        if(hornTick==20){
            hornStage=0;
            KurisuPhoton.play(KurisuSkills.HORN,KurisuHorn.V_READY,mc.player.position(),mc.player.getLookAngle(),20,mc.player.getId());
            hornShot=8;
        }else if(hornTick==40){
            hornStage=1;
            KurisuHornRender.tapBeam(mc.player.getEyePosition(),mc.player.getLookAngle(),60);
            KurisuPhoton.play(KurisuSkills.HORN,KurisuHorn.V_TAP,mc.player.getEyePosition(),mc.player.getLookAngle(),60,mc.player.getId());
        }else if(hornTick==46){
            // 光柱方向固定在施法那一刻，人转 90° 就能从侧面看到"柱"
            mc.player.setYRot(mc.player.getYRot()+90f);
            hornShot=8;
        }else if(hornTick==80){
            hornStage=2;
            KurisuHornRender.channel(mc.player.getId(),120);
            KurisuPhoton.play(KurisuSkills.HORN,KurisuHorn.V_WINGS,mc.player.position(),mc.player.getLookAngle(),120,mc.player.getId());
            hornShot=12;
        }else if(hornTick==110){
            hornStage=3;
            hornShot=12;
        }else if(hornTick==140){
            KurisuHornRender.clear();
            KurisuPhoton.stop(KurisuSkills.HORN,KurisuHorn.V_WINGS);
            mc.player.setXRot(30f);
        }else if(hornTick==150){
            hornStage=4;
            hornGround=groundPoint(mc,9);
            com.mojang.logging.LogUtils.getLogger().info("[来栖华自检] 圣光柱落点 "+hornGround);
            KurisuHornRender.ritual(hornGround,120);
            KurisuPhoton.play(KurisuSkills.HORN,KurisuHorn.V_PILLAR,hornGround,Vec3.ZERO,120,mc.player.getId());
            hornShot=8;
        }else if(hornTick==176){
            hornStage=5;
            hornShot=6;
        }else if(hornTick==196){
            hornStage=6;
            mc.player.setXRot(48f);
            hornShot=12;
        }else if(hornTick==250){
            // 真实链路：走服务端命令 → KurisuHorn.autoTest（按下/心跳/松手都在服务端跑）
            KurisuPhoton.stopAll();KurisuHornRender.clear();
            mc.player.setXRot(18f);
            try{mc.player.connection.sendCommand("jjksp kurisuhorn auto");}catch(Throwable t){
                com.mojang.logging.LogUtils.getLogger().error("[来栖华自检] auto 命令发送失败",t);
            }
        }else if(hornTick==258){
            hornStage=7;   // +8 刻服务端刚展开羽翼
            hornShot=10;
        }else if(hornTick==288){
            hornStage=8;   // 松手后光柱已落下
            hornShot=8;
        }else if(hornTick==320){
            hornStage=9;
            hornShot=8;
        }
    }

    /** 客户端侧求准星落点：前方 {@code dist} 格处向下探地面，光柱才不会悬空/糊脸。 */
    private static Vec3 groundPoint(Minecraft mc,double dist){
        Vec3 look=mc.player.getLookAngle();
        Vec3 flat=new Vec3(look.x,0,look.z);
        if(flat.lengthSqr()<1e-4)flat=new Vec3(0,0,1);
        flat=flat.normalize();
        Vec3 base=mc.player.position().add(flat.scale(dist));
        Vec3 from=base.add(0,10,0);
        var hit=mc.level.clip(new ClipContext(from,from.add(0,-42,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
        return hit.getType()==HitResult.Type.MISS?base:hit.getLocation();
    }

    private static void shot(Minecraft mc,String name){
        try{
            new File(mc.gameDirectory,"screenshots").mkdirs();
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,name+".png",mc.getMainRenderTarget(),v->{});
            com.mojang.logging.LogUtils.getLogger().info("[来栖华自检] 截图 "+name);
        }catch(Throwable t){com.mojang.logging.LogUtils.getLogger().error("[来栖华自检] 截图失败",t);}
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post e){
        if(sanity<0)return;
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.options.hideGui)return;
        GuiGraphics g=e.getGuiGraphics();
        int w=g.guiWidth(), h=g.guiHeight();
        int barW=120, x=(w-barW)/2, y=h-52;
        g.fill(x-1,y-1,x+barW+1,y+7,0xAA000000);
        int fill=(int)(barW*(sanity/100.0));
        g.fill(x,y,x+fill,y+6,0xFFFFD77A);
        g.drawString(mc.font,"理智 "+sanity+"%",x,y-11,0xFFFFF6D8,true);
    }
    private KurisuVisuals(){}
}
