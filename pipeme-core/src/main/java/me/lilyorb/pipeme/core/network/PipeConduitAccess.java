package me.lilyorb.pipeme.core.network;

import me.lilyorb.pipeme.core.transport.ResourceFilter;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import me.lilyorb.pipeme.core.transport.ResourcePort;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;

public interface PipeConduitAccess {
    Object peerIdentity(BlockEntity peer, Direction side);
    ResourcePort port(BlockEntity peer, Direction side, ResourceKind kind, ResourceFilter filter);
}
