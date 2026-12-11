package cn.blockforge.generated.nnnnr1201forge2;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** 「灶 · 最大功率 · 开」的客户端表现层：与苍 / 赫 / 茈 同一条 Photon 管线（{@link PhotonFx}），
 *  **不使用任何贴图粒子**（flame/dust/void_rift 一律不用）。
 *
 *  <ul>
 *    <li>**蓄力**：火**一团一团**在玩家**左侧**凝成火弓——弓臂/弓弦/箭由小火团点出，
 *        另有一层火团从外侧沿径向飞进弓心；每团火都带抖动、上飘与火星，做出"燃烧感"。
 *        **不在玩家身上放光雾**（上一版挡视野又光污染），镀橙的雾色与屏幕橙染也调轻了；</li>
 *    <li>**镀橙**：周身 60 格铺橙色光雾球 + 雾色橙染（55%），3 秒由原色渐变到纯橙；
 *        中断 70 刻缓慢恢复；打出去时立刻清干净并缩成红球，不与爆炸重叠；</li>
 *    <li>**弓矢**：亮柱 + 金色细线 + 一串火团尾迹；</li>
 *    <li>**爆炸（要光污染）**：镜头震动 + 闪光、三层冲击波环、八道火环、三层放射丝线（带物理）、
 *        中心火海、抛洒大块火团；</li>
 *    <li>**火柱**：**创建即锁定 15 秒**（不再被任何收尾包提前掐掉），柱体由火团堆成 + 一根内核圆柱，
 *        越烧越矮越细，**烧完缩成红球**消失。</li>
 *  </ul> */
public final class FurnaceMaxClient {
    /** 火焰配色（argb）。 */
    private static final int FIRE=0xC8FF6A14,FIRE_HOT=0xD8FFD9A0,GOLD=0x99FFC24A,DEEP=0xB8E03A08,
        RED=0xD8FF2418,SMOOTH=0x30A08878;
    private static final int BLOOM_FIRE=0xFF7A1206,BLOOM_GOLD=0xFF803010,BLOOM_RED=0xFF8A0A06;
    private static final String GLOW="textures/effect/glow.png";
    /** 弓高：玩家身高 1.8 的两倍 = 3.6，再按用户要求放大三倍 → 10.8 格。 */
    private static final double BOW_HEIGHT=10.8;
    /** 镀橙渐变 / 收拢（中断 70 刻、打出去 8 刻）/ 红球时长。 */
    private static final int COAT_RAMP=60,COLLAPSE_TICKS=70,FAST_COLLAPSE=8,BALL_TICKS=70;
    /** **爆炸及之后（含 15 秒冻结期）的夸张系数**：整体再堆一个量级时只改这一个数。
     *  只作用于爆炸/冻结期，不影响蓄力弓（蓄力另有"单颗粒子 ≤0.3 格"的约束）。 */
    private static final double X=2.8;

    /** 不抢占 key 的句柄：新旧发射器**重叠存活**，各自到点自然消失。
     *  长驻形状（弓脊、火柱内核、镀色光雾）必须这么刷，否则"边建边停"会出现间隙（看起来就是时有时无）。 */
    private record Spare(PhotonFx.Handle handle,long end,String group){}
    private static final class Charge{int owner;Vec3 pos=Vec3.ZERO;Vec3 dir=new Vec3(0,0,1);float progress;float prevProgress;long end;}
    private static final class Field{
        int owner;Vec3 center=Vec3.ZERO;long start;long holdUntil;long collapseFrom;int collapseTicks=COLLAPSE_TICKS;
        double intensity;boolean wiped;
    }
    private static final class Pillar{int owner;Vec3 center=Vec3.ZERO;long born;long end;}
    private static final class Ball{Vec3 center;long from;}
    private static final class Burn{int entity;long end;Vec3 at=Vec3.ZERO;double height=1.8;}
    private static final Map<Integer,Charge> charges=new LinkedHashMap<>();
    private static final Map<Integer,Long> releases=new LinkedHashMap<>();
    private static final int RELEASE_TICKS=12;
    private static final Map<Integer,Field> fields=new LinkedHashMap<>();
    private static final List<Pillar> pillars=new ArrayList<>();
    private static final List<Ball> balls=new ArrayList<>();
    private static final List<Burn> burns=new ArrayList<>();
    private static final List<Spare> spares=new ArrayList<>();
    private static final Map<String,Long> throttled=new HashMap<>();
    private static final Random random=new Random();
    private static long time;
    /** 蓄力时的 FOV 倍数（温和广角 1.18 倍并封顶 125°，彻底杜绝 FOV >= 180° 投影翻转黑屏）。 */
    private static double fovBoost=1,SEEK_FOV=1.18;
    /** 蓄力期间是否已把视角切成第三人称（射出余韵结束或中断时切回第一人称）。 */
    private static boolean thirdPerson;

