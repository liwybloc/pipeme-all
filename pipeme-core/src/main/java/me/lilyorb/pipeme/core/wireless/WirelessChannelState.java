package me.lilyorb.pipeme.core.wireless;

import java.util.UUID;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

public final class WirelessChannelState {
    private UUID owner;
    private ChannelKey.Scope ownerScope;
    private ChannelKey.Scope scope = ChannelKey.Scope.publicScope();
    private String key = "";
    private final Runnable changed;
    public WirelessChannelState(final Runnable changed) {
        this.changed = java.util.Objects.requireNonNull(changed);
    }
    public boolean routeActive() {
        return !this.key.isEmpty() && TeamAccess.active(this.scope);
    }
    public String key() {
        return this.key;
    }
    public ChannelKey.Scope scope() {
        return this.scope;
    }
    public ChannelKey channel(final ResourceKind type) {
        return new ChannelKey(type, this.scope, this.key);
    }
    public void claim(final ServerPlayer player) {
        if (this.owner != null) return;
        final ChannelKey.Scope selected = TeamAccess.privateScope(player);
        this.owner = player.getUUID();
        this.ownerScope = selected;
        this.scope = this.ownerScope;
        this.changed.run();
    }
    public boolean canManage(final ServerPlayer player) {
        if (player.hasPermissions(2)) return true;
        if (this.scope.kind() != ChannelKey.Kind.PUBLIC) {
            if (this.scope.kind() == ChannelKey.Kind.TEAM && !TeamAccess.installed())
                return this.owner != null && this.owner.equals(player.getUUID());
            return TeamAccess.member(this.scope, player);
        }
        return this.owner == null || this.owner.equals(player.getUUID())
                || this.ownerScope != null && TeamAccess.member(this.ownerScope, player);
    }
    public void configure(final ServerPlayer player, final String key, final boolean privateChannel) {
        if (!this.canManage(player))
            throw new IllegalStateException("Only this pipe's owner or private-channel members may configure it");
        final String normalized = ChannelKey.normalize(key);
        final ChannelKey.Scope selected =
                privateChannel ? TeamAccess.privateScope(player) : ChannelKey.Scope.publicScope();
        if (this.owner == null) this.claim(player);
        this.key = normalized;
        this.scope = selected;
        if (privateChannel) this.ownerScope = selected;
        this.changed.run();
    }
    public void load(final CompoundTag tag) {
        this.owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        this.ownerScope = readScope(tag.getCompound("ownerScope"));
        this.scope = readScope(tag.getCompound("scope"));
        if (this.scope == null)
            this.scope = new ChannelKey.Scope(ChannelKey.Kind.PLAYER, this.owner == null ? new UUID(0, 0) : this.owner);
        try {
            this.key = ChannelKey.normalize(tag.getString("key"));
        } catch (final IllegalArgumentException invalid) {
            this.key = "";
        }
    }
    public void save(final CompoundTag tag) {
        if (this.owner != null) tag.putUUID("owner", this.owner);
        if (this.ownerScope != null) tag.put("ownerScope", writeScope(this.ownerScope));
        tag.put("scope", writeScope(this.scope));
        tag.putString("key", this.key);
    }
    private static CompoundTag writeScope(final ChannelKey.Scope scope) {
        final CompoundTag tag = new CompoundTag();
        tag.putString("kind", scope.kind().name());
        if (scope.id() != null) tag.putUUID("id", scope.id());
        return tag;
    }
    private static ChannelKey.Scope readScope(final CompoundTag tag) {
        try {
            return new ChannelKey.Scope(
                    ChannelKey.Kind.valueOf(tag.getString("kind")), tag.hasUUID("id") ? tag.getUUID("id") : null);
        } catch (final IllegalArgumentException invalid) {
            return null;
        }
    }
    public String scopeLabel() {
        return switch (this.scope.kind()) {
            case PUBLIC -> "Global public channel";
            case TEAM -> "Private FTB team: " + TeamAccess.teamName(this.scope.id());
            case PLAYER -> "Private player: " + this.scope.id().toString().substring(0, 8);
        };
    }
}
