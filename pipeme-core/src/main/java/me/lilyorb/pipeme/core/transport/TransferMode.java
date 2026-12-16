package me.lilyorb.pipeme.core.transport;

public enum TransferMode {
    ROUND_ROBIN,
    NEAREST,
    FURTHEST,
    RANDOM;

    public TransferMode next() {
        return values()[(this.ordinal() + 1) % values().length];
    }
    public static TransferMode fromId(final int id) {
        return id >= 0 && id < values().length ? values()[id] : ROUND_ROBIN;
    }
}
