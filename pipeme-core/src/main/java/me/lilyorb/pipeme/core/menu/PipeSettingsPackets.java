package me.lilyorb.pipeme.core.menu;

import me.lilyorb.pipeme.core.PipeCore;
import me.lilyorb.pipeme.core.transport.ResourceFilter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class PipeSettingsPackets {
    private static final SimpleChannel CHANNEL =
            NetworkRegistry.newSimpleChannel(new ResourceLocation(PipeCore.CONTENT_NAMESPACE, "pipe_settings"),
                    () -> "10", "10" ::equals, "10" ::equals);
    public record Edit(int menu, PipeSettingsMenu.Action action, String entry, int color, boolean extracting) {}
    public record State(int menu, PipeSettingsMenu.State settings, String message) {}
    private PipeSettingsPackets() {
    }
    public static void register() {
        CHANNEL.messageBuilder(Edit.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buffer) -> {
                    buffer.writeVarInt(packet.menu);
                    buffer.writeEnum(packet.action);
                    buffer.writeUtf(packet.entry, ResourceFilter.MAX_ENTRY_LENGTH);
                    buffer.writeByte(packet.color);
                    buffer.writeBoolean(packet.extracting);
                })
                .decoder(buffer
                        -> new Edit(buffer.readVarInt(), buffer.readEnum(PipeSettingsMenu.Action.class),
                                buffer.readUtf(ResourceFilter.MAX_ENTRY_LENGTH), buffer.readUnsignedByte(),
                                buffer.readBoolean()))
                .consumerMainThread((packet, context) -> {
                    final ServerPlayer player = context.get().getSender();
                    if (player != null && player.containerMenu instanceof final PipeSettingsMenu menu
                            && menu.containerId == packet.menu && menu.stillValid(player)) {
                        menu.applyChannel(player, packet.action, packet.entry, packet.color, packet.extracting);
                        sync(player, menu);
                    }
                    context.get().setPacketHandled(true);
                })
                .add();
        CHANNEL.messageBuilder(State.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buffer) -> {
                    buffer.writeVarInt(packet.menu);
                    packet.settings.write(buffer);
                    buffer.writeUtf(packet.message, 256);
                })
                .decoder(buffer
                        -> new State(buffer.readVarInt(), PipeSettingsMenu.State.read(buffer), buffer.readUtf(256)))
                .consumerMainThread((packet, context) -> {
                    DistExecutor.unsafeRunWhenOn(
                            Dist.CLIENT, () -> () -> me.lilyorb.pipeme.core.client.PipeSettingsClient.update(packet));
                    context.get().setPacketHandled(true);
                })
                .add();
    }
    public static void edit(final int menu, final PipeSettingsMenu.Action action, final String entry, final int color,
            final boolean extracting) {
        CHANNEL.sendToServer(new Edit(menu, action, entry, color, extracting));
    }
    public static void sync(final ServerPlayer player, final PipeSettingsMenu menu) {
        CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> player), new State(menu.containerId, menu.state(), menu.message()));
    }
}
