package me.lilyorb.pipeme.core.transport;

public interface PipeRate {
    int ordinal();
    default String id() {
        return Integer.toString(ordinal());
    }
    boolean infinite();
    PipeRate enabled(boolean infinityEnabled);
    int interval(ResourceKind kind);
    long amount(ResourceKind kind);
}
