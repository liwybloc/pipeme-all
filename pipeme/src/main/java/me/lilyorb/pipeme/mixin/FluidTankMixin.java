package me.lilyorb.pipeme.mixin;

import me.lilyorb.pipeme.core.network.PipeManager;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = FluidTank.class, remap = false)
public abstract class FluidTankMixin {
    @Inject(method = "fill", at = @At("RETURN"), remap = false)
    private void pipeMe$fill(final FluidStack stack, final IFluidHandler.FluidAction action, final CallbackInfoReturnable<Integer> callback) {
        if (action.execute() && callback.getReturnValue() > 0) PipeManager.storageChanged(this);
    }
    @Inject(method = "drain(ILnet/minecraftforge/fluids/capability/IFluidHandler$FluidAction;)Lnet/minecraftforge/fluids/FluidStack;", at = @At("RETURN"), remap = false)
    private void pipeMe$drain(final int amount, final IFluidHandler.FluidAction action, final CallbackInfoReturnable<FluidStack> callback) {
        if (action.execute() && !callback.getReturnValue().isEmpty()) PipeManager.storageChanged(this);
    }
}
