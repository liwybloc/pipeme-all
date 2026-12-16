package me.lilyorb.pipeme.core.client;

import java.util.LinkedHashMap;
import java.util.List;
import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.block.WirelessPipeBlock;
import me.lilyorb.pipeme.core.routing.VisualArrow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

public final class PipeCoreIcons {
    private static final LinkedHashMap<Integer, List<BakedQuad>> CACHE = new LinkedHashMap<>(32, .75f, true);
    private PipeCoreIcons() {
    }

    public static void clear() {
        synchronized (CACHE) {
            CACHE.clear();
        }
    }

    public static int resources(final int[] arrows) {
        int mask = 0;
        for (final int arrow : arrows)
            mask |= VisualArrow.resources(arrow);
        return mask;
    }

    public static List<BakedQuad> geometry(final BlockState state, final int[] arrows) {
        int resources = resources(arrows);
        final var platform = me.lilyorb.pipeme.core.network.PipeManager.platform();
        if (platform == null) return List.of();
        final var kinds = platform.kinds();
        int iconMask = 0;
        for (final var kind : kinds)
            if (kind.icon() != null) iconMask |= 1 << kind.ordinal();
        resources &= iconMask;
        if (resources == 0 || state == null) return List.of();
        int faces = 0;
        for (int face = 0; face < 6; face++)
            if (state.getValue(PipeBlock.FACES[face]) == PipeBlock.Connection.NONE) faces |= 1 << face;
        if (faces == 0) return List.of();
        final boolean wireless = state.getBlock() instanceof WirelessPipeBlock;
        final int key = resources | faces << 8 | (wireless ? 1 << 14 : 0);
        synchronized (CACHE) {
            final List<BakedQuad> cached = CACHE.get(key);
            if (cached != null) return cached;
            final var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
            final TextureAtlasSprite[] sprites = new TextureAtlasSprite[8];
            for (final var kind : kinds)
                if ((resources & 1 << kind.ordinal()) != 0)
                    sprites[kind.ordinal()] = atlas.apply(new ResourceLocation(kind.icon()));
            final List<BakedQuad> result = bake(resources, faces, wireless, sprites);
            if (CACHE.size() >= 256) CACHE.remove(CACHE.keySet().iterator().next());
            CACHE.put(key, result);
            return result;
        }
    }

    public static List<BakedQuad> bake(
            final int resources, final int faces, final boolean wireless, final TextureAtlasSprite[] sprites) {
        return me.lilyorb.pipeme.core.client.CoreIconGeometry.bake(resources, faces, wireless, sprites);
    }
}
