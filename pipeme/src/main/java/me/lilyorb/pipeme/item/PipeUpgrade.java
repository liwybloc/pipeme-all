package me.lilyorb.pipeme.item;

import me.lilyorb.pipeme.PipeConfig;
import me.lilyorb.pipeme.transport.PipeTier;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import org.jetbrains.annotations.NotNull;

public final class PipeUpgrade extends Item {
    private final PipeTier tier;
    public PipeUpgrade(final PipeTier tier) { super(new Properties()); this.tier = tier; }
    public PipeTier tier() { return this.tier; }
    @Override public void appendHoverText(final net.minecraft.world.item.ItemStack stack, final net.minecraft.world.level.Level level,
            final java.util.List<Component> tooltip, final net.minecraft.world.item.TooltipFlag flags) {
        appendRates(this.tier,tooltip);
    }
    public static void appendRates(final PipeTier tier, final java.util.List<Component> tooltip) {
        final PipeTier effective = tier.enabled(PipeConfig.INFINITY.get());
        if (effective != tier) tooltip.add(Component.translatable("message.pipeme.infinity_disabled").withStyle(net.minecraft.ChatFormatting.RED));
        for (final me.lilyorb.pipeme.network.ResourceType type : me.lilyorb.pipeme.network.ResourceType.values()) {
            if (type == me.lilyorb.pipeme.network.ResourceType.CHEMICAL && !net.minecraftforge.fml.ModList.get().isLoaded("mekanism")) continue;
            final String id = type.name().toLowerCase(java.util.Locale.ROOT);
            final Component label = Component.translatable("tooltip.pipeme.resource." + id);
            if (effective.infinite()) {
                tooltip.add(Component.translatable("tooltip.pipeme.rate_unlimited",label).withStyle(net.minecraft.ChatFormatting.GRAY));
                continue;
            }
            final String amount = java.text.NumberFormat.getIntegerInstance(java.util.Locale.ROOT).format(effective.amount(type));
            final Component quantity = Component.translatable("tooltip.pipeme.amount." + id,amount);
            tooltip.add(Component.translatable(effective.interval(type) == 1 ? "tooltip.pipeme.rate_tick" : "tooltip.pipeme.rate_interval",
                    label,quantity,effective.interval(type)).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }
    public static Direction face(final UseOnContext context) {
        return me.lilyorb.pipeme.block.PipeBlock.face(context.getLevel().getBlockState(context.getClickedPos()),
                context.getClickedPos(),context.getClickLocation());
    }
    @Override public @NotNull InteractionResult useOn(final UseOnContext context) {
        return InteractionResult.PASS;
    }
}
