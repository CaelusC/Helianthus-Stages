package com.helianthus.stages.integration;

import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.function.Consumer;

// Only loaded when FTB Teams is present. Joining, leaving, switching and being kicked all count as a team change
public final class FtbTeamsEvents
{
    private FtbTeamsEvents()
    {
    }

    public static void register(HouseTagSync sync)
    {
        TeamEvent.PLAYER_CHANGED.register(event -> onServer(server -> sync.queue(server, event.getPlayerId(), "team_changed")));
        TeamEvent.PLAYER_LOGGED_IN.register(event -> onServer(server -> sync.queue(server, event.getPlayer().getUUID(), "login")));
        // A new name or a deleted party can end or cause a name collision for everyone else
        TeamEvent.PROPERTIES_CHANGED.register(event -> partyChanged(sync, event.getTeam(), "party_changed"));
        TeamEvent.DELETED.register(event -> partyChanged(sync, event.getTeam(), "party_deleted"));
    }

    private static void partyChanged(HouseTagSync sync, Team team, String cause)
    {
        if (team.isPartyTeam())
            onServer(server -> sync.queueAll(server, cause));
    }

    private static void onServer(Consumer<MinecraftServer> action)
    {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null)
            action.accept(server);
    }
}
