package me.lilyorb.pipeme.block;

import me.lilyorb.pipeme.network.ResourceType;
import me.lilyorb.pipeme.transport.PipeTier;

public final class WirelessPipeBlock extends me.lilyorb.pipeme.core.block.WirelessPipeBlock {
    public WirelessPipeBlock(final ResourceType type, final Properties properties) { super(type,null,properties); }
    public WirelessPipeBlock(final PipeTier tier, final Properties properties) { super(ResourceType.ITEM,tier,properties); }
}
