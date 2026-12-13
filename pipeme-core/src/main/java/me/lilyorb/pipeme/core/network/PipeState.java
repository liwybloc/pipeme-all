package me.lilyorb.pipeme.core.network;

public final class PipeState {
    public static final int AUTO = 0;
    public static final int PROVIDER = 1;
    public static final int DISCONNECTED = 2;
    public static final int BOTH = 3;
    public static final int NON_FUNCTIONAL = 1 << 30;

    public static boolean extracts(final int mode) {
        return mode == PROVIDER || mode == BOTH;
    }
    public static boolean inserts(final int mode) {
        return mode == AUTO || mode == BOTH;
    }

    private PipeState() {
    }

    public static int mode(final int state, final int face) {
        return (state >>> (18 + face * 2)) & 3;
    }

    public static int configure(final int state, final int face, final int mode) {
        if (face < 0 || face >= 6 || mode < 0 || mode > 3) throw new IllegalArgumentException();
        final int shift = 18 + face * 2;
        return (state & ~(3 << shift)) | (mode << shift);
    }
}
