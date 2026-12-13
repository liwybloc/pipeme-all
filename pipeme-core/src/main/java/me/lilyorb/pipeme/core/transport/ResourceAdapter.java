package me.lilyorb.pipeme.core.transport;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;

public interface ResourceAdapter {
    Object[] NO_SIGNALS = new Object[0];
    default Object[] signals(final BlockEntity machine, final Direction side, final Object handler) {
        return NO_SIGNALS;
    }
    ResourcePort open(BlockEntity machine, Direction side, ResourceFilter filter, Runnable invalidated);
    default boolean same(final Payload a, final Payload b) {
        return a.type() == b.type() && a.variant().equals(b.variant());
    }
    String resourceId(Payload payload);
    default boolean resourceTag(final Payload payload, final String tag) {
        return false;
    }
    default boolean matchesNbt(final Payload payload, final CompoundTag nbt) {
        return false;
    }
    CompoundTag save(Payload resource);
    Payload load(CompoundTag tag);
}
