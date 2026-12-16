package me.lilyorb.pipeme.core.wireless;

import java.util.ArrayList;
import java.util.List;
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
    private static java.util.function.Supplier<net.minecraft.world.inventory.MenuType<WirelessMenu>> type;
    public static void configure(
            final java.util.function.Supplier<net.minecraft.world.inventory.MenuType<WirelessMenu>> menuType) {
        if (type != null) throw new IllegalStateException("Wireless menu already configured");
        type = java.util.Objects.requireNonNull(menuType);
    }
    private final WirelessMenuAccess entity;
    private final Player viewer;
    private String key;
    private boolean privateChannel;
    private String scope;
    private String message = "";
    private List<String> locations = List.of();

    public WirelessMenu(final int id, final Inventory inventory, final WirelessMenuAccess entity) {
        this(id, inventory, entity, entity.key(), entity.scope().kind() != ChannelKey.Kind.PUBLIC, entity.scopeLabel(),
                entity instanceof final WirelessBridge bridge
                                && entity.blockEntity().getLevel()
                                                instanceof final net.minecraft.server.level.ServerLevel level
                        ? WirelessFabric.locations(level.getServer(), bridge)
                        : List.of());
    }
    public static WirelessMenu client(final int id, final Inventory inventory, final FriendlyByteBuf buffer) {
        final BlockPos position = buffer.readBlockPos();
        final String key = buffer.readUtf(64);
        final boolean privateChannel = buffer.readBoolean();
        final String scope = buffer.readUtf(128);
        final int count = buffer.readVarInt();
        final List<String> locations = new ArrayList<>(Math.min(count, 256));
        for (int index = 0; index < count; index++)
            locations.add(buffer.readUtf(256));
        return new WirelessMenu(id, inventory, null, key, privateChannel, scope, locations);
    }
    private WirelessMenu(final int id, final Inventory inventory, final WirelessMenuAccess entity, final String key,
            final boolean privateChannel, final String scope, final List<String> locations) {
        super(java.util.Objects.requireNonNull(type, "Wireless menu is not configured").get(), id);
        this.entity = entity;
        this.viewer = inventory.player;
        this.update(key, privateChannel, scope, "");
        this.locations = List.copyOf(locations);
        for (int row = 0; row < 3; row++)
            for (int column = 0; column < 9; column++)
                this.addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, 114 + row * 18));
        for (int column = 0; column < 9; column++)
            this.addSlot(new Slot(inventory, column, 8 + column * 18, 172));
    }
    public String key() {
        return this.key;
    }
    public WirelessMenuAccess entity() {
        return this.entity;
    }
    public boolean privateChannel() {
        return this.privateChannel;
    }
    public String scope() {
        return this.scope;
    }
    public String message() {
        return this.message;
    }
    public List<String> locations() {
        return this.locations;
    }
    public void update(final String key, final boolean privateChannel, final String scope, final String message) {
        this.key = key;
        this.privateChannel = privateChannel;
        this.scope = scope;
        this.message = message;
    }
    public void locations(final List<String> value) {
        this.locations = List.copyOf(value);
    }
    public boolean apply(final ServerPlayer player, final String key, final boolean privateChannel) {
        if (player != this.viewer || !this.stillValid(player)) return false;
        try {
            this.entity.configure(player, key, privateChannel);
            this.update(this.entity.key(), this.entity.scope().kind() != ChannelKey.Kind.PUBLIC,
                    this.entity.scopeLabel(), "Channel saved");
            return true;
        } catch (final IllegalArgumentException | IllegalStateException failure) {
            this.message = failure.getMessage();
            return false;
        }
    }
    @Override
    public boolean stillValid(final Player player) {
        if (this.entity == null) return player.level().isClientSide;
        return player == this.viewer && player instanceof final ServerPlayer server
                && !this.entity.blockEntity().isRemoved() && player.level() == this.entity.blockEntity().getLevel()
                && player.distanceToSqr(this.entity.blockEntity().getBlockPos().getCenter()) <= 64
                && player.level().hasChunkAt(this.entity.blockEntity().getBlockPos())
                && player.level().getBlockEntity(this.entity.blockEntity().getBlockPos()) == this.entity.blockEntity()
                && this.entity.canManage(server);
    }
    @Override
    public void clicked(final int slot, final int button, final ClickType type, final Player player) {
        if (this.stillValid(player)) super.clicked(slot, button, type, player);
    }
    @Override
    public ItemStack quickMoveStack(final Player player, final int index) {
        if (!this.stillValid(player) || index < 0 || index >= this.slots.size()) return ItemStack.EMPTY;
        final Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        final ItemStack stack = slot.getItem();
        final ItemStack original = stack.copy();
        if (index < 27) {
            if (!this.moveItemStackTo(stack, 27, 36, false)) return ItemStack.EMPTY;
        } else if (!this.moveItemStackTo(stack, 0, 27, false))
            return ItemStack.EMPTY;
        if (stack.isEmpty())
            slot.set(ItemStack.EMPTY);
        else
            slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
