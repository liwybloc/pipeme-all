package me.lilyorb.pipeme.core.item;

import me.lilyorb.pipeme.core.PipeConfig;
import me.lilyorb.pipeme.core.network.PipeManager;
import me.lilyorb.pipeme.core.network.PipeWirelessAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandlerModifiable;

public final class PipeUpgradeInventory implements IItemHandlerModifiable {
    private final ServerLevel level;
    private final BlockPos position;
    private final int face;
    public PipeUpgradeInventory(final ServerLevel level, final BlockPos position, final int face) {
        this.level = level;
        this.position = position.immutable();
        this.face = face;
    }
    private void check(final int slot) {
        if (slot != 0) throw new IndexOutOfBoundsException(slot);
    }
    @Override
    public int getSlots() {
        return 1;
    }
    @Override
    public int getSlotLimit(final int slot) {
        this.check(slot);
        return 1;
    }
    @Override
    public ItemStack getStackInSlot(final int slot) {
        this.check(slot);
        if (!this.level.hasChunkAt(this.position)) return ItemStack.EMPTY;
        if (this.level.getBlockEntity(this.position) instanceof final PipeWirelessAccess wireless)
            return wireless.upgradeInventory().getStackInSlot(0).copy();
        return PipeManager.get(this.level).upgradeStack(this.position, this.face);
    }
    @Override
    public boolean isItemValid(final int slot, final ItemStack stack) {
        this.check(slot);
        return stack.getItem() instanceof final PipeUpgrade upgrade
                && (!upgrade.tier().infinite() || PipeConfig.INFINITY.get());
    }
    @Override
    public void setStackInSlot(final int slot, final ItemStack stack) {
        this.check(slot);
        if (!this.level.hasChunkAt(this.position)) throw new IllegalStateException("Pipe chunk is unloaded");
        if (!stack.isEmpty() && (!this.isItemValid(slot, stack) || stack.getCount() != 1))
            throw new IllegalArgumentException("Expected one enabled pipe upgrade");
        if (this.level.getBlockEntity(this.position) instanceof final PipeWirelessAccess wireless)
            wireless.upgradeInventory().setStackInSlot(0, stack.copy());
        else
            PipeManager.get(this.level).upgradeStack(this.position, this.face, stack);
    }
    @Override
    public ItemStack insertItem(final int slot, final ItemStack stack, final boolean simulate) {
        if (stack.isEmpty() || !this.isItemValid(slot, stack) || !this.getStackInSlot(slot).isEmpty()) return stack;
        if (!simulate) this.setStackInSlot(slot, stack.copyWithCount(1));
        return stack.getCount() == 1 ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - 1);
    }
    @Override
    public ItemStack extractItem(final int slot, final int amount, final boolean simulate) {
        final ItemStack installed = this.getStackInSlot(slot);
        if (installed.isEmpty() || amount <= 0) return ItemStack.EMPTY;
        if (!simulate) this.setStackInSlot(slot, ItemStack.EMPTY);
        return installed;
    }
}
