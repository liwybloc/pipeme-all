package me.lilyorb.pipeme.mixin;

import me.lilyorb.pipeme.core.network.PipeManager;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlockEntity.class, remap = false)
public abstract class BlockEntityMixin {
    // Both names are explicit because this hook must also work in the cached official-mapped runtime.
    @Group(name = "changed", min = 1, max = 1)
    @Inject(method = "setChanged()V", at = @At("RETURN"), require = 0, remap = false)
    private void pipeMe$changedDevelopment(final CallbackInfo callback) { PipeManager.storageChanged(this); }

    @Group(name = "changed", min = 1, max = 1)
    @Inject(method = "m_6596_()V", at = @At("RETURN"), require = 0, remap = false)
    private void pipeMe$changedProduction(final CallbackInfo callback) { PipeManager.storageChanged(this); }
}
