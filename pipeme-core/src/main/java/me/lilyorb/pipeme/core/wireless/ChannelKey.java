package me.lilyorb.pipeme.core.wireless;

import java.util.UUID;
import me.lilyorb.pipeme.core.transport.ResourceKind;

public record ChannelKey(ResourceKind type, Scope scope, String key) {
    public enum Kind { PUBLIC, PLAYER, TEAM }
    public record Scope(Kind kind, UUID id) {
        public Scope {
            if (kind == null || (kind == Kind.PUBLIC) != (id == null))
                throw new IllegalArgumentException("Invalid channel scope");
        }
        public static Scope publicScope() {
            return new Scope(Kind.PUBLIC, null);
        }
    }
    public ChannelKey {
        if (type == null || scope == null) throw new IllegalArgumentException();
        key = normalize(key);
    }
    public static String normalize(final String value) {
        if (value == null || value.length() > 64)
            throw new IllegalArgumentException("Channel keys may contain at most 64 characters");
        for (int i = 0; i < value.length(); i++)
            if (Character.isISOControl(value.charAt(i)))
                throw new IllegalArgumentException("Channel keys cannot contain control characters");
        return value.strip();
    }
}