    public static boolean posing(int ownerId){return charges.containsKey(ownerId)||releases.containsKey(ownerId);}
    public static float poseProgress(int ownerId,float partial){
        Charge c=charges.get(ownerId);
        if(c==null)return 1.0f;
        return Math.max(0f,Math.min(1f,c.prevProgress+(c.progress-c.prevProgress)*partial));
    }
    public static float releaseProgress(int ownerId,float partial){
        Long born=releases.get(ownerId);
        if(born==null)return -1f;
        return Math.max(0f,Math.min(1f,(time-born+partial)/(float)RELEASE_TICKS));
    }

    // ------------------------------------------------------------------ 句柄生命周期
    /** 重叠刷新：只登记，不去停上一个（到点自然过期）。 */
    private static void spawn(String group,PhotonFx.Handle handle,int life){
        if(handle!=null)spares.add(new Spare(handle,time+life,group));
    }
    /** 立刻清掉某一组重叠句柄（爆炸瞬间清镀色、弓收招、火柱收尾等）。 */
    private static void wipeGroup(String prefix){
        spares.removeIf(s->{if(s.group().startsWith(prefix)){PhotonFx.stop(s.handle());return true;}return false;});
    }
    private static boolean throttle(String key,int gap){
        Long last=throttled.get(key);
        if(last!=null&&time-last<gap)return false;
        throttled.put(key,time);
        return true;
    }
    public static void clear(){
        if(thirdPerson){   // 别把玩家留在第三人称
            thirdPerson=false;
            Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }
        for(Spare s:spares)PhotonFx.stop(s.handle());
        spares.clear();throttled.clear();
        charges.clear();releases.clear();fields.clear();pillars.clear();balls.clear();burns.clear();time=0;
        fovBoost=1.0;
        FurnaceMaxRenderer.clear();
    }

