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
    public record Configure(int menu, String key, boolean privateChannel) {}
    public record State(int menu, String key, boolean privateChannel, String scope, String message,
            java.util.List<String> locations) {}
    private WirelessPackets() {
    }
    public static void register(final ResourceLocation id) {
        if (CHANNEL != null) throw new IllegalStateException("Wireless packets already registered");
        CHANNEL = NetworkRegistry.newSimpleChannel(id, () -> "1", "1" ::equals, "1" ::equals);
        CHANNEL.messageBuilder(Configure.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buffer) -> {
                    buffer.writeVarInt(packet.menu);
                    buffer.writeUtf(packet.key, 64);
                    buffer.writeBoolean(packet.privateChannel);
                })
                .decoder(buffer -> new Configure(buffer.readVarInt(), buffer.readUtf(64), buffer.readBoolean()))
                .consumerMainThread((packet, context) -> {
                    final var player = context.get().getSender();
                    if (player != null && player.containerMenu instanceof final WirelessMenu menu
                            && menu.containerId == packet.menu && menu.stillValid(player)) {
                        menu.apply(player, packet.key, packet.privateChannel);
                        final var bridge = menu.entity();
                        final java.util.List<String> locations = bridge instanceof final WirelessBridge wireless
                                        && bridge.blockEntity().getLevel()
                                                        instanceof final net.minecraft.server.level.ServerLevel level
                                ? WirelessFabric.locations(level.getServer(), wireless)
                                : java.util.List.of();
                        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                                new State(menu.containerId, menu.key(), menu.privateChannel(), menu.scope(),
                                        menu.message(), locations));
                    }
                    context.get().setPacketHandled(true);
                })
                .add();
        CHANNEL.messageBuilder(State.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buffer) -> {
                    buffer.writeVarInt(packet.menu);
                    buffer.writeUtf(packet.key, 64);
                    buffer.writeBoolean(packet.privateChannel);
                    buffer.writeUtf(packet.scope, 128);
                    buffer.writeUtf(packet.message, 256);
                    buffer.writeVarInt(packet.locations.size());
                    for (final String location : packet.locations)
                        buffer.writeUtf(location, 256);
                })
                .decoder(buffer -> {
                    final int menu = buffer.readVarInt();
                    final String key = buffer.readUtf(64);
                    final boolean privateChannel = buffer.readBoolean();
                    final String scope = buffer.readUtf(128);
                    final String message = buffer.readUtf(256);
                    final int count = buffer.readVarInt();
                    final java.util.List<String> locations = new java.util.ArrayList<>(Math.min(count, 256));
                    for (int index = 0; index < count; index++)
                        locations.add(buffer.readUtf(256));
                    return new State(menu, key, privateChannel, scope, message, locations);
                })
                .consumerMainThread((packet, context) -> {
                    DistExecutor.unsafeRunWhenOn(
                            Dist.CLIENT, () -> () -> me.lilyorb.pipeme.core.client.WirelessClientState.update(packet));
                    context.get().setPacketHandled(true);
                })
                .add();
    }
    public static void configure(final int menu, final String key, final boolean privateChannel) {
        CHANNEL.sendToServer(new Configure(menu, key, privateChannel));
    }
}
