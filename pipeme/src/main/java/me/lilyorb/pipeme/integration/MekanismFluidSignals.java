package me.lilyorb.pipeme.integration;

import mekanism.api.fluid.IMekanismFluidHandler;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;

public final class MekanismFluidSignals {
    private MekanismFluidSignals() {
    }
    public static Object[] sources(final BlockEntity machine, final Direction side, final Object handler) {
        if (machine instanceof final IMekanismFluidHandler fluid) return fluid.getFluidTanks(side).toArray();
        if (handler instanceof final IMekanismFluidHandler fluid) return fluid.getFluidTanks(side).toArray();
        return ResourceAdapter.NO_SIGNALS;
    }
}
