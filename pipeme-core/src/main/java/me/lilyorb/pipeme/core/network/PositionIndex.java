package me.lilyorb.pipeme.core.network;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

final class PositionIndex {
    private final Long2IntOpenHashMap[] shards = new Long2IntOpenHashMap[256];
    private int size;

    private int shard(final long position) {
        return (int) HashCommon.mix(position) & 255;
    }
    public int size() {
        return this.size;
    }
    public boolean containsKey(final long position) {
        return this.get(position) >= 0;
    }
    public int get(final long position) {
        final Long2IntOpenHashMap shard = this.shards[this.shard(position)];
        return shard == null ? -1 : shard.get(position);
    }
    public void put(final long position, final int value) {
        final int slot = this.shard(position);
        Long2IntOpenHashMap shard = this.shards[slot];
        if (shard == null) {
            shard = new Long2IntOpenHashMap();
            shard.defaultReturnValue(-1);
            this.shards[slot] = shard;
        }
        if (shard.put(position, value) < 0) this.size++;
    }
    public int remove(final long position) {
        final Long2IntOpenHashMap shard = this.shards[this.shard(position)];
        if (shard == null) return -1;
        final int value = shard.remove(position);
        if (value >= 0) this.size--;
        return value;
    }
    public long estimatedBytes() {
        long bytes = (long) this.shards.length * 4;
        for (final Long2IntOpenHashMap shard : this.shards) {
            if (shard == null) continue;
            final long capacity =
                    Math.max(2, Long.highestOneBit(Math.max(1, (long) Math.ceil(shard.size() / 0.75) - 1)) << 1);
            bytes += (capacity + 1) * 12;
        }
        return bytes;
    }
}
