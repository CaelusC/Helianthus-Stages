package com.helianthus.stages.integration;

import com.helianthus.core.bridge.TeamMatcher;
import com.helianthus.core.bridge.TeamMatcher.Outcome;
import com.helianthus.core.bridge.TeamMatcher.Party;
import com.helianthus.core.bridge.TeamMatcher.Resolution;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.HouseConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Keeps the vanilla tags house_&lt;team&gt;_member, which open the house chapters in FTB Quests, equal to FTB Teams membership.
 * Without FTB Teams nothing is touched, so tags set by hand stay.
 */
public final class HouseTagSync
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern HOUSE_TAG = Pattern.compile("house_.+_member");

    private static HouseTagSync shared;

    public enum Reason
    {
        ADDED, REMOVED, UNCHANGED, UNMAPPED_TEAM, COLLISION_SKIPPED, MISSING_PLAYER, SYNC_ERROR;

        @Override
        public String toString()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    // tag is null when the reason is not about a single tag
    public record Change(Reason reason, String tag)
    {
    }

    private final TeamsBridge teams;

    public HouseTagSync(TeamsBridge teams)
    {
        this.teams = teams;
    }

    public static HouseTagSync shared()
    {
        if (shared == null)
            shared = new HouseTagSync(TeamsBridge.create(ConfigManager::getHouses));
        return shared;
    }

    // Runs after the current event, when FTB Teams has finished its own change
    public void queue(MinecraftServer server, UUID player, String cause)
    {
        server.tell(new TickTask(server.getTickCount(), () -> sync(server, player, cause)));
    }

    public void queueAll(MinecraftServer server, String cause)
    {
        server.tell(new TickTask(server.getTickCount(), () -> syncAll(server, cause)));
    }

    public void syncAll(MinecraftServer server, String cause)
    {
        if (teams.isAvailable())
            List.copyOf(server.getPlayerList().getPlayers()).forEach(player -> sync(player, cause));
    }

    // Tags live on the player entity, so an offline player is corrected at the next login
    public List<Change> sync(MinecraftServer server, UUID id, String cause)
    {
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player != null)
            return sync(player, cause);
        LOGGER.info("House tag sync: reason={} cause={} uuid={}", Reason.MISSING_PLAYER, cause, id);
        return List.of(new Change(Reason.MISSING_PLAYER, null));
    }

    public List<Change> sync(ServerPlayer player, String cause)
    {
        if (!teams.isAvailable())
            return List.of();
        try
        {
            // The active houses are then a fallback, and would take the tags of the real ones away
            if (ConfigManager.isHousesFileBroken())
                throw new IllegalStateException(ConfigManager.HOUSES_FILE + " has errors, tags are left alone");
            Resolution<HouseConfig> own = teams.resolve(player);
            List<Change> changes = plan(player.getTags(), own);
            for (Change change : changes)
            {
                if (change.reason() == Reason.ADDED && !player.addTag(change.tag()))
                    throw new IllegalStateException("could not add " + change.tag() + ", the player has too many tags");
                if (change.reason() == Reason.REMOVED)
                    player.removeTag(change.tag());
                log(change, cause, player, own);
            }
            return changes;
        }
        catch (RuntimeException e)
        {
            LOGGER.error("House tag sync: reason={} cause={} player={} uuid={}", Reason.SYNC_ERROR, cause,
                    player.getGameProfile().getName(), player.getUUID(), e);
            return List.of(new Change(Reason.SYNC_ERROR, null));
        }
    }

    public static String tag(String team)
    {
        return "house_" + TeamMatcher.baseName(team) + "_member";
    }

    // What has to change for a player with these tags. Removals come first
    static List<Change> plan(Collection<String> tags, Resolution<HouseConfig> own)
    {
        String wanted = own.match() == null ? null : tag(own.match().team());
        // Nobody can tell which party is real, so members keep the tag of that house and nobody new gets it
        String disputed = own.outcome() == Outcome.AMBIGUOUS_COLLISION ? tag(own.party().shortName()) : null;
        List<Change> changes = new ArrayList<>();
        for (String tag : tags.stream().filter(tag -> HOUSE_TAG.matcher(tag).matches()).sorted().toList())
            if (!tag.equals(wanted) && !tag.equalsIgnoreCase(disputed))
                changes.add(new Change(Reason.REMOVED, tag));
        if (disputed != null)
            changes.add(new Change(Reason.COLLISION_SKIPPED, disputed));
        else if (wanted != null)
            changes.add(new Change(tags.contains(wanted) ? Reason.UNCHANGED : Reason.ADDED, wanted));
        else
            changes.add(new Change(Reason.UNMAPPED_TEAM, null));
        return changes;
    }

    private static void log(Change change, String cause, ServerPlayer player, Resolution<HouseConfig> own)
    {
        Party party = own.party();
        LOGGER.info("House tag sync: reason={} cause={} player={} uuid={} tag={} party='{}' partyId={} sameName={}", change.reason(), cause,
                player.getGameProfile().getName(), player.getUUID(), change.tag(), party == null ? "none" : party.shortName(),
                party == null ? "none" : party.id(), own.sameName().stream().map(Party::id).toList());
    }
}
