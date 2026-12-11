package me.lilyorb.pipeme.core.wireless;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Identity and permission policy stay with the implementation; channel keys are opaque equality values. */
public interface WirelessBridge {
    Level getLevel();
    BlockPos getBlockPos();
    boolean isRemoved();
    boolean routeActive();
    Object channel();
}
