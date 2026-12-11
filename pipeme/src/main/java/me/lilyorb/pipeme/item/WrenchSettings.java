package me.lilyorb.pipeme.item;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class WrenchSettings {
    public static final int DEFAULT = 127;
    public static final int OTHER_MODS = 16, OTHER_CONFIGURED = 32, INSTANT = 64;
    private static final TagKey<Item> TOOLS = TagKey.create(Registries.ITEM,new ResourceLocation("forge:tools/wrench"));
    private static final TagKey<Item> WRENCHES = TagKey.create(Registries.ITEM,new ResourceLocation("forge:wrenches"));
    public enum Option {
        ITEMS(1,"items"), FLUIDS(4,"fluids"), ENERGY(2,"energy"), GAS(8,"gas"),
        OTHER_MODS(16,"other_mods"), OTHER_CONFIGURED(32,"other_configured"), INSTANT(64,"instant");
        public final int flag;
        public final String key;
        Option(final int flag, final String key) { this.flag = flag; this.key = key; }
    }
    private WrenchSettings() { }
    public static int read(final ItemStack stack) {
        final var tag = stack.getTagElement("WrenchMe");
        return tag == null || !tag.contains("settings",net.minecraft.nbt.Tag.TAG_INT) ? DEFAULT : tag.getInt("settings") & DEFAULT;
    }
    public static void write(final ItemStack stack, final int settings) { stack.getOrCreateTagElement("WrenchMe").putInt("settings",settings & DEFAULT); }
    public static boolean wrench(final ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof PipeWrench || stack.is(TOOLS) || stack.is(WRENCHES)) return true;
        final var tags = stack.getTags().iterator();
        while (tags.hasNext()) {
            final String path = tags.next().location().getPath();
            if (path.equals("wrench") || path.equals("wrenches") || path.endsWith("/wrench") || path.endsWith("/wrenches")) return true;
        }
        return false;
    }
    public static ItemStack find(final Player player) {
        if (player.getMainHandItem().getItem() instanceof PipeWrench) return player.getMainHandItem();
        if (player.getOffhandItem().getItem() instanceof PipeWrench) return player.getOffhandItem();
        for (int slot = 0; slot < player.getInventory().items.size(); slot++) {
            final ItemStack stack = player.getInventory().getItem(slot);
            if (stack.getItem() instanceof PipeWrench) return stack;
        }
        return ItemStack.EMPTY;
    }
    public static boolean instant(final Player player, final ItemStack held) {
        final ItemStack settings = held.getItem() instanceof PipeWrench ? held : find(player);
        return wrench(held) && (settings.isEmpty() || (read(settings) & INSTANT) != 0);
    }
}
