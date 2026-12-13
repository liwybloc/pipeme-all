package me.lilyorb.pipeme.integration;

import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import me.lilyorb.pipeme.core.wireless.WirelessFabric;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;

import java.awt.*;
import java.util.UUID;

public final class FTBTeamAccess {
    private FTBTeamAccess() {
    }
    public static UUID team(final ServerPlayer player) {
        if (!FTBTeamsAPI.api().isManagerLoaded()) return null;
        return FTBTeamsAPI.api().getManager().getTeamForPlayer(player).filter(team -> team.isValid()
                && team.getRankForPlayer(player.getUUID()).isMemberOrBetter()).map(Team::getTeamId).orElse(null);
    }
    public static boolean member(final UUID id, final ServerPlayer player) {
        return FTBTeamsAPI.api().isManagerLoaded() && FTBTeamsAPI.api().getManager().getTeamByID(id)
                .filter(team -> team.isValid() && team.getRankForPlayer(player.getUUID()).isMemberOrBetter()).isPresent();
    }
    public static boolean exists(final UUID id) {
        return FTBTeamsAPI.api().isManagerLoaded() && FTBTeamsAPI.api().getManager().getTeamByID(id).filter(Team::isValid).isPresent();
    }
    public static String name(final UUID id) {
        if (!FTBTeamsAPI.api().isManagerLoaded()) return id.toString().substring(0,8);
        return FTBTeamsAPI.api().getManager().getTeamByID(id).map(Team::getName).map(Component::toString).orElse("Unavailable team");
    }
    public static void register() {
        TeamEvent.DELETED.register(event -> {
            if (FTBTeamsAPI.api().isManagerLoaded()) WirelessFabric.invalidate(FTBTeamsAPI.api().getManager().getServer());
        });
    }
}
