package me.lilyorb.pipeme.core.network;

import java.util.Arrays;

public final class IntMembers {
    private int[][] pages;
    private int size;

    public int size() {
        return this.size;
    }
    public boolean isEmpty() {
        return this.size == 0;
    }
    public void clear() {
        this.size = 0;
    }
    public int getInt(final int index) {
        return this.pages[index >>> 10][index & 1023];
    }
    public void set(final int index, final int value) {
        this.pages[index >>> 10][index & 1023] = value;
    }

    public void ensureCapacity(final int capacity) {
        final int count = (capacity + 1023) >>> 10;
        if (this.pages == null)
            this.pages = new int[Math.max(1, count)][];
        else if (count > this.pages.length)
            this.pages = Arrays.copyOf(this.pages, Math.max(count, this.pages.length * 2));
    }
    public void add(final int value) {
        this.ensureCapacity(this.size + 1);
        final int page = this.size >>> 10;
        final int offset = this.size & 1023;
        if (this.pages[page] == null)
            this.pages[page] = new int[page == 0 ? 16 : 1024];
        else if (offset == this.pages[page].length)
            this.pages[page] = Arrays.copyOf(this.pages[page], Math.min(1024, offset * 2));
        this.pages[page][offset] = value;
        this.size++;
    }
    public int removeInt(final int index) {
        if (index != this.size - 1) throw new IllegalArgumentException("Use swap-and-pop for member removal");
        return this.getInt(--this.size);
    }
    public long allocatedBytes() {
        if (this.pages == null) return 0;
        long bytes = (long) this.pages.length * 4;
        for (final int[] page : this.pages)
            if (page != null) bytes += (long) page.length * 4;
        return bytes;
    }
}
