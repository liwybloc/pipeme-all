package me.lilyorb.pipeme.core.wireless;

import me.lilyorb.pipeme.core.CoreContent;
import me.lilyorb.pipeme.core.PipeConfig;
import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.item.PipeUpgrade;
import me.lilyorb.pipeme.core.network.PipeManager;
import me.lilyorb.pipeme.core.routing.VisualRouting;
import me.lilyorb.pipeme.core.transport.PipeRate;
import me.lilyorb.pipeme.core.wireless.ChannelKey;
import me.lilyorb.pipeme.core.wireless.TeamAccess;
import me.lilyorb.pipeme.core.wireless.WirelessFabric;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.ItemStackHandler;

public final class WirelessPipeEntity extends me.lilyorb.pipeme.core.network.ConduitEntity
        implements MenuProvider, me.lilyorb.pipeme.core.wireless.WirelessBridge,
                   me.lilyorb.pipeme.core.wireless.WirelessMenuAccess,
                   me.lilyorb.pipeme.core.network.PipeWirelessAccess {
    private final me.lilyorb.pipeme.core.wireless.WirelessChannelState channelState =
            new me.lilyorb.pipeme.core.wireless.WirelessChannelState(this::changed);
    private final ItemStackHandler upgrade = new ItemStackHandler(1) {
        @Override
        public int getSlotLimit(final int slot) {
            return 1;
        }
        @Override
        public boolean isItemValid(final int slot, final ItemStack stack) {
            return stack.getItem() instanceof final PipeUpgrade item
                    && (!item.tier().infinite() || PipeConfig.INFINITY.get());
        }
        @Override
        protected void onContentsChanged(final int slot) {
            changed();
        }
    };

    public WirelessPipeEntity(final BlockPos position, final BlockState state) {
        super(CoreContent.WIRELESS_ENTITY.get(), position, state);
    }
    @Override
    public BlockEntity blockEntity() {
        return this;
    }
    public ItemStackHandler upgrade() {
        return this.upgrade;
    }
    @Override
    public ItemStackHandler upgradeInventory() {
        return this.upgrade;
    }
    public PipeRate tier() {
        if (this.getBlockState().getBlock() instanceof final me.lilyorb.pipeme.core.block.PipeBlock pipe
                && pipe.universal())
            return pipe.tier().enabled(PipeConfig.INFINITY.get());
        return this.upgrade.getStackInSlot(0).getItem() instanceof final PipeUpgrade item
                ? item.tier().enabled(PipeConfig.INFINITY.get())
                : PipeManager.platform().rate(0);
    }
    @Override
    public boolean routeActive() {
        return this.channelState.routeActive();
    }
    @Override
    public String key() {
        return this.channelState.key();
    }
    @Override
    public ChannelKey.Scope scope() {
        return this.channelState.scope();
    }
    public ChannelKey channel() {
        return this.channelState.channel(((PipeBlock) this.getBlockState().getBlock()).resourceType());
    }
    public void claim(final ServerPlayer player) {
        this.channelState.claim(player);
    }
    @Override
    public boolean canManage(final ServerPlayer player) {
        return this.channelState.canManage(player);
    }
    @Override
    public void configure(final ServerPlayer player, final String key, final boolean privateChannel) {
        this.channelState.configure(player, key, privateChannel);
    }
    private void changed() {
        if (this.level instanceof final ServerLevel server) {
            me.lilyorb.pipeme.core.routing.VisualRouting.invalidate(
                    server, PipeManager.get(server).wirelessNetwork(this.worldPosition));
            WirelessFabric.invalidate(server.getServer());
            PipeManager.get(server).neighbor(this.worldPosition);
            PipeManager.get(server).nudge(this.worldPosition);
        }
        this.setChanged();
    }
    public void disconnect() {
        if (this.level instanceof final ServerLevel server) WirelessFabric.remove(server.getServer(), this);
    }
    public void dropUpgrade() {
        if (this.level == null) return;
        final ItemStack stack = this.upgrade.getStackInSlot(0);
        this.upgrade.setStackInSlot(0, ItemStack.EMPTY);
        Block.popResource(this.level, this.worldPosition, stack);
    }
    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof final ServerLevel server) {
            WirelessFabric.get(server.getServer()).add(this);
            PipeManager.get(server).queue(this.worldPosition);
        }
    }
    @Override
    public void setRemoved() {
        this.disconnect();
        super.setRemoved();
    }
    @Override
    public void onChunkUnloaded() {
        this.disconnect();
        super.onChunkUnloaded();
    }
    @Override
    public void load(final CompoundTag tag) {
        super.load(tag);
        this.channelState.load(tag);
        this.upgrade.deserializeNBT(tag.getCompound("upgrade"));
    }
    @Override
    protected void saveAdditional(final CompoundTag tag) {
        super.saveAdditional(tag);
        this.channelState.save(tag);
        tag.put("upgrade", this.upgrade.serializeNBT());
    }
    @Override
    public String scopeLabel() {
        return this.channelState.scopeLabel();
    }
    public void writeMenu(final FriendlyByteBuf buffer) {
        buffer.writeBlockPos(this.worldPosition);
        buffer.writeUtf(this.key(), 64);
        buffer.writeBoolean(this.scope().kind() != ChannelKey.Kind.PUBLIC);
        buffer.writeUtf(this.scopeLabel(), 128);
        final java.util.List<String> locations = WirelessFabric.locations(((ServerLevel) this.level).getServer(), this);
        buffer.writeVarInt(locations.size());
        for (final String location : locations)
            buffer.writeUtf(location, 256);
    }
    @Override
    public Component getDisplayName() {
        return this.getBlockState().getBlock().getName();
    }
    @Override
    public AbstractContainerMenu createMenu(
            final int id, final Inventory inventory, final net.minecraft.world.entity.player.Player player) {
        return new me.lilyorb.pipeme.core.wireless.WirelessMenu(id, inventory, this);
    }
}
