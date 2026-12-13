package me.lilyorb.pipeme.transport;

import me.lilyorb.pipeme.network.ResourceType;

public enum PipeTier implements me.lilyorb.pipeme.core.transport.PipeRate {
    NONE("", 1, 20),
    STONE("stone", 2, 15),
    COPPER("copper", 4, 10),
    IRON("iron", 8, 8),
    GOLD("gold", 16, 6),
    DIAMOND("diamond", 32, 4),
    NETHERITE("netherite", 64, 2),
    NETHER_STAR("nether_star", 256, 1),
    INFINITY("infinity", Long.MAX_VALUE, 1);

    private static final PipeTier[] TIERS = values();
    private final String id;
    private final long items;
    private final int interval;

    PipeTier(final String id, final long items, final int interval) {
        this.id = id;
        this.items = items;
        this.interval = interval;
    }
    public String id() {
        return this.id;
    }
    public int interval() {
        return this.interval;
    }
    public int interval(final me.lilyorb.pipeme.core.transport.ResourceKind kind) {
        return kind == ResourceType.ITEM ? this.interval : 1;
    }
    public boolean infinite() {
        return this == INFINITY;
    }
    public long amount(final me.lilyorb.pipeme.core.transport.ResourceKind kind) {
        if (this.infinite()) return Long.MAX_VALUE;
        if (!(kind instanceof ResourceType type)) return me.lilyorb.pipeme.core.transport.ResourceExtensions.amount(kind,this.ordinal());
        return switch (type) {
            case ITEM -> this.items;
            case FLUID -> 64L << (this.ordinal() * 2);
            case ENERGY -> 256L << (this.ordinal() * 2);
            case CHEMICAL -> 192L << (this.ordinal() * 3);
        };
    }
    public static PipeTier fromId(final int id) {
        return id >= 0 && id < TIERS.length ? TIERS[id] : NONE;
    }
    public PipeTier enabled(final boolean infinityEnabled) {
        return this == INFINITY && !infinityEnabled ? NETHER_STAR : this;
    }
}
