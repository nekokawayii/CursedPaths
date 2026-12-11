package character.kurisu;

import cn.blockforge.generated.nnnnr1201forge2.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraft.commands.Commands;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;

/**
 * 来栖华 · 邪去悔天梯。11 式 + 理智值系统。
 * 理智：净化/剥夺类技能会下降；<50 误伤队友；=0 失控 10 秒并无差别攻击（身边女仆被净化）。
 * 吃甜食恢复理智。
 */
@Mod.EventBusSubscriber(modid = "jujutsu_kaisen_cursed_paths")
public final class KurisuCombat {
    public static final String K_SANITY="KurisuSanity", K_BERSERK="KurisuBerserkUntil",
        K_NOHEAL="KurisuNoHealUntil", K_SWORD="KurisuSwordUntil", K_GATE="KurisuGateUntil";
    public static final int MAX_SANITY=100, DOMAIN_RADIUS=30, DOMAIN_TICKS=600;
    public static final int DOMAIN_FX_RADIUS=30;

    private record Flame(ServerLevel level, Vec3 center, long end, ServerPlayer owner) {}
    private record Gate(ServerLevel level, Vec3 center, Vec3 facing, long end, ServerPlayer owner) {}
    private record Domain(ServerPlayer owner, ServerLevel level, Vec3 center, Vec3 facing, long end) {}
    private static final List<Flame> FLAMES=new ArrayList<>();
    private static final List<Gate> GATES=new ArrayList<>();
    private static final List<Domain> DOMAINS=new ArrayList<>();
    /** 视觉自检：/jjksp kurisufx 按 1 秒间隔依次播放重做后的技能效果。 */
    private static final Map<UUID,java.util.ArrayDeque<Integer>> FX_QUEUE=new HashMap<>();
    /** 落雷眩晕：UUID → 结束刻；期间 Mob 关 AI、实体位移清零，到期后附加减速与虚弱。 */
    private static final Map<UUID,Long> STUNS=new HashMap<>();
    /** 圣光穿刺钉地：UUID → 结束刻；期间水平位移清零并持续下压。 */
    private static final Map<UUID,Long> PINS=new HashMap<>();
    private static boolean swordBypass, lightBurst;

    public static int sanity(Player p){var d=Curse.data(p);if(!d.contains(K_SANITY))return MAX_SANITY;return Math.max(0,Math.min(MAX_SANITY,d.getInt(K_SANITY)));}
    public static void addSanity(Player p,int delta){
        int v=Math.max(0,Math.min(MAX_SANITY,sanity(p)+delta));
        Curse.data(p).putInt(K_SANITY,v);
        if(delta<0)p.displayClientMessage(Component.literal("理智 -"+(-delta)+" · 当前 "+v).withStyle(net.minecraft.ChatFormatting.GOLD),true);
        else if(delta>0)p.displayClientMessage(Component.literal("理智 +"+delta+" · 当前 "+v).withStyle(net.minecraft.ChatFormatting.YELLOW),true);
        if(v<=0&&p instanceof ServerPlayer sp&&Curse.data(sp).getLong(K_BERSERK)<=sp.level().getGameTime()){
            Curse.data(sp).putLong(K_BERSERK,sp.level().getGameTime()+200);
            sp.displayClientMessage(Component.literal("理智归零：天使失控 10 秒！").withStyle(net.minecraft.ChatFormatting.RED),false);
        }
    }
    public static boolean berserk(Player p){return Curse.data(p).getLong(K_BERSERK)>p.level().getGameTime();}

