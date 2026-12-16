package me.lilyorb.pipeme.core.wireless;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

public interface WirelessMenuAccess {
    BlockEntity blockEntity();
    String key();
    ChannelKey.Scope scope();
    String scopeLabel();
    void configure(ServerPlayer player, String key, boolean privateChannel);
    boolean canManage(ServerPlayer player);
    void claim(ServerPlayer player);
    void disconnect();
    void dropUpgrade();
    void writeMenu(FriendlyByteBuf buffer);
}
