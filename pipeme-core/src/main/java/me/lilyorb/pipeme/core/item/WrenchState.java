package me.lilyorb.pipeme.core.item;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class WrenchState {
    public static final int DEFAULT = 2047;
    private static final TagKey<Item> TOOLS =
            TagKey.create(Registries.ITEM, new ResourceLocation("forge:tools/wrench"));
    private static final TagKey<Item> WRENCHES = TagKey.create(Registries.ITEM, new ResourceLocation("forge:wrenches"));
    private WrenchState() {
    }
    public static int read(final ItemStack stack) {
        final var tag = stack.getTagElement("WrenchMe");
        return tag == null || !tag.contains("settings", net.minecraft.nbt.Tag.TAG_INT) ? DEFAULT
                : tag.getInt("version") < 2 ? migrate(tag.getInt("settings"))
                                            : tag.getInt("settings") & DEFAULT;
    }
    public static int migrate(final int settings) {
        return (settings & 15) | (settings & 112) << 4;
    }
    public static void write(final ItemStack stack, final int settings) {
        final var tag = stack.getOrCreateTagElement("WrenchMe");
        tag.putInt("settings", settings & DEFAULT);
        tag.putInt("version", 2);
    }
    public static boolean taggedWrench(final ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.is(TOOLS) || stack.is(WRENCHES)) return true;
        final var tags = stack.getTags().iterator();
        while (tags.hasNext()) {
            final String path = tags.next().location().getPath();
            if (path.equals("wrench") || path.equals("wrenches") || path.endsWith("/wrench")
                    || path.endsWith("/wrenches"))
                return true;
        }
        return false;
    }
}
