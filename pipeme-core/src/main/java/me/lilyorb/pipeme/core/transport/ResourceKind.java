package me.lilyorb.pipeme.core.transport;

public interface ResourceKind {
    int ordinal();
    default String id() {
        return toString().toLowerCase(java.util.Locale.ROOT);
    }
    default String label() {
        return id();
    }
    default String abbreviation() {
        return label().substring(0, 1).toUpperCase(java.util.Locale.ROOT);
    }
    default String icon() {
        return null;
    }
    default String wrenchKey() {
        return id();
    }
}
