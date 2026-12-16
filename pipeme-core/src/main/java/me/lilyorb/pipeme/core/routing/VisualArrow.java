package me.lilyorb.pipeme.core.routing;

public final class VisualArrow {
    public static final int ENABLED = 1 << 21;
    public static final int HEAD = 1 << 30;
    public static final int RESOURCE_SHIFT = 22;
    public static final int RESOURCE_BITS = 255 << RESOURCE_SHIFT;
    private VisualArrow() {
    }
    public static int pack(final int arm, final boolean outward, final boolean insertion, final int channels,
            final int resources, final int branch, final boolean head) {
        if (arm < 0 || arm > 5 || branch < 0 || branch > 7 || (channels & ~65535) != 0 || (resources & ~255) != 0)
            throw new IllegalArgumentException("Invalid arrow");
        return channels | arm << 16 | (outward ? 1 << 19 : 0) | (insertion ? 1 << 20 : 0) | ENABLED
                | resources << RESOURCE_SHIFT | (head ? HEAD : 0);
    }
    public static int channels(final int arrow) {
        return arrow & 65535;
    }
    public static int arm(final int arrow) {
        return arrow >>> 16 & 7;
    }
    public static boolean outward(final int arrow) {
        return (arrow & 1 << 19) != 0;
    }
    public static int direction(final int arrow) {
        return arm(arrow) ^ (outward(arrow) ? 0 : 1);
    }
    public static boolean insertion(final int arrow) {
        return (arrow & 1 << 20) != 0;
    }
    public static boolean head(final int arrow) {
        return (arrow & HEAD) != 0;
    }
    public static int resources(final int arrow) {
        return arrow >>> RESOURCE_SHIFT & 255;
    }
    public static int branch(final int arrow) {
        return head(arrow) ? arm(arrow) : 0;
    }
    public static boolean sameGeometry(
            final int[] first, final int firstCount, final int[] second, final int secondCount) {
        if (firstCount != secondCount) return false;
        final int visible = 0x7fffffff;
        boolean aligned = true;
        for (int i = 0; i < firstCount; i++)
            if ((first[i] & visible) != (second[i] & visible)) {
                aligned = false;
                break;
            }
        if (aligned) return true;
        for (int i = 0; i < firstCount; i++) {
            final int key = first[i] & visible;
            boolean seen = false;
            for (int j = 0; j < i; j++)
                if ((first[j] & visible) == key) {
                    seen = true;
                    break;
                }
            if (seen) continue;
            int a = 0, b = 0;
            for (int j = 0; j < firstCount; j++) {
                if ((first[j] & visible) == key) a++;
                if ((second[j] & visible) == key) b++;
            }
            if (a != b) return false;
        }
        return true;
    }
    public static boolean valid(final int arrow) {
        return (arrow & ENABLED) != 0 && arm(arrow) < 6 && (arrow & 0x80000000) == 0;
    }
}
