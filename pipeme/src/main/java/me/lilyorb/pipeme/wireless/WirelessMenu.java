package me.lilyorb.pipeme.wireless;

import me.lilyorb.pipeme.PipeMe;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class WirelessMenu extends AbstractContainerMenu {
    private final WirelessPipeEntity entity;
    private final Player viewer;
    private String key;
    private boolean privateChannel;
    private String scope;
    private String message = "";

    public WirelessMenu(final int id, final Inventory inventory, final WirelessPipeEntity entity) {
        this(id, inventory, entity, entity.key(), entity.scope().kind() != ChannelKey.Kind.PUBLIC, entity.scopeLabel());
    }
    public static WirelessMenu client(final int id, final Inventory inventory, final FriendlyByteBuf buffer) {
        final BlockPos position = buffer.readBlockPos();
        return new WirelessMenu(id, inventory, null, buffer.readUtf(64), buffer.readBoolean(), buffer.readUtf(128));
    }
    private WirelessMenu(final int id, final Inventory inventory, final WirelessPipeEntity entity, final String key, final boolean privateChannel, final String scope) {
        super(PipeMe.WIRELESS_MENU.get(), id);
        this.entity = entity; this.viewer = inventory.player;
        this.update(key, privateChannel, scope, "");
        for (int row = 0; row < 3; row++) for (int column = 0; column < 9; column++) this.addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, 114 + row * 18));
        for (int column = 0; column < 9; column++) this.addSlot(new Slot(inventory, column, 8 + column * 18, 172));
    }
    public String key() { return this.key; }
    public boolean privateChannel() { return this.privateChannel; }
    public String scope() { return this.scope; }
    public String message() { return this.message; }
    public void update(final String key, final boolean privateChannel, final String scope, final String message) {
        this.key = key; this.privateChannel = privateChannel; this.scope = scope; this.message = message;
    }
    public boolean apply(final ServerPlayer player, final String key, final boolean privateChannel) {
        if (player != this.viewer || !this.stillValid(player)) return false;
        try {
            this.entity.configure(player, key, privateChannel);
            this.update(this.entity.key(), this.entity.scope().kind() != ChannelKey.Kind.PUBLIC, this.entity.scopeLabel(), "Channel saved");
            return true;
        } catch (final IllegalArgumentException | IllegalStateException failure) {
            this.message = failure.getMessage();
            return false;
        }
    }
    @Override public boolean stillValid(final Player player) {
        if (this.entity == null) return player.level().isClientSide;
        return player == this.viewer && player instanceof final ServerPlayer server && !this.entity.isRemoved()
                && player.level() == this.entity.getLevel() && player.distanceToSqr(this.entity.getBlockPos().getCenter()) <= 64
                && player.level().hasChunkAt(this.entity.getBlockPos()) && player.level().getBlockEntity(this.entity.getBlockPos()) == this.entity
                && this.entity.canManage(server);
    }
    @Override public void clicked(final int slot, final int button, final ClickType type, final Player player) {
        if (this.stillValid(player)) super.clicked(slot, button, type, player);
    }
    @Override public ItemStack quickMoveStack(final Player player, final int index) {
        if (!this.stillValid(player) || index < 0 || index >= this.slots.size()) return ItemStack.EMPTY;
        final Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        final ItemStack stack = slot.getItem();
        final ItemStack original = stack.copy();
        if (index < 27) { if (!this.moveItemStackTo(stack,27,36,false)) return ItemStack.EMPTY; }
        else if (!this.moveItemStackTo(stack,0,27,false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
