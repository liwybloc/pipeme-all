package me.lilyorb.pipeme.mixin;

import me.lilyorb.pipeme.core.network.PipeManager;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ItemStackHandler.class, remap = false)
public abstract class ItemStackHandlerMixin {
    @Inject(method = "setStackInSlot", at = @At("RETURN"), remap = false)
    private void pipeMe$set(final int slot, final ItemStack stack, final CallbackInfo callback) { PipeManager.storageChanged(this); }
    @Inject(method = "insertItem", at = @At("RETURN"), remap = false)
    private void pipeMe$insert(final int slot, final ItemStack stack, final boolean simulate, final CallbackInfoReturnable<ItemStack> callback) {
        if (!simulate && callback.getReturnValue().getCount() < stack.getCount()) PipeManager.storageChanged(this);
    }
    @Inject(method = "extractItem", at = @At("RETURN"), remap = false)
    private void pipeMe$extract(final int slot, final int amount, final boolean simulate, final CallbackInfoReturnable<ItemStack> callback) {
        if (!simulate && !callback.getReturnValue().isEmpty()) PipeManager.storageChanged(this);
    }
}
