package me.lilyorb.pipeme.mixin;

import me.lilyorb.pipeme.core.network.PipeManager;
import net.minecraftforge.energy.EnergyStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = EnergyStorage.class, remap = false)
public abstract class EnergyStorageMixin {
    @Inject(method = {"receiveEnergy", "extractEnergy"}, at = @At("RETURN"), remap = false)
    private void pipeMe$changed(final int amount, final boolean simulate, final CallbackInfoReturnable<Integer> callback) {
        if (!simulate && callback.getReturnValue() > 0) PipeManager.storageChanged(this);
    }
}
