package me.lilyorb.pipeme.core.wireless;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

public interface WirelessBridge {
    Level getLevel();
    BlockPos getBlockPos();
    boolean isRemoved();
    boolean routeActive();
    Object channel();
}
