package com.helianthus.stages.integration;

import com.helianthus.core.bridge.TeamBridge;
import com.helianthus.core.bridge.TeamMatcher;
import com.helianthus.core.bridge.TeamMatcher.Party;
import com.helianthus.core.bridge.TeamMatcher.Resolution;
import com.helianthus.stages.config.HouseConfig;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The only place that talks to FTB Teams. Maps a player's party to a house from houses.json.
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
        return party(player).map(Party::shortName);
    }

    public Optional<HouseConfig> getHouse(ServerPlayer player)
    {
        return Optional.ofNullable(resolve(player).match());
    }

    // Which house the player belongs to, or why none
    public Resolution<HouseConfig> resolve(ServerPlayer player)
    {
        return TeamMatcher.resolve(houses.get(), HouseConfig::team, HouseConfig::pin, party(player).orElse(null),
                backend == null ? List.of() : backend.parties());
    }

    private Optional<Party> party(ServerPlayer player)
    {
        return backend == null ? Optional.empty() : backend.party(player);
    }

    public interface Backend
    {
        Optional<Party> party(ServerPlayer player);

        // Every party on the server, also those with nobody online
        default List<Party> parties()
        {
            return List.of();
        }
    }

    // Loaded only when FTB Teams is present, so its classes are never resolved otherwise
    private static final class FtbTeamsBackend implements Backend
    {
        @Override
        public Optional<Party> party(ServerPlayer player)
        {
            // Without a party this is the player's own team, named after them, so a player named like a house would pass as its member
            return FTBTeamsAPI.api().getManager().getTeamForPlayer(player).filter(Team::isPartyTeam).map(FtbTeamsBackend::toParty);
        }

        @Override
        public List<Party> parties()
        {
            return FTBTeamsAPI.api().getManager().getTeams().stream().filter(Team::isPartyTeam).map(FtbTeamsBackend::toParty).toList();
        }

        private static Party toParty(Team team)
        {
            return new Party(team.getId().toString(), team.getShortName());
        }
    }
}
