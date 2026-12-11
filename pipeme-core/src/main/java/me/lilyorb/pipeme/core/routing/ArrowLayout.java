package me.lilyorb.pipeme.core.routing;


public final class ArrowLayout {
    public interface Surface {
        void rectangle(int arrow, int color, double from, double to, double acrossFrom, double acrossTo, boolean arrowhead);
    }
    private ArrowLayout() { }
    private static int compare(final int first, final int second) {
        int order = Integer.compare(VisualArrow.direction(first),VisualArrow.direction(second));
        if (order == 0) order = Integer.compare(VisualArrow.channels(first),VisualArrow.channels(second));
        if (order == 0) order = Boolean.compare(VisualArrow.insertion(first),VisualArrow.insertion(second));
        if (order == 0) order = Integer.compare(first,second);
        return order;
    }
    public static int[] heads(final int providers, final int destinations) {
        final int[] result = new int[Integer.bitCount(providers & 63) + Integer.bitCount(destinations & 63)]; int index = 0;
        for (int face = 0; face < 6; face++) {
            if ((providers & 1 << face) != 0) result[index++] = VisualArrow.pack(face,false,false,0,0,face,true);
            if ((destinations & 1 << face) != 0) result[index++] = VisualArrow.pack(face,true,true,0,0,face,true);
        }
        return result;
    }
    public static int[] connections(final int[] states) {
        final int[] result = new int[states.length]; int count = 0;
        for (final int state : states) if (VisualArrow.head(state) || (VisualArrow.arm(state) & 1) != 0) result[count++] = state;
        return java.util.Arrays.copyOf(result,count);
    }
    /** Compact a borrowed visual-only array. Never use these projected masks for transfer policy. */
    public static int mergeInPlace(final int[] states, final int count) {
        final int geometry = 0x203f0000; // arm, outward, insertion, enabled, head
        final int union = 0x03c0ffff; // resource bits and channel bits
        int used = 0;
        for (int i = 0; i < count; i++) {
            final int arrow = states[i];
            int j = 0;
            while (j < used && (states[j] & geometry) != (arrow & geometry)) j++;
            if (j == used) states[used++] = VisualArrow.head(arrow) ? arrow : arrow & ~(7 << 26);
            else states[j] |= arrow & union;
        }
        return used;
    }
    public static void emit(final int[] states, final Surface surface) {
        final int[] sorted = states.clone();
        final int size = mergeInPlace(sorted,sorted.length);
        for (int i = 1; i < size; i++) {
            final int value = sorted[i]; int cursor = i;
            while (cursor > 0 && compare(value,sorted[cursor - 1]) < 0) { sorted[cursor] = sorted[cursor - 1]; cursor--; }
            sorted[cursor] = value;
        }
        final int[] counts = new int[12], cursors = new int[12];
        for (int i = 0; i < size; i++) { final int arrow = sorted[i]; counts[VisualArrow.arm(arrow) + (VisualArrow.head(arrow) ? 6 : 0)]++; }
        for (int i = 0; i < size; i++) {
            final int arrow = sorted[i];
            final int key = VisualArrow.arm(arrow) + (VisualArrow.head(arrow) ? 6 : 0), count = counts[key], index = cursors[key]++;
            final boolean machine = VisualArrow.head(arrow);
            // Two shaft arrows occupy consecutive longitudinal slots, not overlapping
            // transverse lanes. Four (or more) retain two half-width lanes per row.
            final int lanes = machine ? Math.min(count,2) : count <= 2 ? 1 : 2;
            final int rows = (count + lanes - 1) / lanes, row = index / lanes, lane = index % lanes;
            final double acrossFrom = lane / (double) lanes, acrossTo = (lane + 1.0) / lanes;
            // Stagger the two arrowheads transversely, but let their separate
            // longitudinal collar regions cover the entire shaft circumference.
            final double arrowLo = !machine && count == 2 ? index * .5 : acrossFrom;
            final double arrowHi = !machine && count == 2 ? (index + 1) * .5 : acrossTo;
            final int mask = VisualArrow.channels(arrow), colors = Integer.bitCount(mask);
            // A single stripe is about one quarter of the v1 allocation (.38).
            // Additional colors grow the collar bank until it reaches its cap.
            final double collarSpan = machine ? .175 : Math.min(.52,.095 * colors);
            final double collarStart = .985 - collarSpan;
            final double arrowEnd = machine || colors == 0 ? .985 : collarStart - .035;
            final double arrowStart = machine || count == 2 ? .015 : Math.max(.015,arrowEnd - .55);
            final double from = (row + arrowStart) / rows, to = (row + arrowEnd) / rows, reflection = (2 * row + 1.0) / rows;
            if (VisualArrow.outward(arrow)) surface.rectangle(arrow,-1,from,to,arrowLo,arrowHi,true);
            else surface.rectangle(arrow,-1,reflection - to,reflection - from,arrowLo,arrowHi,true);
            int colorIndex = 0;
            for (int bits = mask; bits != 0; bits &= bits - 1) {
                final int color = Integer.numberOfTrailingZeros(bits);
                final double start = (row + collarStart + collarSpan * colorIndex / colors) / rows;
                final double end = (row + collarStart + collarSpan * (colorIndex + 1) / colors) / rows;
                if (VisualArrow.outward(arrow)) surface.rectangle(arrow,color,start,end,acrossFrom,acrossTo,false);
                else surface.rectangle(arrow,color,reflection - end,reflection - start,acrossFrom,acrossTo,false);
                colorIndex++;
            }

        }
    }
}
