package me.lilyorb.pipeme.item;

import me.lilyorb.pipeme.transport.PipeTier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import java.util.List;

public final class TierPipeItem extends BlockItem {
    private final PipeTier tier;
    public TierPipeItem(final Block block, final PipeTier tier) {
        super(block,new Properties());
        this.tier = tier;
    }
    public static me.lilyorb.pipeme.block.PipeBlock.Variant variant(final ItemStack stack) {
        final var tag = stack.getTagElement("BlockStateTag");
        if (tag != null) for (final var value : me.lilyorb.pipeme.block.PipeBlock.Variant.values())
            if (value.getSerializedName().equals(tag.getString("variant"))) return value;
        return me.lilyorb.pipeme.block.PipeBlock.Variant.NORMAL;
    }
    public static ItemStack stack(final net.minecraft.world.item.Item item, final me.lilyorb.pipeme.block.PipeBlock.Variant variant) {
        final ItemStack stack = new ItemStack(item);
        if (variant != me.lilyorb.pipeme.block.PipeBlock.Variant.NORMAL && item instanceof TierPipeItem)
            stack.getOrCreateTagElement("BlockStateTag").putString("variant",variant.getSerializedName());
        return stack;
    }
    @Override public boolean isFoil(final ItemStack stack) {
        return variant(stack) == me.lilyorb.pipeme.block.PipeBlock.Variant.EPHEMERAL || super.isFoil(stack);
    }
    @Override public void appendHoverText(final ItemStack stack, final Level level, final List<Component> tooltip, final TooltipFlag flags) {
        final var variant = variant(stack);
        if (variant != me.lilyorb.pipeme.block.PipeBlock.Variant.NORMAL)
            tooltip.add(Component.translatable("tooltip.pipeme.variant." + variant.getSerializedName()).withStyle(net.minecraft.ChatFormatting.GRAY));
        PipeUpgrade.appendRates(this.tier,tooltip);
    }
}
