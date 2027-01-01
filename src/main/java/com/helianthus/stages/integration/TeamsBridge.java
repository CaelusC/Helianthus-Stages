package com.helianthus.stages.integration;

import com.helianthus.core.bridge.TeamBridge;
import com.helianthus.core.bridge.TeamMatcher;
import com.helianthus.stages.config.HouseConfig;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The only place that talks to FTB Teams. Maps a player's team short name to a house from houses.json.
 */
public final class TeamsBridge implements TeamBridge<ServerPlayer>
{
    public static final String MOD_ID = "ftbteams";

    private final Backend backend;
    private final Supplier<List<HouseConfig>> houses;

    public TeamsBridge(Backend backend, Supplier<List<HouseConfig>> houses)
    {
        this.backend = backend;
        this.houses = houses;
    }

    public static TeamsBridge create(Supplier<List<HouseConfig>> houses)
    {
        return new TeamsBridge(ModList.get().isLoaded(MOD_ID) ? new FtbTeamsBackend() : null, houses);
    }

    @Override
    public boolean isAvailable()
    {
        return backend != null;
    }

    @Override
    public Optional<String> getTeamShortName(ServerPlayer player)
    {
        return backend == null ? Optional.empty() : backend.teamShortName(player);
    }

    public Optional<HouseConfig> getHouse(ServerPlayer player)
    {
        return getTeamShortName(player).flatMap(this::getHouseForTeam);
    }

    public Optional<HouseConfig> getHouseForTeam(String teamShortName)
    {
        return TeamMatcher.find(houses.get(), HouseConfig::team, teamShortName);
    }

    public interface Backend
    {
        Optional<String> teamShortName(ServerPlayer player);
    }

    // Loaded only when FTB Teams is present, so its classes are never resolved otherwise
    private static final class FtbTeamsBackend implements Backend
    {
        @Override
        public Optional<String> teamShortName(ServerPlayer player)
        {
            // Without a party this is the player's own team, named after them, so a player named like a house would pass as its member
            return FTBTeamsAPI.api().getManager().getTeamForPlayer(player).filter(Team::isPartyTeam).map(Team::getShortName);
        }
    }
}
