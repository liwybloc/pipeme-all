package me.lilyorb.pipeme.core.item;

import me.lilyorb.pipeme.core.PipeConfig;
import me.lilyorb.pipeme.core.transport.PipeRate;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import org.jetbrains.annotations.NotNull;

public final class PipeUpgrade extends Item {
    private static java.util.function.Supplier<? extends ResourceKind[]> kinds;
    private static java.util.function.Predicate<ResourceKind> available;
    public static void configure(final java.util.function.Supplier<? extends ResourceKind[]> resources,
            final java.util.function.Predicate<ResourceKind> visible) {
        kinds = resources;
        available = visible;
    }
    private final PipeRate tier;
    public PipeUpgrade(final PipeRate tier) {
        super(new Properties());
        this.tier = tier;
    }
    public PipeRate tier() {
        return this.tier;
    }
    @Override
    public void appendHoverText(final net.minecraft.world.item.ItemStack stack,
            final net.minecraft.world.level.Level level, final java.util.List<Component> tooltip,
            final net.minecraft.world.item.TooltipFlag flags) {
        appendRates(this.tier, tooltip);
    }
    public static void appendRates(final PipeRate tier, final java.util.List<Component> tooltip) {
        final PipeRate effective = tier.enabled(PipeConfig.INFINITY.get());
        if (effective != tier)
            tooltip.add(Component.translatable("message.pipeme.infinity_disabled")
                            .withStyle(net.minecraft.ChatFormatting.RED));
        for (final ResourceKind type : kinds.get()) {
            if (!available.test(type)) continue;
            final String id = type.id();
            final Component label = Component.translatable("tooltip.pipeme.resource." + id);
            if (effective.infinite()) {
                tooltip.add(Component.translatable("tooltip.pipeme.rate_unlimited", label)
                                .withStyle(net.minecraft.ChatFormatting.GRAY));
                continue;
            }
            final String amount =
                    java.text.NumberFormat.getIntegerInstance(java.util.Locale.ROOT).format(effective.amount(type));
            final Component quantity = Component.translatable("tooltip.pipeme.amount." + id, amount);
            tooltip.add(Component
                            .translatable(effective.interval(type) == 1 ? "tooltip.pipeme.rate_tick"
                                                                        : "tooltip.pipeme.rate_interval",
                                    label, quantity, effective.interval(type))
                            .withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }
    public static Direction face(final UseOnContext context) {
        return me.lilyorb.pipeme.core.block.PipeBlock.face(context.getLevel().getBlockState(context.getClickedPos()),
                context.getClickedPos(), context.getClickLocation());
    }
    @Override
    @NotNull
    public InteractionResult useOn(final UseOnContext context) {
        return InteractionResult.PASS;
    }
}