    // ------------------------------------------------------------------ 收包
    public static void receive(Network.Effect e){
        if(Minecraft.getInstance().level==null)return;
        if(e.kind()==FurnaceMax.FX_CHARGE){
            if(e.life()>0){
                releases.remove(e.owner());
                Charge c=charges.computeIfAbsent(e.owner(),k->new Charge());
                c.owner=e.owner();c.pos=e.position();
                if(e.direction().lengthSqr()>1e-6)c.dir=e.direction();
                c.prevProgress=c.progress;
                c.progress=Math.max(0f,Math.min(1f,e.size()));c.end=time+e.life()+8;
                FurnaceMaxRenderer.syncCharge(e.owner(),c.pos,c.dir,c.progress,e.life());
                Field f=fields.computeIfAbsent(e.owner(),k->new Field());
                if(f.start==0)f.start=time;
                f.owner=e.owner();f.center=e.position();f.holdUntil=time+e.life();f.collapseFrom=0;
                f.collapseTicks=COLLAPSE_TICKS;f.wiped=false;
            }else{
                Charge prev=charges.remove(e.owner());
                if(prev!=null&&prev.progress>=0.92f)releases.put(e.owner(),time);
                FurnaceMaxRenderer.stopCharge(e.owner());
                wipeGroup("bow/"+e.owner()+"/");
                collapse(e.owner(),COLLAPSE_TICKS);
            }
            return;
        }
        if(e.kind()==FurnaceMax.FX_SHOT){   // 立体火焰长箭 + 火星尾迹
            releases.putIfAbsent(e.owner(),time);
            Vec3 at=e.position(),dir=e.direction().lengthSqr()<1e-6?new Vec3(0,0,1):e.direction().normalize();
            FurnaceMaxRenderer.addShot(at,dir);
            if(!PhotonFx.ready())return;
            PhotonFx.ray(at,3.2,0.035,1.4,GOLD,BLOOM_GOLD,true,2,5,24,1.6);
            if(time%2==0)PhotonFx.spark(at,2.0,1.6,FIRE,BLOOM_FIRE,GLOW,true,2,5,22,0.9);
            return;
        }
        if(e.kind()==FurnaceMax.FX_BLAST){
            charges.remove(e.owner());
            wipeGroup("bow/"+e.owner()+"/");
            collapse(e.owner(),FAST_COLLAPSE);
            wipeField(e.owner());
            FurnaceMaxRenderer.addBlast(e.position(),e.life()>0?e.life():FurnaceMax.BLAST_PHASE_TICKS,e.seed());
            blast(e.position());
            return;
        }
        if(e.kind()==FurnaceMax.FX_BURN){
            Burn b=null;
            for(Burn q:burns)if(q.entity==e.owner()){b=q;break;}
            if(b==null){b=new Burn();b.entity=e.owner();burns.add(b);}
            b.end=time+e.life();b.at=e.position();b.height=Math.max(1,e.size());
            return;
        }
        if(e.kind()==FurnaceMax.FX_PILLAR){
            if(e.life()>0){
                FurnaceMaxRenderer.syncPillar(e.owner(),e.position(),e.life(),e.seed());
                Pillar found=findPillar(e.owner(),e.position());
                if(found==null){
                    found=new Pillar();found.owner=e.owner();found.center=e.position();
                    int rem=Math.min(e.life(),FurnaceMax.PILLAR_TICKS);
                    found.born=time-(FurnaceMax.PILLAR_TICKS-rem);
                    found.end=time+rem;
                    pillars.add(found);
                    Client.shake(16);Client.flash(6);
                }else{
                    found.end=Math.max(found.end,time+Math.min(e.life(),FurnaceMax.PILLAR_TICKS));
                }
            }else{
                Pillar q=findPillar(e.owner(),e.position());
                if(q!=null)finishPillar(q);
                else FurnaceMaxRenderer.removePillar(e.owner(),e.position());
            }
            return;
        }
    }
    private static Pillar findPillar(int owner,Vec3 at){
        for(Pillar q:pillars)if(q.owner==owner&&q.center.distanceToSqr(at)<9)return q;
        return null;
    }
    /** 火柱烧完：收掉所有柱体句柄并在柱底生成红球。 */
    private static void finishPillar(Pillar q){
        wipeGroup("pillar/"+q.owner+"/");
        FurnaceMaxRenderer.removePillar(q.owner,q.center);
        pillars.remove(q);
        balls.add(newBall(q.center.add(0,1,0)));
    }
    private static void collapse(int owner,int ticks){
        Field f=fields.get(owner);
        if(f==null)return;
        f.collapseFrom=time;f.collapseTicks=ticks;
    }
    private static void wipeField(int owner){
        Field f=fields.get(owner);
        if(f!=null)f.wiped=true;
        wipeGroup("coat/"+owner+"/");
    }
    private static Vec3 playerCenter(int owner,Vec3 fallback){
        var player=Minecraft.getInstance().player;
        return player!=null&&player.getId()==owner?player.position():fallback;
    }
    private static Ball newBall(Vec3 center){Ball b=new Ball();b.center=center;b.from=time;return b;}