    private static Vec3 flatLook(ServerPlayer p){
        Vec3 v=p.getLookAngle().multiply(1,0,1);
        return v.lengthSqr()<1e-4?new Vec3(0,0,1):v.normalize();
    }
    private static Vec3 groundAt(ServerLevel level,ServerPlayer ref,Vec3 at){
        Vec3 from=at.add(0,6,0), to=from.add(0,-16,0);
        var hit=level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,ref));
        return hit.getType()==HitResult.Type.MISS?at:hit.getLocation();
    }
    private static Vec3 aimPoint(ServerPlayer p,double dist){return p.getEyePosition().add(p.getLookAngle().scale(dist));}
    private static LivingEntity aimTarget(ServerPlayer p,double range){
        Vec3 eye=p.getEyePosition(),look=p.getLookAngle();
        LivingEntity best=null;double bestScore=range;
        for(var t:p.level().getEntitiesOfClass(LivingEntity.class,new AABB(eye,eye).inflate(range),x->x!=p&&x.isAlive()&&canHurt(p,x))){
            Vec3 to=t.getBoundingBox().getCenter().subtract(eye);double d=to.length();
            if(d>range||d<.01)continue;
            double dot=to.normalize().dot(look);
            if(dot<.55)continue;
            double score=d*(2-dot);
            if(score<bestScore){bestScore=score;best=t;}
        }
        return best;
    }
    private static ServerPlayer aimAlly(ServerPlayer p,double range){
        Vec3 eye=p.getEyePosition(),look=p.getLookAngle();
        ServerPlayer best=null;double bestScore=range;
        for(var t:p.level().getEntitiesOfClass(ServerPlayer.class,new AABB(eye,eye).inflate(range),x->x!=p&&x.isAlive()&&!CombatSettings.canHit(p,x))){
            Vec3 to=t.getBoundingBox().getCenter().subtract(eye);double d=to.length();
            if(d>range||d<.01)continue;
            double dot=to.normalize().dot(look);
            if(dot<.55)continue;
            double score=d*(2-dot);
            if(score<bestScore){bestScore=score;best=t;}
        }
        return best;
    }
    private static boolean canHurt(ServerPlayer p,LivingEntity t){
        if(t==null||t==p||!t.isAlive())return false;
        if(sanity(p)<50)return true;                     // 理智过低：开始误伤
        return CombatSettings.canHit(p,t);
    }
    private static List<LivingEntity> around(ServerPlayer p,Vec3 center,double radius){
        return p.level().getEntitiesOfClass(LivingEntity.class,new AABB(center,center).inflate(radius),
            t->t!=p&&t.isAlive()&&t.distanceToSqr(center)<=radius*radius&&canHurt(p,t));
    }
    private static void hurt(ServerPlayer p,LivingEntity t,float amount){
        if(t==null||!canHurt(p,t))return;
        t.invulnerableTime=0;
        CombatSettings.hurt(p,t,p.damageSources().indirectMagic(p,p),amount);
    }
    /** Legacy horn timeline only. Non-horn mechanics use rawFx below. */
    private static void play(ServerPlayer p,int skill,Vec3 at,Vec3 dir,int life){
        Network.send(p.serverLevel(),new Network.Effect(KurisuFx.PLAY,p.getId(),at,dir,skill,life,0));
    }
    private static void rawFx(ServerPlayer p,int kind,Vec3 at,Vec3 dir,float size,int life,long seed){
        rawFxOwner(p.serverLevel(),kind,p.getId(),at,dir,size,life,seed);
    }
    private static void rawFxOwner(ServerLevel level,int kind,int ownerId,Vec3 at,Vec3 dir,float size,int life,long seed){
        var e=new Network.Effect(kind,ownerId,at,dir,size,life,seed);
        level.getServer().getPlayerList().getPlayers().forEach(listener->{
            if(listener.level()!=level||listener.distanceToSqr(at)>128*128)return;
            Network.CHANNEL.send(PacketDistributor.PLAYER.with(()->listener),e);
        });
    }
    private static void stopFx(ServerPlayer p,int skill){
        Network.send(p.serverLevel(),new Network.Effect(KurisuFx.STOP,p.getId(),Vec3.ZERO,Vec3.ZERO,skill,0,0));
    }
    private static boolean cursedSpirit(LivingEntity t){
        String id=net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(t.getType()).getPath();
        return id.contains("curse")||id.contains("spirit")||id.contains("mahito")||id.contains("choso")
            ||t instanceof cn.blockforge.generated.nnnnr1201forge2.LowCurseEntity;
    }
    private static boolean casting(LivingEntity t){
        if(t.getPersistentData().getLong("NpcChannelUntil")>t.level().getGameTime())return true;
        if(t.getPersistentData().getLong("FinaleCastUntil")>t.level().getGameTime())return true;
        if(t instanceof ServerPlayer sp)
            return Skills.sealing(sp)||character.domain.DomainSealManager.sealing(sp)||cn.blockforge.generated.nnnnr1201forge2.BloodArts.casting(sp);
        return false;
    }

    // ------------------------------------------------------------ 施法入口
    public static void cast(ServerPlayer p,int skill){
        if(!(p.level() instanceof ServerLevel level))return;
        switch(skill){
            case KurisuSkills.BAPTISM -> {addSanity(p,-6);baptism(p);}
            case KurisuSkills.FLAME -> {addSanity(p,-2);flame(p,level);}
            case KurisuSkills.SPEARS -> {addSanity(p,-2);spears(p);}
            case KurisuSkills.GATE -> {addSanity(p,-1);gate(p,level);}
            case KurisuSkills.SWORD -> sword(p);
            case KurisuSkills.THUNDER -> thunder(p);
            case KurisuSkills.STORM -> {addSanity(p,-10);storm(p);}
            case KurisuSkills.EXECUTE -> execute(p);
            case KurisuSkills.HORN -> {addSanity(p,-5);horn(p);}
            // 长按松手的圣光柱多扣的理智在 KurisuHorn 里已经结算过一遍，这里不重复
            case KurisuSkills.SUPPER -> {addSanity(p,-15);supper(p);}
            case KurisuSkills.DOMAIN -> {addSanity(p,-8);domain(p,level);}
            default -> {}
        }
    }

    // 1 剥夺洗礼：金色细线，解除全部增益 + 15% 最大生命真伤
    private static void baptism(ServerPlayer p){
        LivingEntity t=aimTarget(p,28);
        Vec3 from=p.getEyePosition(),to=t==null?aimPoint(p,28):t.getBoundingBox().getCenter();
        rawFx(p,KurisuFx.BAPTISM,from,to,1f,40,t==null?0:t.getId());
        if(t==null)return;
        for(var eff:List.copyOf(t.getActiveEffects()))t.removeEffect(eff.getEffect());
        if(t instanceof ServerPlayer sp){character.gojo.Infinity.sever(sp);DomainAmplification.stop(sp);}
        t.invulnerableTime=0;
        CombatSettings.hurt(p,t,p.damageSources().indirectMagic(p,p),Math.max(1,t.getMaxHealth()*.15f));
        rawFx(p,KurisuFx.HIT,t.getBoundingBox().getCenter(),Vec3.ZERO,1f,18,t.getId());
    }

    // 2 赎罪之炎：身前 4 格地面铺开半径 8 金色火海，持续 10 秒掉血 + 禁疗
    private static void flame(ServerPlayer p,ServerLevel level){
        Vec3 look=flatLook(p);
        Vec3 at=groundAt(level,p,p.position().add(look.scale(4)));
        FLAMES.add(new Flame(level,at,level.getGameTime()+200,p));
        rawFx(p,KurisuFx.FLAME,at,look,8f,200,0);
    }

    // 3 圣光穿刺：锁定前方 24 格空中目标，6 根审判光枪追踪并钉地压制 3 秒
    private static void spears(ServerPlayer p){
        Vec3 eye=p.getEyePosition(), look=p.getLookAngle().normalize();
        List<LivingEntity> targets=new ArrayList<>();
        for(var t:around(p,p.position(),24)){
            Vec3 to=t.getBoundingBox().getCenter().subtract(eye);
            if(to.lengthSqr()<1e-4||to.normalize().dot(look)<0.35)continue;
            boolean air=!t.onGround()||t.isNoGravity()||t.getY()>p.getY()+2;
            if(air)targets.add(t);
        }
        if(targets.isEmpty()){
            Vec3 ground=groundAt(p.serverLevel(),p,p.position().add(flatLook(p).scale(12)));
            for(int i=0;i<6;i++){
                double ang=i*Math.PI/3;
                Vec3 impact=ground.add(Math.cos(ang)*1.4,0,Math.sin(ang)*1.4);
                Vec3 from=impact.add(Math.cos(ang)*2.4,18,Math.sin(ang)*2.4);
                Vec3 dir=impact.subtract(from).normalize();
                rawFx(p,KurisuFx.SPEARS,impact,dir,(float)i,30,0);
            }
            p.displayClientMessage(Component.literal("圣光穿刺：前方没有空中目标").withStyle(net.minecraft.ChatFormatting.GOLD),true);
            return;
        }
        Map<LivingEntity,Integer> counts=new LinkedHashMap<>();
        for(int i=0;i<6;i++){
            LivingEntity t=targets.get(i%targets.size());
            counts.merge(t,1,Integer::sum);
            double ang=i*Math.PI/3;
            Vec3 tc=t.getBoundingBox().getCenter();
            Vec3 from=tc.add(Math.cos(ang)*2.6,18,Math.sin(ang)*2.6);
            Vec3 dir=tc.subtract(from).normalize();
            rawFx(p,KurisuFx.SPEARS,tc,dir,(float)i,30,t.getId());
        }
        long pinUntil=p.level().getGameTime()+60;
        for(var entry:counts.entrySet()){
            LivingEntity t=entry.getKey();
            int cnt=entry.getValue();
            t.setNoGravity(false);
            t.setDeltaMovement(0,Math.min(t.getDeltaMovement().y,-1.6),0);
            t.hurtMarked=true;
            t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,100,5));
            hurt(p,t,Math.max(8,t.getMaxHealth()*.08f)*cnt);
            PINS.put(t.getUUID(),pinUntil);
            Vec3 ground=groundAt(p.serverLevel(),p,t.position());
            rawFx(p,KurisuFx.SPEAR_PIN,ground,Vec3.ZERO,1f,60,t.getId());
        }
        p.displayClientMessage(Component.literal("圣光穿刺 ×6（锁定 "+counts.size()+" 个空中目标）").withStyle(net.minecraft.ChatFormatting.GOLD),true);
    }

    // 4 天国之门·断章：金色法阵吞弹道、武器 10 秒失效
    private static void gate(ServerPlayer p,ServerLevel level){
        Vec3 at=p.getEyePosition().add(p.getLookAngle().scale(2.4)), facing=p.getLookAngle();
        GATES.add(new Gate(level,at,facing,level.getGameTime()+160,p));
        Curse.data(p).putLong(K_GATE,level.getGameTime()+160);
        rawFx(p,KurisuFx.GATE,at,facing,3f,160,0);
    }

    // 5 裁决光剑：附着自身或准星内友方玩家
    private static void sword(ServerPlayer p){
        ServerPlayer ally=aimAlly(p,8);
        ServerPlayer holder=ally!=null?ally:p;
        Curse.status(holder,K_SWORD,300);
        rawFxOwner(p.serverLevel(),KurisuFx.SWORD,holder.getId(),holder.getEyePosition(),holder.getLookAngle(),1f,300,0);
        if(ally!=null){
            p.displayClientMessage(Component.literal("裁决光剑：已为 "+ally.getName().getString()+" 附着圣光刃（15 秒）").withStyle(net.minecraft.ChatFormatting.GOLD),true);
            ally.displayClientMessage(Component.literal("获得裁决光剑：15 秒（无视护甲 · 对咒灵 ×2，其余 ×1.4）").withStyle(net.minecraft.ChatFormatting.GOLD),true);
        }else{
            p.displayClientMessage(Component.literal("裁决光剑：15 秒（无视护甲 · 对咒灵 ×2，其余 ×1.4）").withStyle(net.minecraft.ChatFormatting.GOLD),true);
        }
    }

    // 6 神罚·落雷：高举号角引下金色闪电，2 秒强制眩晕后附加减速与虚弱
    private static void thunder(ServerPlayer p){
        LivingEntity target=aimTarget(p,30);
        Vec3 at;
        if(target!=null){
            at=target.getBoundingBox().getCenter();
        }else{
            var hit=p.pick(30,1,false);
            if(hit.getType()!=HitResult.Type.MISS)at=hit.getLocation();
            else at=groundAt(p.serverLevel(),p,aimPoint(p,30));
        }
        Network.send(p.serverLevel(),new Network.Effect(KurisuFx.PLAY,p.getId(),p.position(),p.getLookAngle(),KurisuSkills.HORN,20,KurisuHorn.V_READY));
        rawFx(p,KurisuFx.THUNDER,at,Vec3.ZERO,3.5f,40,target==null?0:target.getId());
        for(var t:around(p,at,3.5)){
            hurt(p,t,Math.max(30,t.getMaxHealth()*.12f));
            STUNS.put(t.getUUID(),p.level().getGameTime()+40);
            if(t instanceof Mob m)m.setNoAi(true);
            if(t instanceof ServerPlayer sp)sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,40,10));
            rawFx(p,KurisuFx.SIN_HALO,t.getBoundingBox().getCenter(),Vec3.ZERO,1f,60,t.getId());
        }
    }

    // 7 净化风暴：展开天使之翼，击退敌人并清空 10 格内敌我全部增益/减益
    private static void storm(ServerPlayer p){
        Network.send(p.serverLevel(),new Network.Effect(KurisuFx.WINGS,p.getId(),p.position(),Vec3.ZERO,0,50,0));
        rawFx(p,KurisuFx.STORM,p.position(),Vec3.ZERO,10f,60,0);
        for(var t:p.level().getEntitiesOfClass(LivingEntity.class,new AABB(p.position(),p.position()).inflate(10),
                x->x.isAlive()&&x.distanceToSqr(p.position())<=100)){
            for(var eff:List.copyOf(t.getActiveEffects()))t.removeEffect(eff.getEffect());
        }
        for(var t:around(p,p.position(),10)){
            hurt(p,t,Math.max(12,t.getMaxHealth()*.1f));
            Vec3 push=t.position().subtract(p.position()).multiply(1,0,1);
            if(push.lengthSqr()>.01){
                Vec3 n=push.normalize();
                t.push(n.x*1.8,0.9,n.z*1.8);
                t.hurtMarked=true;
            }
        }
    }

    // 8 破魔·重击：未施术 25% 斩杀；正在施术削减至 8% 并强制打断
    private static void execute(ServerPlayer p){
        LivingEntity t=aimTarget(p,3.5);
        if(t==null){p.displayClientMessage(Component.literal("破魔：前方 3 格内没有目标").withStyle(net.minecraft.ChatFormatting.GRAY),true);return;}
        boolean open=!casting(t);
        if(!open){
            TechniqueSeverance.sever(t,false,p);
            t.getPersistentData().remove("NpcChannelUntil");
            t.getPersistentData().remove("FinaleCastUntil");
        }
        rawFx(p,KurisuFx.EXECUTE,t.getBoundingBox().getCenter(),p.getLookAngle(),open?1f:0f,36,t.getId());
        CombatSettings.hurt(p,t,p.damageSources().indirectMagic(p,p),open?Math.max(40,t.getMaxHealth()*.25f):Math.max(10,t.getMaxHealth()*.08f));
        p.displayClientMessage(Component.literal(open?"破魔·重击：处决！":"破魔：目标正在施术，强制打断（伤害削减）").withStyle(net.minecraft.ChatFormatting.GOLD),true);
    }

    // 9 邪去悔天梯（号角）：短按=3 秒黄色光柱；长按松手=6 秒圣光柱。
    //   判定、移速 -50%、封技、伤害与"术式蒸发"都在 KurisuHorn 里，这里只按松手类型分流。
    private static void horn(ServerPlayer p){
        if(p.level().isClientSide)return;
        if(KurisuHorn.consumeReleaseKind()==1)KurisuHorn.pillar(p);
        else KurisuHorn.tap(p);
    }

    // 10 极之番·最后的晚餐：半径 32 格标记 + 3 秒后引爆
    private static void supper(ServerPlayer p){
        long now=p.level().getGameTime();
        Curse.status(p,"KurisuSupperCharge",60);
        Curse.data(p).putLong("KurisuSupperAt",now+64);
        int marked=0;
        for(var t:around(p,p.position(),32)){
            t.getPersistentData().putLong("KurisuSupperMark",now+64);
            rawFx(p,KurisuFx.SUPPER_MARK,t.getBoundingBox().getCenter(),p.getLookAngle(),1f,64,t.getId());
            marked++;
        }
        rawFx(p,KurisuFx.SUPPER_MARK,p.position(),p.getLookAngle(),32f,64,marked);
        p.displayClientMessage(Component.literal("最后的晚餐：蓄力 3 秒，标记目标 "+marked+" 个…").withStyle(net.minecraft.ChatFormatting.GOLD),true);
    }

    // 11 领域展开·天国之门
    private static void domain(ServerPlayer p,ServerLevel level){
        Vec3 center=p.position(), facing=flatLook(p);
        long end=level.getGameTime()+DOMAIN_TICKS;
        Domain d=new Domain(p,level,center,facing,end);
        DOMAINS.add(d);
        var life=new DomainClash.Lifecycle(){
            public boolean active(){return DOMAINS.contains(d);}
            public void extend(int ticks){}
            public void close(){DOMAINS.remove(d);}
        };
        DomainClash.opened(p,center,DOMAIN_RADIUS,life);
        rawFx(p,KurisuFx.DOMAIN,center,facing,DOMAIN_RADIUS,DOMAIN_TICKS,p.getId());
        p.displayClientMessage(Component.literal("领域展开 · 天国之门（半径 "+DOMAIN_RADIUS+" · 封印生得术式）").withStyle(net.minecraft.ChatFormatting.GOLD),false);
    }

    /** 领域内敌人的生得术式被封印（CharacterCasting.cast 会先查这里）。 */
    public static boolean sealed(Entity p){
        if(p==null)return false;
        long now=p.level().getGameTime();
        for(var d:DOMAINS)if(d.end()>now&&d.level()==p.level()&&d.owner()!=p&&p.position().distanceToSqr(d.center())<=DOMAIN_RADIUS*DOMAIN_RADIUS)return true;
        return false;
    }

    // ------------------------------------------------------------ 事件
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!(e.player instanceof ServerPlayer p))return;
        long now=p.level().getGameTime();
        var data=Curse.data(p);
        // 失控：无差别攻击 + 女仆净化
        if(data.getLong(K_BERSERK)>now){
            if(now%10==0){
                for(var t:around(p,p.position(),6)){
                    if(MaidBridge.isMaid(t)&&!t.getPersistentData().getBoolean("KurisuPurified")){
                        t.getPersistentData().putBoolean("KurisuPurified",true);
                        t.hurt(t.damageSources().magic(),100000f);
                        p.displayClientMessage(Component.literal("失控：身边的女仆被净化，契约解除").withStyle(net.minecraft.ChatFormatting.RED),false);
                        continue;
                    }
                    CombatSettings.hurt(p,t,p.damageSources().indirectMagic(p,p),10);
                }
            }
        }
        // 视觉自检队列
        var q=FX_QUEUE.get(p.getUUID());
        if(q!=null&&now%20==0){
            Integer next=q.poll();
            if(next==null)FX_QUEUE.remove(p.getUUID());
            else emitTestFx(p,next);
        }
        ServerLevel level=p.serverLevel();
        // 落雷眩晕：期间零位移；到期后恢复 AI 并附加减速与虚弱
        STUNS.entrySet().removeIf(en->{
            Entity st=level.getEntity(en.getKey());
            if(en.getValue()>now){
                if(st!=null&&st.isAlive()&&st.level()==level){
                    Vec3 vel=st.getDeltaMovement();
                    st.setDeltaMovement(0,Math.min(vel.y,0),0);
                    st.hurtMarked=true;
                }
                return false;
            }
            if(st instanceof Mob m)m.setNoAi(false);
            if(st instanceof LivingEntity le&&le.isAlive()){
                le.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,100,1));
                le.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,100,0));
            }
            return true;
        });
        // 圣光穿刺钉地：3 秒内水平速度清零并持续下压
        PINS.entrySet().removeIf(en->{
            Entity pin=level.getEntity(en.getKey());
            if(en.getValue()<=now||pin==null||!pin.isAlive())return true;
            if(pin.level()==level){
                Vec3 vel=pin.getDeltaMovement();
                pin.setDeltaMovement(0,Math.min(vel.y,-0.6),0);
                pin.hurtMarked=true;
            }
            return false;
        });
        // 天国之门：每刻扫描并湮灭飞入的敌方弹道
        for(var g:GATES){
            if(g.owner()!=p||g.level()!=level||g.end()<=now)continue;
            for(Projectile proj:level.getEntitiesOfClass(Projectile.class,new AABB(g.center(),g.center()).inflate(3.5))){
                if(proj.isAlive()&&proj.getOwner()!=p&&proj.position().distanceToSqr(g.center())<=3.2*3.2){
                    rawFx(p,KurisuFx.GATE_EAT,proj.position(),g.facing(),1f,16,0);
                    proj.discard();
                }
            }
        }
        // 号角：按住/咏唱/松手后的持续光柱全部交给 KurisuHorn 推进
        KurisuHorn.tick(p);
        // 最后的晚餐引爆
        if(data.contains("KurisuSupperAt")&&data.getLong("KurisuSupperAt")<=now){
            data.remove("KurisuSupperAt");
            rawFx(p,KurisuFx.SUPPER_BLAST,p.position(),Vec3.ZERO,32f,36,p.getId());
            for(var t:around(p,p.position(),32)){
                boolean marked=t.getPersistentData().getLong("KurisuSupperMark")>=now;
                t.getPersistentData().remove("KurisuSupperMark");
                if(!marked)continue;
                if(MaidBridge.isMaid(t)){
                    t.getPersistentData().putBoolean("KurisuPurified",true);
                    t.hurt(t.damageSources().magic(),100000f);
                    rawFx(p,KurisuFx.FEATHERS,t.position(),Vec3.ZERO,1f,120,0);
                    continue;
                }
                boolean isSummon=t instanceof Mob m&&(m.getPersistentData().getBoolean("CullingSummon")||m.getPersistentData().getBoolean("TenShadows")||m.getPersistentData().getBoolean("ShadowSummon"))
                    ||(t instanceof OwnableEntity own&&own.getOwner()!=null&&own.getOwner()!=p);
                if(isSummon){
                    rawFx(p,KurisuFx.FEATHERS,t.position(),Vec3.ZERO,1f,120,0);
                    t.discard();
                    continue;
                }
                t.invulnerableTime=0;
                CombatSettings.hurt(p,t,p.damageSources().indirectMagic(p,p),Math.max(10,t.getMaxHealth()*.2f));
                rawFx(p,KurisuFx.HIT,t.getBoundingBox().getCenter(),Vec3.ZERO,2f,20,t.getId());
            }
        }
        // 火海：按施术者维护，每秒结算一次 8 格半径禁疗与真实伤害 + 黑烟
        FLAMES.removeIf(f->{
            if(f.level()!=p.level()||f.end()<=now||f.owner()!=p)return false;
            if(now%20==0){
                for(var t:around(p,f.center(),8)){
                    t.invulnerableTime=0;
                    CombatSettings.hurt(p,t,p.damageSources().indirectMagic(p,p),Math.max(3,t.getMaxHealth()*.03f));
                    t.getPersistentData().putLong(K_NOHEAL,t.level().getGameTime()+20);
                    rawFx(p,KurisuFx.SIN_SMOKE,t.getBoundingBox().getCenter(),Vec3.ZERO,1f,20,t.getId());
                    level.sendParticles(ParticleTypes.LARGE_SMOKE,t.getX(),t.getY()+t.getBbHeight()*.8,t.getZ(),4,.25,.3,.25,.01);
                    level.sendParticles(ParticleTypes.SMOKE,t.getX(),t.getY()+t.getBbHeight()*.5,t.getZ(),6,.25,.3,.25,.01);
                }
            }
            return false;
        });
        if(now%20==0)FLAMES.removeIf(f->f.end()<=now||f.level()!=p.level());
        GATES.removeIf(g->g.end()<=now||g.level()!=p.level());
        DOMAINS.removeIf(d->{
            if(d.owner()!=p)return false;
            boolean gone=d.end()<=now||!d.owner().isAlive();
            if(gone)stopFx(p,KurisuSkills.DOMAIN);
            return gone;
        });
        if(now%20==0){
            Network.sendTo(p,new Network.Effect(KurisuFx.HUD,p.getId(),Vec3.ZERO,Vec3.ZERO,sanity(p),0,0));
            for(var d:DOMAINS)if(d.owner()==p&&d.level()==p.level()&&d.end()>now){
                rawFx(p,KurisuFx.DOMAIN_SYNC,d.center(),d.facing(),DOMAIN_RADIUS,(int)(d.end()-now),d.owner().getId());
            }
        }
        if(Curse.active(p,"KurisuSupperCharge")&&!data.contains("KurisuSupperAt"))data.putLong("KurisuSupperAt",now+60);
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void attackBypass(LivingAttackEvent e){
        if(swordBypass||lightBurst||e.getEntity().level().isClientSide)return;
        LivingEntity t=e.getEntity();
        if(e.getSource().getEntity() instanceof LivingEntity attacker){
            for(var g:GATES){
                if(g.level()!=t.level()||g.end()<=t.level().getGameTime()||g.owner().level()!=t.level())continue;
                if(attacker==g.owner()||attacker.distanceToSqr(g.center())>3.2*3.2||t!=g.owner())continue;
                e.setCanceled(true);
                rawFxOwner(g.level(),KurisuFx.GATE_EAT,g.owner().getId(),attacker.getBoundingBox().getCenter(),g.facing(),1f,16,0);
                if(attacker instanceof ServerPlayer sp){
                    ItemStack weapon=sp.getMainHandItem();
                    if(!weapon.isEmpty())sp.getCooldowns().addCooldown(weapon.getItem(),200);
                    sp.displayClientMessage(Component.literal("天国之门：武器被圣光冲刷，10 秒内无法使用").withStyle(net.minecraft.ChatFormatting.GOLD),true);
                }else{
                    attacker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,100,2));
                    attacker.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,100,0));
                }
                return;
            }
        }
        if(!(e.getSource().getEntity() instanceof ServerPlayer attacker))return;
        if(e.getSource().getDirectEntity()!=attacker)return;
        if(!Curse.active(attacker,K_SWORD))return;
        float mul=cursedSpirit(t)?2f:1.4f;
        swordBypass=true;
        try{
            e.setCanceled(true);
            t.invulnerableTime=0;
            t.hurt(attacker.damageSources().indirectMagic(attacker,attacker),e.getAmount()*mul);
            rawFxOwner(attacker.serverLevel(),KurisuFx.SWORD_HIT,attacker.getId(),t.getBoundingBox().getCenter(),attacker.getLookAngle(),1f,16,t.getId());
        }finally{ swordBypass=false; }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST) public static void hurtEvent(LivingHurtEvent e){
        if(swordBypass||lightBurst)return;
        var t=e.getEntity();if(t.level().isClientSide)return;
        if(e.getSource().getEntity() instanceof ServerPlayer p&&character.CharacterService.selected(p)!=null
            &&"kurisu".equals(character.CharacterService.selected(p).id())){
            if(inOwnDomain(p,t)&&p.distanceToSqr(t)<=9){
                e.setAmount(e.getAmount()*2f);
            }
        }
    }
    private static boolean inOwnDomain(ServerPlayer p,LivingEntity t){
        for(var d:DOMAINS)if(d.owner()==p&&d.end()>p.level().getGameTime()&&t.position().distanceToSqr(d.center())<=DOMAIN_RADIUS*DOMAIN_RADIUS)return true;
        return false;
    }

    @SubscribeEvent public static void heal(LivingHealEvent e){
        if(e.getEntity().level().isClientSide)return;
        if(e.getEntity().getPersistentData().getLong(K_NOHEAL)>e.getEntity().level().getGameTime())e.setCanceled(true);
    }

    @SubscribeEvent public static void sweets(LivingEntityUseItemEvent.Finish e){
        if(!(e.getEntity() instanceof ServerPlayer p))return;
        String id=net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(e.getItem().getItem()).getPath();
        if(id.equals("cake")||id.equals("cookie")||id.equals("sweet_berries")||id.contains("candy")||id.equals("honey_bottle"))
            addSanity(p,25);
    }

    @SubscribeEvent public static void impact(ProjectileImpactEvent e){
        if(!(e.getProjectile().level() instanceof ServerLevel level)||level.isClientSide)return;
        for(var g:GATES)if(g.level()==level&&g.end()>level.getGameTime()
            &&e.getProjectile().position().distanceToSqr(g.center())<=3.2*3.2){
            rawFxOwner(level,KurisuFx.GATE_EAT,g.owner().getId(),e.getProjectile().position(),g.facing(),1f,16,0);
            e.setCanceled(true);e.getProjectile().discard();
            return;
        }
    }

    @SubscribeEvent public static void attack(AttackEntityEvent e){
        if(e.getEntity() instanceof ServerPlayer p&&KurisuHorn.channeling(p)){
            e.setCanceled(true);
            p.displayClientMessage(Component.literal("咏唱号角时无法普通攻击（松手释放）"),true);
            return;
        }
        if(e.getEntity() instanceof ServerPlayer p&&e.getTarget() instanceof LivingEntity t
            &&inOwnDomain(p,t)){
            rawFx(p,KurisuFx.PURE_MELEE,t.getBoundingBox().getCenter(),p.getLookAngle(),2.5f,14,t.getId());
            if(!lightBurst){
                lightBurst=true;
                try{
                    for(var sub:around(p,t.getBoundingBox().getCenter(),2.5)){
                        sub.invulnerableTime=0;
                        CombatSettings.hurt(p,sub,p.damageSources().indirectMagic(p,p),Math.max(4f,sub.getMaxHealth()*.04f));
                    }
                }finally{ lightBurst=false; }
            }
        }
    }

    private static void emitTestFx(ServerPlayer p,int kind){
        Vec3 look=flatLook(p), at=groundAt(p.serverLevel(),p,p.position().add(look.scale(6)));
        switch(kind){
            case KurisuFx.FLAME -> rawFx(p,KurisuFx.FLAME,at,look,8f,100,0);
            case KurisuFx.SPEARS -> {
                for(int i=0;i<6;i++){
                    double a=i*Math.PI/3;
                    Vec3 imp=at.add(Math.cos(a)*1.2,0,Math.sin(a)*1.2), from=imp.add(Math.cos(a)*2.4,18,Math.sin(a)*2.4);
                    rawFx(p,KurisuFx.SPEARS,imp,imp.subtract(from).normalize(),(float)i,30,0);
                }
                rawFx(p,KurisuFx.SPEAR_PIN,at,Vec3.ZERO,1f,60,0);
            }
            case KurisuFx.GATE -> {
                Vec3 g=p.getEyePosition().add(p.getLookAngle().scale(2.8));
                rawFx(p,KurisuFx.GATE,g,p.getLookAngle(),3f,80,0);
                rawFx(p,KurisuFx.GATE_EAT,g.add(0,.4,0),p.getLookAngle(),1f,16,0);
            }
            case KurisuFx.SWORD -> rawFx(p,KurisuFx.SWORD,p.getEyePosition(),p.getLookAngle(),1f,80,0);
            case KurisuFx.THUNDER -> {
                rawFx(p,KurisuFx.THUNDER,at,Vec3.ZERO,3.5f,40,0);
                rawFx(p,KurisuFx.SIN_HALO,at.add(0,1.5,0),Vec3.ZERO,1f,60,0);
            }
            case KurisuFx.STORM -> rawFx(p,KurisuFx.STORM,p.position(),Vec3.ZERO,10f,60,0);
            case KurisuFx.EXECUTE -> rawFx(p,KurisuFx.EXECUTE,at.add(0,1.1,0),p.getLookAngle(),1f,36,0);
            case KurisuFx.SUPPER_MARK -> {
                rawFx(p,KurisuFx.SUPPER_MARK,p.position(),p.getLookAngle(),32f,64,1);
                rawFx(p,KurisuFx.SUPPER_MARK,at.add(0,1,0),p.getLookAngle(),1f,64,p.getId());
            }
            case KurisuFx.SUPPER_BLAST -> {
                rawFx(p,KurisuFx.SUPPER_BLAST,p.position(),Vec3.ZERO,32f,36,p.getId());
                rawFx(p,KurisuFx.HIT,at.add(0,1,0),Vec3.ZERO,2f,20,0);
            }
            case KurisuFx.FEATHERS -> rawFx(p,KurisuFx.FEATHERS,at,Vec3.ZERO,1f,80,0);
            case KurisuFx.DOMAIN -> rawFx(p,KurisuFx.DOMAIN,p.position(),look,DOMAIN_RADIUS,120,p.getId());
            default -> rawFx(p,kind,at,look,1f,40,0);
        }
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent e){
        e.getDispatcher().register(Commands.literal("jjksp").then(Commands.literal("kurisufx").executes(c->{
            var p=c.getSource().getPlayerOrException();
            var q=new java.util.ArrayDeque<Integer>();
            for(int id:List.of(KurisuFx.FLAME,KurisuFx.SPEARS,KurisuFx.GATE,KurisuFx.SWORD,KurisuFx.THUNDER,
                KurisuFx.STORM,KurisuFx.EXECUTE,KurisuFx.SUPPER_MARK,KurisuFx.SUPPER_BLAST,KurisuFx.FEATHERS,KurisuFx.DOMAIN))q.add(id);
            FX_QUEUE.put(p.getUUID(),q);
            p.displayClientMessage(Component.literal("来栖华视觉自检：11 个重做特效依次播放"),false);
            return 1;
        })).then(Commands.literal("kurisuhorn")
            // 只用来对着看画面：不扣咒力、不写冷却
            .then(Commands.literal("auto").executes(c->{KurisuHorn.autoTest(c.getSource().getPlayerOrException());return 1;}))
            .then(Commands.literal("tap").executes(c->{KurisuHorn.tap(c.getSource().getPlayerOrException());return 1;}))
            .then(Commands.literal("pillar").executes(c->{KurisuHorn.pillar(c.getSource().getPlayerOrException());return 1;}))
            .executes(c->{
                var p=c.getSource().getPlayerOrException();
                KurisuHorn.tap(p);
                p.displayClientMessage(Component.literal("/jjksp kurisuhorn tap|pillar 单独重放两种号角"),false);
                return 1;
            })));
    }

    public static void clear(){
        FLAMES.clear();GATES.clear();DOMAINS.clear();STUNS.clear();PINS.clear();KurisuHorn.clear();
    }
    private KurisuCombat(){}
}
