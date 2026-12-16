package me.lilyorb.pipeme.core.routing;

import java.util.Arrays;

public final class PrimitivePages {
    private PrimitivePages() {
    }
    public static final class Ints {
        private int[][] pages = new int[8][];
        private int size;
        public int size() {
            return this.size;
        }
        public int get(final int index) {
            return index >>> 10 >= this.pages.length || this.pages[index >>> 10] == null
                    ? 0
                    : this.pages[index >>> 10][index & 1023];
        }
        public void set(final int index, final int value) {
            final int page = index >>> 10;
            if (page >= this.pages.length)
                this.pages = Arrays.copyOf(this.pages, Math.max(page + 1, this.pages.length * 2));
            if (this.pages[page] == null) {
                if (value == 0) return;
                this.pages[page] = new int[1024];
            }
            this.pages[page][index & 1023] = value;
            this.size = Math.max(this.size, index + 1);
        }
        public int add(final int value) {
            final int index = this.size++;
            this.set(index, value);
            return index;
        }
        public int pageCount() {
            return this.pages.length;
        }
        public void clearPage(final int page) {
            if (this.pages[page] != null) Arrays.fill(this.pages[page], 0);
        }
        public long bytes() {
            long result = this.pages.length * 8L;
            for (final int[] page : this.pages)
                if (page != null) result += 4112;
            return result;
        }
    }
    public static final class Longs {
        private long[][] pages = new long[8][];
        private int size;
        public int size() {
            return this.size;
        }
        public long get(final int index) {
            return index >>> 10 >= this.pages.length || this.pages[index >>> 10] == null
                    ? 0
                    : this.pages[index >>> 10][index & 1023];
        }
        public void set(final int index, final long value) {
            final int page = index >>> 10;
            if (page >= this.pages.length)
                this.pages = Arrays.copyOf(this.pages, Math.max(page + 1, this.pages.length * 2));
            if (this.pages[page] == null) {
                if (value == 0) return;
                this.pages[page] = new long[1024];
            }
            this.pages[page][index & 1023] = value;
            this.size = Math.max(this.size, index + 1);
        }
        public int add(final long value) {
            final int index = this.size++;
            this.set(index, value);
            return index;
        }
        public long bytes() {
            long result = this.pages.length * 8L;
            for (final long[] page : this.pages)
                if (page != null) result += 8208;
            return result;
        }
    }
}
