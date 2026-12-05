package cn.blockforge.generated.nnnnr1201forge2;

import java.util.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import static cn.blockforge.generated.nnnnr1201forge2.Client.*;

public final class VoidBossClient {
    private static final Map<Integer,Long> shrines=new HashMap<>();
    private static final Set<Integer> blueShrines=new HashSet<>();
    private static final Map<Integer,Long> blueCasters=new HashMap<>();
    private static long time;
    private static final BbModel SHRINE=new BbModel("void_shrine","void_shrine");
    public static void renderShrine(PoseStack ps,net.minecraft.client.renderer.MultiBufferSource source,float age,int owner){boolean blue=blue(owner);SHRINE.render(ps,source,15728880,"awaken",age/20,blue?0.14f:1,blue?0.85f:1,1,1);}
    public static boolean blue(int owner){return blueCasters.getOrDefault(owner,0L)>time||shrine(owner)&&blueShrines.contains(owner);}
    public static void closeShrine(int owner){shrines.remove(owner);blueShrines.remove(owner);}
    public static void clear(){shrines.clear();blueShrines.clear();blueCasters.clear();time=0;}
    public static void tick(){time++;shrines.values().removeIf(end->end<time);blueShrines.retainAll(shrines.keySet());}
    public static void receive(Network.Effect e){if(e.kind()==144){if(e.seed()==1)blueCasters.put(e.owner(),time+e.life());else blueCasters.remove(e.owner());return;}if(e.kind()==112){shrines.put(e.owner(),time+e.life());if(e.seed()==1)blueShrines.add(e.owner());else blueShrines.remove(e.owner());return;}}
    public static boolean shrine(int owner){return shrines.containsKey(owner);}
    @SubscribeEvent public static void fog(ViewportEvent.ComputeFogColor e){var mc=Minecraft.getInstance();if(Client.inDomain())return;if(mc.level!=null&&mc.level.dimension()==VoidJourney.ARENA){e.setRed(0.022f);e.setGreen(0.008f);e.setBlue(0.042f);}}
    public static void domain(BufferBuilder b,PoseStack ps,Vec3 center,Vec3 shrine,Vec3 cam,float age,float fade,int owner){
        boolean blue=blue(owner);int accent=blue?0x269FFF:0xA145DB,light=blue?0x91E8FF:0xC965ED,eyeColor=blue?0xEE53CFFF:0xEEB25BEA;
        // r471：原「从神龛向四周发散的放射地裂」整段删除（32 条 ×8 段、r 到 184 格，黑粗线 + accent 细线，
        // 随八秒铃铛节拍闪白；就是截图里从神龛铺满地面的那些长射线）。地面不再从神龛发散任何线条。
        // 保留：祭坛咒纹、核心暗芒、四眼虚影 + 四角铃铛。
        for(int sign:new int[]{-1,1})for(int j=0;j<3;j++){Vec3 p=shrine.add(sign*(0.35+j*0.2),1.36,-0.8+j*0.22);ribbon(b,ps,p,p.add(sign*0.25,0,0.3),0.035,(0xDD000000|accent),cam);}
        Vec3 heart=shrine.add(0,3.45,0);
        for(int i=0;i<12;i++){double a=age*0.024+i*Math.PI/6;Vec3 p=heart.add(Math.cos(a)*1.4,Math.sin(a*2)*0.8,Math.sin(a)*1.4);ribbon(b,ps,p,p.lerp(heart,0.25),0.025,((int)(210*fade)<<24)|light,cam);}
        // 四眼虚影与四角铃铛同周期旋转，睁眼后俯视整个领域。
        Vec3 crown=shrine.add(0,10.5,0);
        for(int i=0;i<4;i++){double a=i*Math.PI/2+age*Math.PI/80;Vec3 p=crown.add(Math.cos(a)*3.8,0,Math.sin(a)*3.8),side=new Vec3(-Math.sin(a),0,Math.cos(a));double open=Math.min(1,age/30);
            Vec3 l=p.subtract(side.scale(0.9)),r=p.add(side.scale(0.9));
            ribbon(b,ps,l,p.add(0,0.35*open,0),0.06,eyeColor,cam);ribbon(b,ps,p.add(0,0.35*open,0),r,0.06,eyeColor,cam);ribbon(b,ps,r,p.add(0,-0.35*open,0),0.06,eyeColor,cam);ribbon(b,ps,p.add(0,-0.35*open,0),l,0.06,eyeColor,cam);ribbon(b,ps,p.add(0,-0.28*open,0),p.add(0,0.28*open,0),0.1,0xF4050109,cam);
        }
        // r470：原来这里有一圈 radius=200 的整圆（accent 色，0.65 宽）—— 那就是玩家说的「明显边界」，
        // 御厨子改成靠红雾收边，不再画边线。
    }
}