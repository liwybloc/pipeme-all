package me.lilyorb.pipeme.wireless;

import me.lilyorb.pipeme.core.wireless.WirelessFabric;

import me.lilyorb.pipeme.core.routing.VisualRouting;

import me.lilyorb.pipeme.PipeConfig;
import me.lilyorb.pipeme.PipeMe;
import me.lilyorb.pipeme.block.PipeBlock;
import me.lilyorb.pipeme.item.PipeUpgrade;
import me.lilyorb.pipeme.network.PipeManager;
import me.lilyorb.pipeme.transport.PipeTier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraft.world.item.ItemStack;
import java.util.UUID;

public final class WirelessPipeEntity extends me.lilyorb.pipeme.interop.ConduitEntity implements MenuProvider, me.lilyorb.pipeme.core.wireless.WirelessBridge {
    private UUID owner;
    private ChannelKey.Scope ownerScope;
    private ChannelKey.Scope scope = ChannelKey.Scope.publicScope();
    private String key = "";
    private final ItemStackHandler upgrade = new ItemStackHandler(1) {
        @Override public int getSlotLimit(final int slot) { return 1; }
        @Override public boolean isItemValid(final int slot, final ItemStack stack) {
            return stack.getItem() instanceof final PipeUpgrade item && (!item.tier().infinite() || PipeConfig.INFINITY.get());
        }
        @Override protected void onContentsChanged(final int slot) { changed(); }
    };

    public WirelessPipeEntity(final BlockPos position, final BlockState state) { super(PipeMe.WIRELESS_ENTITY.get(), position, state); }
    public ItemStackHandler upgrade() { return this.upgrade; }
    public PipeTier tier() {
        if (this.getBlockState().getBlock() instanceof final me.lilyorb.pipeme.block.PipeBlock pipe && pipe.universal()) return pipe.tier().enabled(PipeConfig.INFINITY.get());
        return this.upgrade.getStackInSlot(0).getItem() instanceof final PipeUpgrade item ? item.tier().enabled(PipeConfig.INFINITY.get()) : PipeTier.NONE;
    }
    @Override public boolean routeActive() { return !this.key.isEmpty() && TeamAccess.active(this.scope); }
    public String key() { return this.key; }
    public ChannelKey.Scope scope() { return this.scope; }
    public ChannelKey channel() { return new ChannelKey(((PipeBlock) this.getBlockState().getBlock()).resourceType(), this.scope, this.key); }
    public void claim(final ServerPlayer player) {
        if (this.owner != null) return;
        final ChannelKey.Scope selected = TeamAccess.privateScope(player);
        this.owner = player.getUUID();
        this.ownerScope = selected;
        this.scope = this.ownerScope;
        this.changed();
    }
    public boolean canManage(final ServerPlayer player) {
        if (player.hasPermissions(2)) return true;
        if (this.scope.kind() != ChannelKey.Kind.PUBLIC) {
            if (this.scope.kind() == ChannelKey.Kind.TEAM && !TeamAccess.installed()) return this.owner != null && this.owner.equals(player.getUUID());
            return TeamAccess.member(this.scope, player);
        }
        return this.owner == null || this.owner.equals(player.getUUID()) || this.ownerScope != null && TeamAccess.member(this.ownerScope, player);
    }
    public void configure(final ServerPlayer player, final String key, final boolean privateChannel) {
        if (!this.canManage(player)) throw new IllegalStateException("Only this pipe's owner or private-channel members may configure it");
        final String normalized = ChannelKey.normalize(key);
        final ChannelKey.Scope selected = privateChannel ? TeamAccess.privateScope(player) : ChannelKey.Scope.publicScope();
        if (this.owner == null) this.claim(player);
        this.key = normalized;
        this.scope = selected;
        if (privateChannel) this.ownerScope = selected;
        this.changed();
    }
    private void changed() {
        if (this.level instanceof final ServerLevel server) {
            me.lilyorb.pipeme.core.routing.VisualRouting.invalidate(server,PipeManager.get(server).wirelessNetwork(this.worldPosition));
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
    @Override public void onLoad() {
        super.onLoad();
        if (this.level instanceof final ServerLevel server) { WirelessFabric.get(server.getServer()).add(this); PipeManager.get(server).queue(this.worldPosition); }
    }
    @Override public void setRemoved() { this.disconnect(); super.setRemoved(); }
    @Override public void onChunkUnloaded() { this.disconnect(); super.onChunkUnloaded(); }
    @Override public void load(final CompoundTag tag) {
        super.load(tag);
        this.owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        this.ownerScope = readScope(tag.getCompound("ownerScope"));
        this.scope = readScope(tag.getCompound("scope"));
        if (this.scope == null) this.scope = new ChannelKey.Scope(ChannelKey.Kind.PLAYER, this.owner == null ? new UUID(0,0) : this.owner);
        try { this.key = ChannelKey.normalize(tag.getString("key")); } catch (final IllegalArgumentException invalid) { this.key = ""; }
        this.upgrade.deserializeNBT(tag.getCompound("upgrade"));
    }
    @Override protected void saveAdditional(final CompoundTag tag) {
        super.saveAdditional(tag);
        if (this.owner != null) tag.putUUID("owner", this.owner);
        if (this.ownerScope != null) tag.put("ownerScope", writeScope(this.ownerScope));
        tag.put("scope", writeScope(this.scope));
        tag.putString("key", this.key);
        tag.put("upgrade", this.upgrade.serializeNBT());
    }
    private static CompoundTag writeScope(final ChannelKey.Scope scope) {
        final CompoundTag tag = new CompoundTag(); tag.putString("kind", scope.kind().name());
        if (scope.id() != null) tag.putUUID("id", scope.id());
        return tag;
    }
    private static ChannelKey.Scope readScope(final CompoundTag tag) {
        try { return new ChannelKey.Scope(ChannelKey.Kind.valueOf(tag.getString("kind")), tag.hasUUID("id") ? tag.getUUID("id") : null); }
        catch (final IllegalArgumentException invalid) { return null; }
    }
    public String scopeLabel() {
        return switch (this.scope.kind()) {
            case PUBLIC -> "Global public channel";
            case TEAM -> "Private FTB team: " + TeamAccess.teamName(this.scope.id());
            case PLAYER -> "Private player: " + this.scope.id().toString().substring(0,8);
        };
    }
    public void writeMenu(final FriendlyByteBuf buffer) {
        buffer.writeBlockPos(this.worldPosition); buffer.writeUtf(this.key,64);
        buffer.writeBoolean(this.scope.kind() != ChannelKey.Kind.PUBLIC); buffer.writeUtf(this.scopeLabel(),128);
    }
    @Override public Component getDisplayName() { return this.getBlockState().getBlock().getName(); }
    @Override public AbstractContainerMenu createMenu(final int id, final Inventory inventory, final net.minecraft.world.entity.player.Player player) {
        return new WirelessMenu(id, inventory, this);
    }
}