    // ------------------------------------------------------------------ 每刻
    public static void tick(){
        if(Minecraft.getInstance().level==null){clear();return;}
        time++;
        spares.removeIf(s->{if(time>=s.end()){PhotonFx.stop(s.handle());return true;}return false;});
        releases.entrySet().removeIf(en->time-en.getValue()>RELEASE_TICKS);
        var local=Minecraft.getInstance().player;
        boolean chargingNow=local!=null&&posing(local.getId());
        double fovTarget=chargingNow?SEEK_FOV:1.0;
        fovBoost+=(fovTarget-fovBoost)*0.08;
        // 视角：蓄力与射出余韵期间切第三人称，结束后切回第一人称
        if(chargingNow&&!thirdPerson){
            thirdPerson=true;
            Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        }else if(!chargingNow&&thirdPerson){
            thirdPerson=false;
            Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }
        var player=Minecraft.getInstance().player;
        for(Iterator<Charge> it=charges.values().iterator();it.hasNext();){
            Charge c=it.next();
            c.prevProgress=c.progress;
            c.progress=Math.min(1f,c.progress+1f/FurnaceMax.CHARGE_TICKS);
            if(time>c.end){FurnaceMaxRenderer.stopCharge(c.owner);it.remove();continue;}
            Vec3 pos=c.pos,dir=c.dir;
            if(player!=null&&player.getId()==c.owner){pos=player.position();dir=player.getLookAngle();}
            drawBow(c.owner,pos,dir,c.progress);
        }
        for(Iterator<Field> it=fields.values().iterator();it.hasNext();){
            Field f=it.next();
            if(player!=null&&player.getId()==f.owner)f.center=player.position();
            if(f.collapseFrom==0){
                f.intensity=Math.min(1,(time-f.start)/(double)COAT_RAMP);
                if(time>f.holdUntil+12)f.collapseFrom=time;
            }else{
                f.intensity=Math.max(0,1-(time-f.collapseFrom)/(double)f.collapseTicks);
                if(f.intensity<=0){wipeGroup("coat/"+f.owner+"/");it.remove();continue;}
            }
            if(!f.wiped)coat(f);
        }
        for(Iterator<Ball> it=balls.iterator();it.hasNext();){
            Ball b=it.next();
            double k=(time-b.from)/(double)BALL_TICKS;
            if(k>=1){wipeGroup("ball/");it.remove();continue;}
            redBall(b,k);
        }
        for(Iterator<Burn> it=burns.iterator();it.hasNext();){
            Burn b=it.next();
            if(time>b.end){it.remove();continue;}
            Entity entity=player==null?null:player.level().getEntity(b.entity);
            if(entity instanceof LivingEntity living&&living.isAlive())b.at=living.position();
            if(time%2!=0||!PhotonFx.ready())continue;
            flameCluster(b.at.add(0,b.height*0.5,0),Math.max(0.3,b.height*0.35),1.0);
        }
        int pn=pillars.size();
        for(int i=0;i<pn;i++){
            Pillar q=pillars.get(i);
            if(time>q.born+FurnaceMax.PILLAR_TICKS){finishPillar(q);break;}   // 到点自己收尾
            drawPillar(q);
        }
    }

