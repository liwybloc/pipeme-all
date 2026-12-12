package me.lilyorb.pipeme.core.client;

import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.block.WirelessPipeBlock;
import me.lilyorb.pipeme.core.routing.VisualArrow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.List;

public final class PipeCoreIcons {
    private static final ResourceLocation[] TEXTURES = {
            new ResourceLocation("pipeme","block/core_item"),
            new ResourceLocation("pipeme","block/core_energy"),
            new ResourceLocation("pipeme","block/core_fluid"),
            new ResourceLocation("pipeme","block/core_gas")
    };
    private static final LinkedHashMap<Integer,List<BakedQuad>> CACHE = new LinkedHashMap<>(32,.75f,true);
    private PipeCoreIcons() { }

    public static void clear() { synchronized (CACHE) { CACHE.clear(); } }

    public static int resources(final int[] arrows) {
        int mask = 0;
        for (final int arrow : arrows) mask |= VisualArrow.resources(arrow);
        return mask;
    }

    public static List<BakedQuad> geometry(final BlockState state, final int[] arrows) {
        final int resources = resources(arrows);
        if (resources == 0 || state == null) return List.of();
        int faces = 0;
        for (int face = 0; face < 6; face++) if (state.getValue(PipeBlock.FACES[face]) == PipeBlock.Connection.NONE) faces |= 1 << face;
        if (faces == 0) return List.of();
        final boolean wireless = state.getBlock() instanceof WirelessPipeBlock;
        final int key = resources | faces << 4 | (wireless ? 1 << 10 : 0);
        synchronized (CACHE) {
            final List<BakedQuad> cached = CACHE.get(key);
            if (cached != null) return cached;
            final var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
            final TextureAtlasSprite[] sprites = new TextureAtlasSprite[4];
            for (int type = 0; type < 4; type++) if ((resources & 1 << type) != 0) sprites[type] = atlas.apply(TEXTURES[type]);
            final List<BakedQuad> result = bake(resources,faces,wireless,sprites);
            if (CACHE.size() >= 256) CACHE.remove(CACHE.keySet().iterator().next());
            CACHE.put(key,result);
            return result;
        }
    }

    public static List<BakedQuad> bake(final int resources, final int faces, final boolean wireless, final TextureAtlasSprite[] sprites) {
        return me.lilyorb.pipeme.core.client.CoreIconGeometry.bake(resources,faces,wireless,sprites);
    }
}
