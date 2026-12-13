package me.lilyorb.pipeme.core.wireless;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class WirelessPackets {
    private static SimpleChannel CHANNEL;
    public record Configure(int menu, String key, boolean privateChannel) {
    }
    public record State(int menu, String key, boolean privateChannel, String scope, String message) {
    }
    private WirelessPackets() {
    }
    public static void register(final ResourceLocation id) {
        if (CHANNEL != null) throw new IllegalStateException("Wireless packets already registered");
        CHANNEL = NetworkRegistry.newSimpleChannel(id, () -> "1", "1"::equals, "1"::equals);
        CHANNEL.messageBuilder(Configure.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buffer) -> { buffer.writeVarInt(packet.menu); buffer.writeUtf(packet.key,64); buffer.writeBoolean(packet.privateChannel); })
                .decoder(buffer -> new Configure(buffer.readVarInt(), buffer.readUtf(64), buffer.readBoolean()))
                .consumerMainThread((packet, context) -> {
                    final var player = context.get().getSender();
                    if (player != null && player.containerMenu instanceof final WirelessMenu menu && menu.containerId == packet.menu && menu.stillValid(player)) {
                        menu.apply(player, packet.key, packet.privateChannel);
                        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new State(menu.containerId, menu.key(), menu.privateChannel(), menu.scope(), menu.message()));
                    }
                    context.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(State.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buffer) -> { buffer.writeVarInt(packet.menu); buffer.writeUtf(packet.key,64); buffer.writeBoolean(packet.privateChannel); buffer.writeUtf(packet.scope,128); buffer.writeUtf(packet.message,256); })
                .decoder(buffer -> new State(buffer.readVarInt(), buffer.readUtf(64), buffer.readBoolean(), buffer.readUtf(128), buffer.readUtf(256)))
                .consumerMainThread((packet, context) -> {
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> me.lilyorb.pipeme.core.client.WirelessClientState.update(packet));
                    context.get().setPacketHandled(true);
                }).add();
    }
    public static void configure(final int menu, final String key, final boolean privateChannel) {
        CHANNEL.sendToServer(new Configure(menu, key, privateChannel));
    }
}
