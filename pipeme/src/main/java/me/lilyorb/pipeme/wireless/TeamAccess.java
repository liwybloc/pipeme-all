package me.lilyorb.pipeme.wireless;

import me.lilyorb.pipeme.integration.FTBTeamAccess;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;
import java.util.UUID;

public final class TeamAccess {
    private TeamAccess() { }
    public static boolean installed() { return ModList.get().isLoaded("ftbteams"); }
    public static ChannelKey.Scope privateScope(final ServerPlayer player) {
        if (!installed()) return new ChannelKey.Scope(ChannelKey.Kind.PLAYER, player.getUUID());
        final UUID team = FTBTeamAccess.team(player);
        if (team == null) throw new IllegalStateException("Your FTB team is not available yet");
        return new ChannelKey.Scope(ChannelKey.Kind.TEAM, team);
    }
    public static boolean member(final ChannelKey.Scope scope, final ServerPlayer player) {
        return switch (scope.kind()) {
            case PUBLIC -> true;
            case PLAYER -> scope.id().equals(player.getUUID());
            case TEAM -> installed() && FTBTeamAccess.member(scope.id(), player);
        };
    }
    public static boolean active(final ChannelKey.Scope scope) {
        return scope.kind() != ChannelKey.Kind.TEAM || installed() && FTBTeamAccess.exists(scope.id());
    }
    public static String teamName(final UUID id) {
        final String name = installed() ? FTBTeamAccess.name(id) : "Unavailable team";
        return name.substring(0, Math.min(80, name.length()));
    }
    public static void register() { if (installed()) FTBTeamAccess.register(); }
}
