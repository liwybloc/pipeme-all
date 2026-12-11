package me.lilyorb.pipeme.client;

import me.lilyorb.pipeme.PipeMe;
import me.lilyorb.pipeme.block.PipeBlock;
import me.lilyorb.pipeme.block.WirelessPipeBlock;
import me.lilyorb.pipeme.core.routing.VisualArrow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

public final class PipeCoreIcons {
    private static final ResourceLocation[] TEXTURES = {
            new ResourceLocation(PipeMe.MODID,"block/core_item"),
            new ResourceLocation(PipeMe.MODID,"block/core_energy"),
            new ResourceLocation(PipeMe.MODID,"block/core_fluid"),
            new ResourceLocation(PipeMe.MODID,"block/core_gas")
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
        final int count = Integer.bitCount(resources & 15);
        if (count == 0) return List.of();
        final List<BakedQuad> quads = new ArrayList<>(count * Integer.bitCount(faces & 63));
        final double core = wireless ? 6 : 8;
        final double size = count == 1 ? core - 1 : (core - 1.5) / 2;
        for (final Direction face : Direction.values()) {
            if ((faces & 1 << face.get3DDataValue()) == 0) continue;
            final int normal = face.getAxis().ordinal();
            final int horizontal = normal == 0 ? 2 : 0;
            final int vertical = normal == 1 ? 2 : 1;
            final int sign = face.getAxisDirection().getStep();
            int index = 0;
            for (int type = 0; type < 4; type++) {
                if ((resources & 1 << type) == 0) continue;
                final double x = count == 1 ? 0 : count == 3 && index == 2 ? 0 : (index % 2 == 0 ? -1 : 1) * core / 4;
                final double y = count <= 2 ? 0 : (index < 2 ? 1 : -1) * core / 4;
                final double[][] points = new double[4][3];
                final double[] xs = {-1,1,1,-1}, ys = {1,1,-1,-1};
                for (int vertex = 0; vertex < 4; vertex++) {
                    points[vertex][normal] = (8 + sign * (core / 2 + .035)) / 16;
                    points[vertex][horizontal] = (8 + (x + xs[vertex] * size / 2) * (normal == 2 ? sign : -sign)) / 16;
                    points[vertex][vertical] = (8 + y + ys[vertex] * size / 2) / 16;
                }
                PipeVisualModel.emitQuad(quads,sprites[type],points,normal,sign,0xffffff,-1,new double[]{0,16,16,0},new double[]{0,0,16,16});
                index++;
            }
        }
        return List.copyOf(quads);
    }
}
