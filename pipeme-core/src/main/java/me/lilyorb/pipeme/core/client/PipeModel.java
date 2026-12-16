package me.lilyorb.pipeme.core.client;

import java.util.*;
import me.lilyorb.pipeme.core.routing.ArrowLayout;
import me.lilyorb.pipeme.core.routing.VisualArrow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;

public abstract class PipeModel extends BakedModelWrapper<BakedModel> {
    protected static final ModelProperty<int[]> ARROWS = new ModelProperty<>();
    public static final int TINT_BASE = 100;
    private static final Set<Materials> MATERIALS = Collections.newSetFromMap(new WeakHashMap<>());
    private final Materials materials;
    public static long builds, hits, buildNanos;

    public static final class Materials {
        private final ResourceLocation arrow;
        private final ResourceLocation collar;
        private final Runnable clearOverlay;
        private final LinkedHashMap<int[], List<BakedQuad>> cache = new LinkedHashMap<>(64, .75f, true);
        private int cachedQuads;

        public Materials(final ResourceLocation arrow, final ResourceLocation collar, final Runnable clearOverlay) {
            this.arrow = Objects.requireNonNull(arrow);
            this.collar = Objects.requireNonNull(collar);
            this.clearOverlay = Objects.requireNonNull(clearOverlay);
            synchronized (MATERIALS) {
                MATERIALS.add(this);
            }
        }
        public void clear() {
            synchronized (this.cache) {
                this.cache.clear();
                this.cachedQuads = 0;
            }
            this.clearOverlay.run();
        }
    }
    protected PipeModel(final BakedModel original, final Materials materials) {
        super(original);
        this.materials = Objects.requireNonNull(materials);
    }
    public static void clearAll() {
        synchronized (MATERIALS) {
            for (final Materials materials : MATERIALS)
                materials.clear();
        }
    }
    protected List<BakedQuad> extraGeometry(final BlockState state, final int[] arrows) {
        return List.of();
    }
    @Override
    public net.minecraftforge.client.ChunkRenderTypeSet getRenderTypes(
            final BlockState state, final RandomSource random, final ModelData data) {
        final var base = this.originalModel.getRenderTypes(state, random, data);
        final int[] arrows = data.get(ARROWS);
        return arrows == null || arrows.length == 0
                ? base
                : net.minecraftforge.client.ChunkRenderTypeSet.union(
                          base, net.minecraftforge.client.ChunkRenderTypeSet.of(RenderType.cutout()));
    }
    @Override
    public List<BakedQuad> getQuads(final BlockState state, final Direction side, final RandomSource random,
            final ModelData data, final RenderType type) {
        final int[] arrows = data.get(ARROWS);
        final boolean hasArrows = arrows != null && arrows.length != 0;
        final boolean overlayPass = type == null || type == RenderType.cutout();
        final boolean basePass = type == null || this.originalModel.getRenderTypes(state, random, data).contains(type);
        final List<BakedQuad> base =
                basePass ? this.originalModel.getQuads(state, side, random, data, type) : List.of();
        if (side != null || !hasArrows || !overlayPass) return base;
        final List<BakedQuad> overlay = geometry(arrows);
        final List<BakedQuad> icons = this.extraGeometry(state, arrows);
        if (base.isEmpty() && icons.isEmpty()) return overlay;
        final List<BakedQuad> result = new ArrayList<>(base.size() + overlay.size() + icons.size());
        result.addAll(base);
        result.addAll(overlay);
        result.addAll(icons);
        return result;
    }
    private List<BakedQuad> geometry(final int[] arrows) {
        synchronized (this.materials.cache) {
            final List<BakedQuad> cached = this.materials.cache.get(arrows);
            if (cached != null) {
                hits++;
                return cached;
            }
        }
        final long started = System.nanoTime();
        final var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        final List<BakedQuad> immutable =
                bakeGeometry(arrows, atlas.apply(this.materials.arrow), atlas.apply(this.materials.collar));
        synchronized (this.materials.cache) {
            builds++;
            buildNanos += System.nanoTime() - started;
            if (immutable.size() <= 65536) {
                while (!this.materials.cache.isEmpty()
                        && (this.materials.cache.size() >= 4096
                                || this.materials.cachedQuads + immutable.size() > 65536)) {
                    final var iterator = this.materials.cache.entrySet().iterator();
                    this.materials.cachedQuads -= iterator.next().getValue().size();
                    iterator.remove();
                }
                final List<BakedQuad> old = this.materials.cache.put(arrows, immutable);
                this.materials.cachedQuads += immutable.size() - (old == null ? 0 : old.size());
            }
        }
        return immutable;
    }
    public static List<BakedQuad> bakeGeometry(
            final int[] arrows, final TextureAtlasSprite arrow, final TextureAtlasSprite collar) {
        return bakeGeometry(arrows, arrow, collar, null);
    }
    public static List<BakedQuad> bakeGeometry(final int[] arrows, final TextureAtlasSprite arrow,
            final TextureAtlasSprite collar, final java.util.function.IntUnaryOperator palette) {
        final List<BakedQuad> result = new ArrayList<>();
        final boolean[] collarBackground = {false};
        ArrowLayout.emit(ArrowLayout.connections(arrows), (state, color, from, to, acrossFrom, acrossTo, head) -> {
            if (head) collarBackground[0] = false;
            final boolean firstCollar = !head && !collarBackground[0];
            if (!head) collarBackground[0] = true;
            final int arm = VisualArrow.arm(state), axis = arm >>> 1 == 0 ? 1 : arm >>> 1 == 1 ? 2 : 0;
            final int first = axis == 0 ? 1 : 0, second = axis == 2 ? 1 : 2;
            final boolean wide = VisualArrow.head(state);
            final double width = wide ? 11 : 8;
            final int tint = head ? VisualArrow.insertion(state) ? 17 : 16 : color;
            final int rgb = palette == null ? 0xffffff
                    : head                  ? VisualArrow.insertion(state) ? 0x3ab3da : 0xf9801d
                                            : palette.applyAsInt(color);
            if (wide && !head) {
                shoulder(result, collar, axis, arm, acrossFrom, acrossTo, state, color, rgb,
                        palette == null ? TINT_BASE + tint : -1, firstCollar, palette == null);
                return;
            }
            for (int face = 0; face < 4; face++) {
                final int normal = face < 2 ? first : second, transverse = face < 2 ? second : first,
                          sign = (face & 1) == 0 ? -1 : 1;
                if (firstCollar) {
                    final double span = (to - from) * Integer.bitCount(VisualArrow.channels(state));
                    plane(result, collar, axis, normal, transverse, arm, sign, width, wide,
                            VisualArrow.outward(state) ? from : to - span,
                            VisualArrow.outward(state) ? from + span : to, acrossFrom, acrossTo,
                            palette == null ? 0xffffff : 0x303030, false, state, .010,
                            palette == null ? TINT_BASE + 18 : -1);
                }
                final double gap = head ? 0 : Math.min((to - from) * .13, .0015);
                double lo = acrossFrom, hi = acrossTo;
                if (wide && head) {
                    final double center = (lo + hi) * .5;
                    final double half = Math.min((hi - lo) * .5, 3 * (to - from) / (2 * width));
                    lo = center - half;
                    hi = center + half;
                }
                plane(result, head ? arrow : collar, axis, normal, transverse, arm, sign, width, wide, from + gap,
                        to - gap, lo, hi, rgb, head, state, .025, palette == null ? TINT_BASE + tint : -1);
            }
        });
        return List.copyOf(result);
    }
    private static void plane(final List<BakedQuad> output, final TextureAtlasSprite sprite, final int axis,
            final int normal, final int transverse, final int arm, final int sign, final double width,
            final boolean wide, final double from, final double to, final double acrossFrom, final double acrossTo,
            final int rgb, final boolean head, final int state, final double lift, final int tint) {
        final double start = wide ? (arm & 1) == 0 ? 3 : 13 : 12;
        final double length = wide ? 3 : 8, direction = wide && (arm & 1) == 0 ? -1 : 1;
        final double[][] points = new double[4][3];
        final double[] ts = {from, from, to, to}, us = {acrossFrom, acrossTo, acrossTo, acrossFrom};
        for (int vertex = 0; vertex < 4; vertex++) {
            points[vertex][axis] = (start + direction * length * ts[vertex]) / 16;
            points[vertex][normal] = (8 + sign * (width / 2 + lift)) / 16;
            points[vertex][transverse] = (8 + width * (us[vertex] - .5)) / 16;
        }
        emitQuad(output, sprite, points, normal, sign, rgb, tint, new double[] {0, 16, 16, 0},
                new double[] {head && VisualArrow.outward(state) ? 16 : 0, head && VisualArrow.outward(state) ? 16 : 0,
                        head && VisualArrow.outward(state) ? 0 : 16, head && VisualArrow.outward(state) ? 0 : 16});
    }

