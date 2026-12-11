package character;

import cn.blockforge.generated.nnnnr1201forge2.*;
import java.util.function.Consumer;
import character.toji.TojiCombat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.*;

/** 消息只带角色编号和服务端计算后的显示值，客户端不能提交解锁标记或体术余额。 */
public final class CharacterPackets {
    public record Open() {}
    public record Choose(String id) {}
    public record State(String id,double stamina,double maximum,int rank,boolean changed,int[] copies) {}
    public record Physical(int kind) {}
    /** 服务端 → 客户端同步某位玩家的无下限状态（level=0 表示关闭）。 */
    public record InfinityState(int playerId, int level, float radius, float stopRadius) {}
    /** 服务端 → 追踪客户端同步被无下限减速/悬停的实体状态，防止客户端插值抖动。 */
    public record InfinityHeld(int entityId, boolean active, boolean locked, double x, double y, double z, double vx, double vy, double vz) {}
    public static Runnable openReceiver=()->{};
    public static Consumer<State> receiver=s->{};
    public static Consumer<InfinityState> infinityStateReceiver=s->{};
    public static Consumer<InfinityHeld> infinityHeldReceiver=s->{};
    public static void register() {
        Network.CHANNEL.messageBuilder(Open.class,41,NetworkDirection.PLAY_TO_CLIENT).encoder((m,b)->{}).decoder(b->new Open()).consumerMainThread((m,c)->{openReceiver.run();c.get().setPacketHandled(true);}).add();
        Network.CHANNEL.messageBuilder(Choose.class,42,NetworkDirection.PLAY_TO_SERVER).encoder((m,b)->b.writeUtf(m.id(),48)).decoder(b->new Choose(b.readUtf(48))).consumerMainThread((m,c)->{var p=c.get().getSender();if(p!=null)CharacterService.choose(p,m.id());c.get().setPacketHandled(true);}).add();
        Network.CHANNEL.messageBuilder(State.class,43,NetworkDirection.PLAY_TO_CLIENT).encoder((m,b)->{b.writeUtf(m.id(),48);b.writeDouble(m.stamina());b.writeDouble(m.maximum());b.writeVarInt(m.rank());b.writeBoolean(m.changed());b.writeVarInt(m.copies().length);for(int id:m.copies())b.writeVarInt(id);}).decoder(b->{String id=b.readUtf(48);double st=b.readDouble();double mx=b.readDouble();int rk=b.readVarInt();boolean ch=b.readBoolean();int n=b.readVarInt();int[] cs=new int[n];for(int i=0;i<n;i++)cs[i]=b.readVarInt();return new State(id,st,mx,rk,ch,cs);}).consumerMainThread((m,c)->{receiver.accept(m);c.get().setPacketHandled(true);}).add();
        Network.CHANNEL.messageBuilder(Physical.class,44,NetworkDirection.PLAY_TO_SERVER).encoder((m,b)->b.writeVarInt(m.kind())).decoder(b->new Physical(b.readVarInt())).consumerMainThread((m,c)->{var p=c.get().getSender();if(p!=null){if(m.kind()>=200)character.naoya.NaoyaCombat.input(p,m.kind());else TojiCombat.cast(p,m.kind());}c.get().setPacketHandled(true);}).add();
        Network.CHANNEL.messageBuilder(InfinityState.class,50,NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m,b)->{b.writeVarInt(m.playerId());b.writeVarInt(m.level());b.writeFloat(m.radius());b.writeFloat(m.stopRadius());})
            .decoder(b->new InfinityState(b.readVarInt(),b.readVarInt(),b.readFloat(),b.readFloat()))
            .consumerMainThread((m,c)->{infinityStateReceiver.accept(m);c.get().setPacketHandled(true);}).add();
        Network.CHANNEL.messageBuilder(InfinityHeld.class,51,NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m,b)->{b.writeVarInt(m.entityId());b.writeBoolean(m.active());b.writeBoolean(m.locked());b.writeDouble(m.x());b.writeDouble(m.y());b.writeDouble(m.z());b.writeDouble(m.vx());b.writeDouble(m.vy());b.writeDouble(m.vz());})
            .decoder(b->new InfinityHeld(b.readVarInt(),b.readBoolean(),b.readBoolean(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble()))
            .consumerMainThread((m,c)->{infinityHeldReceiver.accept(m);c.get().setPacketHandled(true);}).add();
    }
    public static void open(ServerPlayer p) { sync(p,false);Network.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Open()); }
    public static void sync(ServerPlayer p,boolean changed) {
        if(p instanceof net.minecraftforge.common.util.FakePlayer)return;
        var d=CharacterService.selected(p);
        Network.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new State(d==null?"":d.id(),TojiCombat.stamina(p),TojiCombat.maximum(p),CharacterService.rank(p),changed,character.yuta.YutaCopies.array(p)));
    }
    private CharacterPackets() {}
}
