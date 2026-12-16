package me.lilyorb.pipeme.core.client;

import java.util.Arrays;
import me.lilyorb.pipeme.core.block.BasePipeBlock;
import me.lilyorb.pipeme.core.routing.ArrowLayout;
import me.lilyorb.pipeme.core.routing.VisualArrow;
import net.minecraft.world.level.block.state.BlockState;

public final class PipeVisualState {
    private static final Object HEAD_LOCK = new Object();
    private static final int[][] HEADS = new int[4096][];
    private PipeVisualState() {
    }
    public static int[] visible(final BlockState state, final int[] cached) {
        final int[] arrows = display(state, cached);
        if (BasePipeBlock.functional(state)) return arrows;
        int[] visible = arrows;
        for (int i = 0; i < arrows.length; i++) {
            if (VisualArrow.channels(arrows[i]) == 0) continue;
            if (visible == arrows) visible = arrows.clone();
            visible[i] = arrows[i] & ~0xffff;
        }
        return visible;
    }
    public static int[] display(final BlockState state, final int[] cached) {
        int providers = 0, destinations = 0, present = 0;
        for (int face = 0; face < 6; face++) {
            final BasePipeBlock.Connection connection = state.getValue(BasePipeBlock.FACES[face]);
            if (connection == BasePipeBlock.Connection.PROVIDER) providers |= 1 << face;
            if (connection == BasePipeBlock.Connection.DESTINATION) destinations |= 1 << face;
        }
        for (final int arrow : cached)
            if (VisualArrow.head(arrow)) present |= 1 << VisualArrow.arm(arrow);
        final int missing = (providers | destinations) & ~present;
        if (missing == 0) return cached;
        final int key = (providers & missing) | (destinations & missing) << 6;
        final int[] fallback;
        synchronized (HEAD_LOCK) {
            if (HEADS[key] == null) HEADS[key] = ArrowLayout.heads(providers & missing, destinations & missing);
            fallback = HEADS[key];
        }
        if (cached.length == 0) return fallback;
        final int[] combined = Arrays.copyOf(cached, cached.length + fallback.length);
        System.arraycopy(fallback, 0, combined, cached.length, fallback.length);
        return combined;
    }
}
