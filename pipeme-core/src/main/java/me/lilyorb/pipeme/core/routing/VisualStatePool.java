package me.lilyorb.pipeme.core.routing;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import java.util.Arrays;

public final class VisualStatePool {
    private final Int2ObjectLinkedOpenHashMap<int[]> states = new Int2ObjectLinkedOpenHashMap<>();
    private int integers;
    public synchronized int[] intern(final int[] source, final int length) {
        if (length == 0) return VisualRouteSolver.EMPTY;
        int key = 1;
        for (int i = 0; i < length; i++)
            key = 31 * key + source[i];
        for (int probe = 0; probe < 4; probe++, key = key * 31 + 17) {
            final int[] existing = this.states.getAndMoveToLast(key);
            if (existing != null) {
                if (Arrays.equals(existing, 0, existing.length, source, 0, length)) return existing;
                continue;
            }
            final int[] copy = Arrays.copyOf(source, length);
            if (length > 131072) return copy;
            while (!this.states.isEmpty() && (this.states.size() >= 4096 || this.integers + length > 131072))
                this.integers -= this.states.removeFirst().length;
            this.states.putAndMoveToLast(key, copy);
            this.integers += length;
            return copy;
        }
        return Arrays.copyOf(source, length);
    }
    public synchronized void clear() {
        this.states.clear();
        this.integers = 0;
    }
    public synchronized int size() {
        return this.states.size();
    }
}
