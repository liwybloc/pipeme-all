package me.lilyorb.pipeme.interop;

import me.lilyorb.pipeme.network.ResourceType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class ConduitTypes {
    private static final TagKey<Block>[] TAGS = new TagKey[]{tag("item"),tag("energy"),tag("fluid"),tag("gas")};
    private ConduitTypes() {
    }
    private static TagKey<Block> tag(final String type) {
        return TagKey.create(Registries.BLOCK,new ResourceLocation("pipeme",type + "_conduits"));
    }
    public static int resources(final BlockState state) {
        int resources = 0;
        for (int type = 0;
        type < 4;
        type++) if (state.is(TAGS[type])) resources |= 1 << type;
        return resources;
    }
    public static boolean any(final BlockState state) {
        for (final TagKey<Block> tag : TAGS) if (state.is(tag)) return true;
        return false;
    }
    public static boolean supports(final BlockState state, final ResourceType type) {
        return state.is(TAGS[type.ordinal()]);
    }
}
