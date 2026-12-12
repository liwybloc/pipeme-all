package me.lilyorb.pipeme.core.client;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import java.util.ArrayList;
import java.util.List;

public final class CoreIconGeometry {
    private CoreIconGeometry() { }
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
                PipeModel.emitQuad(quads,sprites[type],points,normal,sign,0xffffff,-1,new double[]{0,16,16,0},new double[]{0,0,16,16});
                index++;
            }
        }
        return List.copyOf(quads);
    }
}
