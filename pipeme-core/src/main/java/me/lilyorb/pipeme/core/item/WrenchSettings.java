package me.lilyorb.pipeme.core.item;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class WrenchSettings {
    public static final int DEFAULT = me.lilyorb.pipeme.core.item.WrenchState.DEFAULT;
    public static final int OTHER_MODS = 16, OTHER_CONFIGURED = 32, INSTANT = 64;
    public enum Option {
        ITEMS(1,"items"), FLUIDS(4,"fluids"), ENERGY(2,"energy"), GAS(8,"gas"),
        OTHER_MODS(16,"other_mods"), OTHER_CONFIGURED(32,"other_configured"), INSTANT(64,"instant");
        public final int flag;
        public final String key;
        Option(final int flag, final String key) { this.flag = flag; this.key = key; }
    }
    private WrenchSettings() { }
    public static int read(final ItemStack stack) { return me.lilyorb.pipeme.core.item.WrenchState.read(stack); }
    public static void write(final ItemStack stack, final int settings) { me.lilyorb.pipeme.core.item.WrenchState.write(stack,settings); }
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
