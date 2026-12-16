package me.lilyorb.pipeme.core.item;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class WrenchSettings {
    public static final int DEFAULT = me.lilyorb.pipeme.core.item.WrenchState.DEFAULT;
    public static final int OTHER_MODS = 256, OTHER_CONFIGURED = 512, INSTANT = 1024;
    public record Option(int flag, String key, int resourceOrdinal) {}
    public static java.util.List<Option> options() {
        final var options = new java.util.ArrayList<Option>();
        for (final var kind : me.lilyorb.pipeme.core.network.PipeManager.platform().displayKinds())
            options.add(new Option(1 << kind.ordinal(), kind.wrenchKey(), kind.ordinal()));
        options.add(new Option(OTHER_MODS, "other_mods", -1));
        options.add(new Option(OTHER_CONFIGURED, "other_configured", -1));
        options.add(new Option(INSTANT, "instant", -1));
        return java.util.List.copyOf(options);
    }
    private WrenchSettings() {
    }
    public static int read(final ItemStack stack) {
        return me.lilyorb.pipeme.core.item.WrenchState.read(stack);
    }
    public static void write(final ItemStack stack, final int settings) {
        me.lilyorb.pipeme.core.item.WrenchState.write(stack, settings);
    }
    public static boolean wrench(final ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof PipeWrenchItem || WrenchState.taggedWrench(stack));
    }
    public static ItemStack find(final Player player) {
        if (player.getMainHandItem().getItem() instanceof PipeWrenchItem) return player.getMainHandItem();
        if (player.getOffhandItem().getItem() instanceof PipeWrenchItem) return player.getOffhandItem();
        for (int slot = 0; slot < player.getInventory().items.size(); slot++) {
            final ItemStack stack = player.getInventory().getItem(slot);
            if (stack.getItem() instanceof PipeWrenchItem) return stack;
        }
        return ItemStack.EMPTY;
    }
    public static boolean instant(final Player player, final ItemStack held) {
        final ItemStack settings = held.getItem() instanceof PipeWrenchItem ? held : find(player);
        return wrench(held) && (settings.isEmpty() || (read(settings) & INSTANT) != 0);
    }
}