    private static void shoulder(final List<BakedQuad> output, final TextureAtlasSprite sprite, final int axis,
            final int arm, final double acrossFrom, final double acrossTo, final int state, final int color,
            final int rgb, final int tint, final boolean first, final boolean runtime) {
        final int mask = VisualArrow.channels(state), count = Integer.bitCount(mask);
        final int index = Integer.bitCount(mask & ((1 << color) - 1));
        final double bank = Math.min(1.25, .30 * count), span = bank / count, outer = 5.40 - index * span,
                     inner = outer - span + Math.min(.035, span * .12);
        if (first)
            ring(output, sprite, axis, arm, acrossFrom, acrossTo, 5.45, 5.40 - bank - .04,
                    runtime ? 0xffffff : 0x303030, runtime ? TINT_BASE + 18 : -1, .010);
        ring(output, sprite, axis, arm, acrossFrom, acrossTo, outer, inner, rgb, tint, .025);
    }
    private static void ring(final List<BakedQuad> out, final TextureAtlasSprite sprite, final int axis, final int arm,
            final double lo, final double hi, final double outer, final double inner, final int rgb, final int tint,
            final double lift) {
        shoulderRect(out, sprite, axis, arm, lo, hi, -outer, outer, -outer, -inner, rgb, tint, lift);
        shoulderRect(out, sprite, axis, arm, lo, hi, -outer, outer, inner, outer, rgb, tint, lift);
        shoulderRect(out, sprite, axis, arm, lo, hi, -outer, -inner, -inner, inner, rgb, tint, lift);
        shoulderRect(out, sprite, axis, arm, lo, hi, inner, outer, -inner, inner, rgb, tint, lift);
    }
    private static void shoulderRect(final List<BakedQuad> out, final TextureAtlasSprite sprite, final int axis,
            final int arm, final double lo, final double hi, double x0, double x1, final double y0, final double y1,
            final int rgb, final int tint, final double lift) {
        x0 = Math.max(x0, 11 * (lo - .5));
        x1 = Math.min(x1, 11 * (hi - .5));
        if (x0 >= x1 || y0 >= y1) return;
        final int sign = (arm & 1) == 0 ? 1 : -1;
        final int x = (axis + 1) % 3, y = (axis + 2) % 3;
        final double[][] points = new double[4][3];
        final double[] xs = {x0, x1, x1, x0}, ys = {y0, y0, y1, y1};
        for (int i = 0; i < 4; i++) {
            points[i][axis] = ((sign > 0 ? 3 : 13) + sign * lift) / 16;
            points[i][x] = (8 + xs[i]) / 16;
            points[i][y] = (8 + ys[i]) / 16;
        }
        emitQuad(out, sprite, points, axis, sign, rgb, tint, new double[] {0, 16, 16, 0}, new double[] {0, 0, 16, 16});
    }
    public static void emitQuad(final List<BakedQuad> output, final TextureAtlasSprite sprite, final double[][] points,
            final int normal, final int sign, final int rgb, final int tint, final double[] u, final double[] v) {
        final double cross = (points[1][(normal + 1) % 3] - points[0][(normal + 1) % 3])
                        * (points[2][(normal + 2) % 3] - points[0][(normal + 2) % 3])
                - (points[1][(normal + 2) % 3] - points[0][(normal + 2) % 3])
                        * (points[2][(normal + 1) % 3] - points[0][(normal + 1) % 3]);
        final boolean reverse = cross * sign < 0;
        final int[] vertices = new int[32];
        final int abgr = 0xff000000 | (rgb & 255) << 16 | rgb & 0xff00 | rgb >>> 16 & 255;
        for (int vertex = 0; vertex < 4; vertex++) {
            final int source = reverse ? 3 - vertex : vertex, offset = vertex * 8;
            for (int coordinate = 0; coordinate < 3; coordinate++)
                vertices[offset + coordinate] = Float.floatToRawIntBits((float) points[source][coordinate]);
            vertices[offset + 3] = abgr;
            vertices[offset + 4] = Float.floatToRawIntBits(sprite.getU(u[source]));
            vertices[offset + 5] = Float.floatToRawIntBits(sprite.getV(v[source]));
            vertices[offset + 7] = (sign * 127 & 255) << (normal * 8);
        }
        output.add(new BakedQuad(vertices, tint,
                Direction.fromDelta(normal == 0 ? sign : 0, normal == 1 ? sign : 0, normal == 2 ? sign : 0), sprite,
                false));
    }
}
