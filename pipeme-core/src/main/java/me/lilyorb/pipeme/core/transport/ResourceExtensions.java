package me.lilyorb.pipeme.core.transport;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.BooleanSupplier;

public final class ResourceExtensions {
    public record Entry(ResourceKind kind, ResourceAdapter adapter, BooleanSupplier available, long baseRate) {}
    private static final Entry[] ENTRIES = new Entry[8];
    private ResourceExtensions() {
    }
    public static synchronized void register(
            ResourceKind kind, ResourceAdapter adapter, BooleanSupplier available, long baseRate) {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(adapter);
        Objects.requireNonNull(available);
        int index = kind.ordinal();
        if (index < 4 || index >= ENTRIES.length || ENTRIES[index] != null || baseRate <= 0)
            throw new IllegalArgumentException("Invalid extension resource: " + kind.id());
        ENTRIES[index] = new Entry(kind, adapter, available, baseRate);
    }
    public static synchronized Entry get(int ordinal) {
        return ordinal >= 4 && ordinal < ENTRIES.length ? ENTRIES[ordinal] : null;
    }
    public static synchronized ResourceKind[] append(ResourceKind[] base) {
        int end = base.length;
        while (end < ENTRIES.length && ENTRIES[end] != null)
            end++;
        ResourceKind[] result = Arrays.copyOf(base, end, ResourceKind[].class);
        for (int i = base.length; i < end; i++)
            result[i] = ENTRIES[i].kind();
        return result;
    }
    public static boolean available(int ordinal) {
        Entry e = get(ordinal);
        return e != null && e.available().getAsBoolean();
    }
    public static long amount(ResourceKind kind, int tier) {
        Entry e = get(kind.ordinal());
        return e == null ? 0 : Math.multiplyExact(e.baseRate(), 1L << (tier * 2));
    }
}
