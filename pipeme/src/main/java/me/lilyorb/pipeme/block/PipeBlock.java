package me.lilyorb.pipeme.block;

import me.lilyorb.pipeme.network.ResourceType;
import me.lilyorb.pipeme.transport.PipeTier;
import net.minecraft.world.level.block.state.BlockBehaviour;

public class PipeBlock extends me.lilyorb.pipeme.core.block.PipeBlock {
    public PipeBlock(final ResourceType resourceType, final BlockBehaviour.Properties properties) {
        this(resourceType,null,properties);
    }
    public PipeBlock(final PipeTier tier, final BlockBehaviour.Properties properties) {
        this(ResourceType.ITEM,tier,properties);
    }
    protected PipeBlock(final ResourceType resourceType, final PipeTier tier, final BlockBehaviour.Properties properties) {
        super(resourceType,tier,properties);
    }
    @Override public PipeTier tier() { return (PipeTier) super.tier(); }
    @Override public ResourceType resourceType() { return (ResourceType) super.resourceType(); }
}
