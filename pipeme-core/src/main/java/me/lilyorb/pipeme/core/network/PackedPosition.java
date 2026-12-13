package me.lilyorb.pipeme.core.network;

public final class PackedPosition {
    private static final int[] DX = {0, 0, 0, 0, -1, 1};
    private static final int[] DY = {-1, 1, 0, 0, 0, 0};
    private static final int[] DZ = {0, 0, -1, 1, 0, 0};

    private PackedPosition() {
    }

    public static long pack(final int x, final int y, final int z) {
        if (x < -33554432 || x > 33554431 || y < -2048 || y > 2047 || z < -33554432 || z > 33554431) {
            throw new IllegalArgumentException("Position outside packed coordinate bounds");
        }
        return ((long) x & 0x3ffffffL) << 38 | ((long) z & 0x3ffffffL) << 12 | (y & 4095L);
    }

    public static int x(final long pos) {
        return (int) (pos >> 38);
    }
    public static int y(final long pos) {
        return (int) (pos << 52 >> 52);
    }
    public static int z(final long pos) {
        return (int) (pos << 26 >> 38);
    }

    public static boolean canStep(final long pos, final int face) {
        final int x = x(pos) + DX[face];
        final int y = y(pos) + DY[face];
        final int z = z(pos) + DZ[face];
        return x >= -33554432 && x <= 33554431 && y >= -2048 && y <= 2047 && z >= -33554432 && z <= 33554431;
    }

    public static long step(final long pos, final int face) {
        return pack(x(pos) + DX[face], y(pos) + DY[face], z(pos) + DZ[face]);
    }
}
