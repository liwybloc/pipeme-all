package me.lilyorb.pipeme.core.wireless;

import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

public final class TeamAccess {
    public interface Teams {
        UUID team(ServerPlayer player);
        boolean member(UUID team, ServerPlayer player);
        boolean exists(UUID team);
        String name(UUID team);
        void register();
    }
    private static Teams teams;
    private TeamAccess() {
    }
    public static void configure(final Teams provider) {
        if (teams != null) throw new IllegalStateException("Team access already configured");
        teams = java.util.Objects.requireNonNull(provider);
    }
    public static boolean installed() {
        return teams != null;
    }
    public static ChannelKey.Scope privateScope(final ServerPlayer player) {
        if (!installed()) return new ChannelKey.Scope(ChannelKey.Kind.PLAYER, player.getUUID());
        final UUID team = teams.team(player);
        if (team == null) throw new IllegalStateException("Your FTB team is not available yet");
        return new ChannelKey.Scope(ChannelKey.Kind.TEAM, team);
    }
    public static boolean member(final ChannelKey.Scope scope, final ServerPlayer player) {
        return switch (scope.kind()) {
            case PUBLIC -> true;
            case PLAYER -> scope.id().equals(player.getUUID());
            case TEAM -> installed() && teams.member(scope.id(), player);
        };
    }
    public static boolean active(final ChannelKey.Scope scope) {
        return scope.kind() != ChannelKey.Kind.TEAM || installed() && teams.exists(scope.id());
    }
    public static String teamName(final UUID id) {
        final String name = installed() ? teams.name(id) : "Unavailable team";
        return name.substring(0, Math.min(80, name.length()));
    }
    public static void register() {
        if (installed()) teams.register();
    }
}