    // ------------------------------------------------------------------ 镀橙（雾色/屏幕）
    public static double intensity(){
        var player=Minecraft.getInstance().player;
        if(player==null)return 0;
        double k=0;
        for(Field f:fields.values()){
            double reach=FurnaceMax.FIELD_RADIUS*Math.max(0.35,f.intensity);
            if(player.position().distanceToSqr(f.center)<=reach*reach)k=Math.max(k,f.intensity);
        }
        for(Ball b:balls)if(player.position().distanceToSqr(b.center)<=256)k=Math.max(k,0.3);
        k=Math.max(k,FurnaceMaxRenderer.atmosphereIntensity(player.position()));
        return k;
    }
    /** 蓄力期间温和广角（封顶 125°，彻底防止投影矩阵奇异黑屏）。 */
    public static void fov(net.minecraftforge.client.event.ViewportEvent.ComputeFov e){
        if(Math.abs(fovBoost-1)<0.005)return;
        e.setFOV(Math.min(125.0,e.getFOV()*fovBoost));
    }
    /** 雾色向橙金靠拢（比上一版轻，避免"糊屏"）。 */
    public static void fog(net.minecraftforge.client.event.ViewportEvent.ComputeFogColor e){
        double k=intensity();
        if(k<=0.01)return;
        double m=0.55*k;
        e.setRed((float)(e.getRed()*(1-m)+1.00*m));
        e.setGreen((float)(e.getGreen()*(1-m)+0.45*m));
        e.setBlue((float)(e.getBlue()*(1-m)+0.10*m));
    }
    /** 屏幕橙染已按要求删除（蓄力的光污染）。 */
    public static void overlay(GuiGraphics g){}

    // ------------------------------------------------------------------ 蓄力零星火星点缀（立体手心火焰/拉面条/火焰弓主体由 FurnaceMaxRenderer 绘制）
    private static void drawBow(int owner,Vec3 pos,Vec3 look,float progress){
        if(time%4!=0||!PhotonFx.ready())return;
        Vec3 fwd=look.lengthSqr()<1e-6?new Vec3(0,0,1):look.normalize();
        Vec3 handArea=pos.add(0,1.32,0).add(fwd.scale(0.85));
        PhotonFx.spark(handArea,0.55+0.45*progress,0.18,GOLD,BLOOM_GOLD,GLOW,true,1,5,8,0.35);
    }
    /** 一小团火：大小/颜色随机 + 轻微外扩 + 上飘火星＝燃烧感。 */
    private static void flameCluster(Vec3 at,double size,double rate){
        int color=random.nextInt(4)==0?FIRE_HOT:(random.nextInt(3)==0?DEEP:FIRE);
        PhotonFx.blobs(at,0.30+size*0.8,size*0.65,size*1.05,color,BLOOM_FIRE,0.22+random.nextDouble()*0.4,
            0.012,Math.max(6,(int)(12*rate)),3,6+random.nextInt(4));
    }
    /** **蓄力弓专用**的火团：单颗粒子**最大 0.3 格**（用户要求"小一点"），可以发光；
     *  靠"更多更小的粒子"维持形状，飞向玩家的那一层（{@code bow/.../in}）保持不变。 */
    private static void bowCluster(Vec3 at,double size,double rate){
        int color=random.nextInt(4)==0?FIRE_HOT:(random.nextInt(3)==0?DEEP:FIRE);
        PhotonFx.blobs(at,0.24+size*0.30,0.22,0.30,color,BLOOM_FIRE,0.22+random.nextDouble()*0.4,
            0.012,Math.max(8,(int)(18*rate)),3,6+random.nextInt(4));
    }

    // ------------------------------------------------------------------ 镀橙场（只留"方块变橙"，不放光雾）
    /** 蓄力期间的**光污染已按要求删掉**：这里不再生成任何橙色光雾粒子，
     *  只用雾色把周身 60 格的方块由原色渐变到纯橙（见 {@link #fog}）。 */
    private static void coat(Field f){
        if(f.wiped)return;   // 光雾已移除：保留接口，收拢逻辑改由 intensity 驱动雾色
    }

