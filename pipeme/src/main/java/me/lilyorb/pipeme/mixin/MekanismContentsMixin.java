package me.lilyorb.pipeme.mixin;

import me.lilyorb.pipeme.core.network.PipeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "mekanism.common.tile.base.TileEntityMekanism", remap = false)
public abstract class MekanismContentsMixin {
    @Inject(method = "onContentsChanged()V", at = @At("RETURN"), remap = false)
    private void pipeMe$changed(final CallbackInfo callback) { PipeManager.storageChanged(this); }
}
