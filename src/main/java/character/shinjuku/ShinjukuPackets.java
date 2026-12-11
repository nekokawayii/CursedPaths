package character.shinjuku;

import cn.blockforge.generated.nnnnr1201forge2.Network;
import java.util.Collection;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;

/**
 * 新宿决战专用网络包（严格服务端/客户端解耦，仅通过静态回调交由 ShinjukuClient 消费）。
 * 占用 Network.CHANNEL 包 ID：55, 56, 57。
 */
public final class ShinjukuPackets {
    private ShinjukuPackets() {}

    /** 演出/字幕/画面覆盖/机场走马灯指令。 */
    public record Cue(String speakerKey, String textKey, int durationTicks, int style, int arg) {}

    /** 宿傩 NPC 头顶法轮状态同步（金色旋转 / 展延变黑暂停 / 坠地）。 */
    public record WheelSync(int sukunaEntityId, boolean visible, int turns, boolean blackPaused, boolean dropped, int flashTicks) {}

    /** 决战领域与场况同步（极小篮球结界、内外反转、03:00 倒计时、断臂状态）。 */
    public record ArenaSync(boolean active, int phase, int domainMode, double cx, double cy, double cz, float radius,
                            int tinyDomainSecLeft, boolean gojoArmLost, boolean sukunaArmLost) {}

    public static Consumer<Cue> cueReceiver = c -> {};
    public static Consumer<WheelSync> wheelReceiver = w -> {};
    public static Consumer<ArenaSync> arenaReceiver = a -> {};

    public static void register() {
        Network.CHANNEL.messageBuilder(Cue.class, 55, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m, b) -> {
                b.writeUtf(m.speakerKey(), 96);
                b.writeUtf(m.textKey(), 128);
                b.writeVarInt(m.durationTicks());
                b.writeVarInt(m.style());
                b.writeVarInt(m.arg());
            })
            .decoder(b -> new Cue(b.readUtf(96), b.readUtf(128), b.readVarInt(), b.readVarInt(), b.readVarInt()))
            .consumerMainThread((m, c) -> {
                cueReceiver.accept(m);
                c.get().setPacketHandled(true);
            })
            .add();

        Network.CHANNEL.messageBuilder(WheelSync.class, 56, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m, b) -> {
                b.writeVarInt(m.sukunaEntityId());
                b.writeBoolean(m.visible());
                b.writeVarInt(m.turns());
                b.writeBoolean(m.blackPaused());
                b.writeBoolean(m.dropped());
                b.writeVarInt(m.flashTicks());
            })
            .decoder(b -> new WheelSync(b.readVarInt(), b.readBoolean(), b.readVarInt(), b.readBoolean(), b.readBoolean(), b.readVarInt()))
            .consumerMainThread((m, c) -> {
                wheelReceiver.accept(m);
                c.get().setPacketHandled(true);
            })
            .add();

        Network.CHANNEL.messageBuilder(ArenaSync.class, 57, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m, b) -> {
                b.writeBoolean(m.active());
                b.writeVarInt(m.phase());
                b.writeVarInt(m.domainMode());
                b.writeDouble(m.cx());
                b.writeDouble(m.cy());
                b.writeDouble(m.cz());
                b.writeFloat(m.radius());
                b.writeVarInt(m.tinyDomainSecLeft());
                b.writeBoolean(m.gojoArmLost());
                b.writeBoolean(m.sukunaArmLost());
            })
            .decoder(b -> new ArenaSync(b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble(),
                b.readFloat(), b.readVarInt(), b.readBoolean(), b.readBoolean()))
            .consumerMainThread((m, c) -> {
                arenaReceiver.accept(m);
                c.get().setPacketHandled(true);
            })
            .add();
    }

    /**
     * 仅向距离该场决战最近（且在 96 格可视半径内）的玩家发送演出/HUD 包，
     * 防止远处自然生成的其他对子串台刷屏。
     */
    public static void sendToNearestFocusedPlayers(ServerLevel level, UUID battleId, Vec3 center,
                                                   Collection<ShinjukuState.Battle> allBattles, Object packet) {
        double maxDistSq = 96.0 * 96.0;
        for (ServerPlayer player : level.players()) {
            double myDistSq = player.position().distanceToSqr(center);
            if (myDistSq > maxDistSq) continue;
            boolean isClosest = true;
            for (ShinjukuState.Battle other : allBattles) {
                if (other.finished || other.battleId.equals(battleId)) continue;
                if (player.position().distanceToSqr(other.arenaCenter) < myDistSq - 1.0) {
                    isClosest = false;
                    break;
                }
            }
            if (isClosest) {
                Network.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
            }
        }
    }
}