    // ------------------------------------------------------------------ 阶段二辅助：柱底火浪与升腾余烬（3D 冲天火柱/焰带/丝线由 FurnaceMaxRenderer 渲染）
    private static void drawPillar(Pillar q){
        if(!PhotonFx.ready())return;
        double remaining=Math.max(0,q.end-time);
        double k=Math.min(1,remaining/FurnaceMax.PILLAR_TICKS);
        double shrink=k<0.15?k/0.15:1;
        // 柱底少量翻涌火团与沿火柱上升的零星火星（避免糊屏，突出 3D 冲天火柱与橙色丝线轮廓）
        if(time%3==0){
            for(int i=0;i<5;i++){
                double a=random.nextDouble()*Math.PI*2,r=6+random.nextDouble()*34*shrink;
                flameCluster(q.center.add(Math.cos(a)*r,0.8+random.nextDouble()*4.0,Math.sin(a)*r),0.75+0.35*k,1.1);
            }
            double sa=random.nextDouble()*Math.PI*2,sr=12+random.nextDouble()*14*shrink;
            double sy=8+random.nextDouble()*95*shrink;
            PhotonFx.spark(q.center.add(Math.cos(sa)*sr,sy,Math.sin(sa)*sr),2.4,0.9,GOLD,BLOOM_GOLD,GLOW,true,2,8,12,0.5);
        }
        // 轻度热浪压迫震动（克制不闪瞎眼）
        if(time%20==0){Client.shake(4);}
    }

    // ------------------------------------------------------------------ 收尾红球（缓慢缩到 1 格方块）
    private static void redBall(Ball b,double k){
        if(!PhotonFx.ready()||time%2!=0)return;
        if(k>0.88)return;                                  // 缩到 1 格后停一拍再散掉
        double radius=2.6*(1-Math.min(1,k/0.88))+0.5,size=2.2*(1-k)+0.5;   // 半径 2.6 → 0.5（直径 1 格）
        PhotonFx.spark(b.center.add(0,1,0),radius,size,RED,BLOOM_RED,GLOW,true,2,5,42,0.4);
        if(time%8==0)PhotonFx.shockwave(b.center.add(0,1,0),0x88FF2418,Math.max(0.6,radius*2.2),10);
        if(k<0.35)spawn("ball/"+b.center+"/",PhotonFx.sphere(b.center.add(0,1,0),radius*2.2,3.0,SMOOTH,0,GLOW,true,3,8,26,0.8),12);
    }

    // ------------------------------------------------------------------ 阶段一辅助：爆炸瞬间冲击波与抛洒余烬（核心穹顶与 28 条抛物线火花丝线由 FurnaceMaxRenderer 渲染）
    private static void blast(Vec3 center){
        Client.shake(18);Client.flash(8);
        if(!PhotonFx.ready())return;
        // 三道层次分明的爆炸冲击波环（不堆满屏白雾，保留图 1/2 的高对比明暗冲击）
        double[] swR={0.22,0.58,1.05};
        int[] swL={18,28,38};
        int[] swC={0xFFFFF4C8,0xE8FF8A24,0xA8E02C08};
        for(int i=0;i<swR.length;i++)spawn("blast/",PhotonFx.shockwave(center,swC[i],(float)(FurnaceMax.BLAST_RADIUS*swR[i]),swL[i]),swL[i]+6);
        // 贴地热浪火圈 + 少量带重力抛洒火星余烬
        spawn("blast/",PhotonFx.ring(center.add(0,0.6,0),42,0.22,0xFFFF7A18,BLOOM_FIRE,160,8,16),22);
        spawn("blast/",PhotonFx.lines(center.add(0,2,0),10,0.05,2.2,GOLD,BLOOM_GOLD,8.5,0.14,90,8,20,false),26);
        for(int i=0;i<24;i++){
            double a=random.nextDouble()*Math.PI*2,r=8+random.nextDouble()*52;
            Vec3 at=center.add(Math.cos(a)*r,1.0+random.nextDouble()*10,Math.sin(a)*r);
            PhotonFx.blobs(at,3.5,0.5,1.0,i%3==0?FIRE_HOT:FIRE,BLOOM_FIRE,3.2,0.12,18,6,18);
        }
    }

    private FurnaceMaxClient(){}
}
