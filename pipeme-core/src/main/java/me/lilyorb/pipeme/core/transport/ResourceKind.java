package me.lilyorb.pipeme.core.transport;

/** Stable lane identity supplied by a pipe implementation. Ordinals are part of its save format. */
public interface ResourceKind {
    int ordinal();
}
