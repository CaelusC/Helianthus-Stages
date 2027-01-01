package com.helianthus.stages.command;

import com.helianthus.core.bridge.TeamMatcher.Outcome;
import com.helianthus.core.bridge.TeamMatcher.Party;
import com.helianthus.core.bridge.TeamMatcher.Resolution;
import com.helianthus.core.time.Clock;
import com.helianthus.stages.block.entity.AltarCeremony;
import com.helianthus.stages.block.entity.HelianthusAltarBlockEntity;
import com.helianthus.stages.ceremony.StageGate;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.GateConfig;
import com.helianthus.stages.config.HouseConfig;
import com.helianthus.stages.integration.AStagesBridge;
import com.helianthus.stages.integration.TeamsBridge;
import com.helianthus.stages.network.HelianthusNetwork;
import com.helianthus.stages.state.HelianthusSavedData;
import com.helianthus.stages.state.HouseReadinessState;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.coordinates.Coordinates;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BaseCommandBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

// Runs the gate subcommands against the live server
final class GateServerActions implements GateCommand.Actions<CommandSourceStack>
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SEARCH_CHUNKS = 1;

    private final HelianthusCommand.ServerActions root;
    private final Clock clock;
    // Created on first use, once every mod is loaded
    private AStagesBridge astages;
    private TeamsBridge teams;

    // teams is null outside of tests
    GateServerActions(HelianthusCommand.ServerActions root, Clock clock, TeamsBridge teams)
    {
        this.root = root;
        this.clock = clock;
        this.teams = teams;
    }

    @Override
    public int reload(CommandSourceStack source)
    {
        return root.reload(source);
    }

    @Override
    public int status(CommandSourceStack source)
    {
        return root.status(source);
    }

    @Override
    public int ready(CommandSourceStack source, String house, String stageId, boolean ready)
    {
        ServerPlayer player = claimer(source);
        String team = house;
        if (player != null)
        {
            Resolution<HouseConfig> own = teams().resolve(player);
            // An elevated reward raises the source, not the player, so this asks the player
            GateCommand.Claim claim = !ready && !player.hasPermissions(HelianthusCommand.OPERATOR_LEVEL)
                    ? new GateCommand.Claim(Outcome.NO_PERMISSION, null, "Only operators can mark a house as not ready")
                    : GateCommand.checkClaim(ConfigManager.getHouses(), ConfigManager.isHousesFileBroken(), own, house);
            if (claim.outcome() != Outcome.MATCHED)
            {
                LOGGER.warn("House claim denied: outcome={} player={} uuid={} {} house='{}' stage='{}' command={} reason=\"{}\"",
                        claim.outcome(), player.getGameProfile().getName(), player.getUUID(), describe(own), house, stageId,
                        ready ? "ready" : "unready", claim.message());
                // Sent directly, as a silent command reward suppresses the failure message of its source
                player.sendSystemMessage(Component.literal(claim.message()).withStyle(ChatFormatting.RED));
                return 0;
            }
            team = claim.house().team();
        }
        else if (team == null)
            return fail(source, "Name a house, or run this as a player who belongs to one");

        HelianthusSavedData data = data(source);
        String target = GateCommand.targetStage(data, ConfigManager.getStages(), stageId);
        Map<String, HouseReadinessState> previous = target == null ? Map.of() : data.getStage(target).readiness();
        GateCommand.Result result = GateCommand.setReady(data, ConfigManager.getStages(), ConfigManager.getHouses(),
                team, target, ready, clock.nowEpochMs());
        if (result.success())
        {
            String key = GateCommand.findHouse(ConfigManager.getHouses(), team).orElseThrow().team();
            LOGGER.info("House readiness changed: by={} house='{}' stage='{}' ready={} previous={}",
                    caller(source, player), key, target, ready, previous.get(key));
        }
        return report(source, result);
    }

    @Override
    public int whoami(CommandSourceStack source, EntitySelector selector) throws CommandSyntaxException
    {
        if (!teams().isAvailable())
            return fail(source, "FTB Teams is not installed");
        ServerPlayer player = selector == null ? source.getPlayerOrException() : selector.findSinglePlayer(source);
        Resolution<HouseConfig> own = teams().resolve(player);
        say(source, player.getGameProfile().getName() + ": " + describe(own) + " house="
                + (own.match() == null ? "none" : "'" + own.match().team() + "'") + " outcome=" + own.outcome());
        if (ConfigManager.isHousesFileBroken())
            say(source, ConfigManager.HOUSES_FILE + " has errors, so this uses the previous houses");
        return 1;
    }

    // The party, and the ids of every party with the same name when that could be the reason for a refusal
    private static String describe(Resolution<HouseConfig> own)
    {
        if (own.party() == null)
            return "party=none";
        return "party='" + own.party().shortName() + "' partyId=" + own.party().id() + (own.sameName().size() < 2 ? ""
                : " sameName=" + own.sameName().stream().map(Party::id).toList());
    }

    private static String caller(CommandSourceStack source, ServerPlayer player)
    {
        if (player != null)
            return "player " + player.getGameProfile().getName() + " " + player.getUUID();
        return (source.source instanceof BaseCommandBlock ? "command block " : "console ") + source.getTextName()
                + " at " + BlockPos.containing(source.getPosition()).toShortString();
    }

    // The player who sent the command, also through /execute as, or the one it was run as. Null for console and command blocks
    private static ServerPlayer claimer(CommandSourceStack source)
    {
        return source.source instanceof ServerPlayer sender ? sender : source.getPlayer();
    }

    @Override
    public int unlock(CommandSourceStack source, String stageId, boolean force)
    {
        String blocker = force ? null
                : GateCommand.unlockBlocker(data(source), ConfigManager.getStages(), stageId, astages()::serverHasStage);
        return blocker == null ? root.forceUnlock(source, stageId) : fail(source, blocker);
    }

    @Override
    public int lock(CommandSourceStack source, String stageId)
    {
        GateCommand.Result result = GateCommand.lock(data(source), ConfigManager.getStages(), stageId, astages()::removeServerStage);
        if (result.success())
            HelianthusNetwork.syncStagesToAll(source.getServer().overworld());
        return report(source, result);
    }

    @Override
    public int abort(CommandSourceStack source, Coordinates altarPos)
    {
        HelianthusAltarBlockEntity altar = findAltar(source, altarPos);
        if (altar == null)
            return noAltar(source);
        return altar.abortSession(source.getLevel())
                ? report(source, GateCommand.Result.ok("Aborted the session at " + altar.getBlockPos().toShortString()))
                : fail(source, "No session is running at " + altar.getBlockPos().toShortString());
    }

    @Override
    public int bind(CommandSourceStack source, String stageId, Coordinates altarPos)
    {
        HelianthusAltarBlockEntity altar = findAltar(source, altarPos);
        if (altar == null)
            return noAltar(source);
        return report(source, GateCommand.bind(data(source), ConfigManager.getStages(), altar.altarKey(source.getLevel()), stageId));
    }

    @Override
    public int debug(CommandSourceStack source, Coordinates altarPos)
    {
        HelianthusSavedData data = data(source);
        GateConfig gate = ConfigManager.getGate();
        say(source, "AStages: " + astages().isAvailable() + ", FTB Teams: " + teams().isAvailable()
                + ", clock: " + clock.nowEpochMs() + ", config errors: " + ConfigManager.getLastErrors().size());
        say(source, "Quorum: " + String.join(", ", ConfigManager.getHouses().stream()
                .map(house -> house.team() + "=" + house.quorumOr(gate.quorumPerHouse())).toList()));
        say(source, "Bindings: " + data.getBindings());

        HelianthusAltarBlockEntity altar = findAltar(source, altarPos);
        if (altar == null)
            return altarPos == null ? 1 : noAltar(source);
        AltarCeremony ceremony = altar.getCeremony();
        List<String> tier = StageGate.nextTier(ConfigManager.getStages(), id -> data.getStage(id).unlocked(),
                data.getBinding(altar.altarKey(source.getLevel())));
        Predicate<String> fulfilled = id -> data.getStage(id).unlocked() || astages().serverHasStage(id);
        String quest = StageGate.sealedStage(ConfigManager.getStages(), tier, fulfilled)
                .map(id -> StageGate.sealedQuest(ConfigManager.getStages(), id, fulfilled)).orElse("nothing");
        List<String> pledged = tier.stream().flatMap(id -> data.getStage(id).pledgedHouses().stream()).distinct().toList();
        long ticksLeft = Math.max(0, ceremony.getDeadline() - source.getLevel().getGameTime());
        say(source, "Altar " + altar.getBlockPos().toShortString() + ": " + ceremony.getPhase() + ", ticks left: " + ticksLeft
                + ", ready: " + ceremony.getReadyHouses() + ", participants: " + ceremony.getParticipants().size());
        say(source, "Next stages: " + (tier.isEmpty() ? "none" : String.join(", ", tier)) + ", sealed by: " + quest
                + ", ready by command: " + pledged);
        return 1;
    }

    // The altar at the position, or the closest one in the chunks around the source when none is given
    private static HelianthusAltarBlockEntity findAltar(CommandSourceStack source, Coordinates altarPos)
    {
        ServerLevel level = source.getLevel();
        if (altarPos != null)
        {
            BlockPos pos = altarPos.getBlockPos(source);
            return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof HelianthusAltarBlockEntity altar ? altar : null;
        }
        BlockPos center = BlockPos.containing(source.getPosition());
        HelianthusAltarBlockEntity closest = null;
        for (int x = -SEARCH_CHUNKS; x <= SEARCH_CHUNKS; x++)
            for (int z = -SEARCH_CHUNKS; z <= SEARCH_CHUNKS; z++)
            {
                LevelChunk chunk = level.getChunkSource().getChunkNow(
                        SectionPos.blockToSectionCoord(center.getX()) + x, SectionPos.blockToSectionCoord(center.getZ()) + z);
                if (chunk == null)
                    continue;
                for (var blockEntity : chunk.getBlockEntities().values())
                    if (blockEntity instanceof HelianthusAltarBlockEntity altar
                            && (closest == null || altar.getBlockPos().distSqr(center) < closest.getBlockPos().distSqr(center)))
                        closest = altar;
            }
        return closest;
    }

    private static HelianthusSavedData data(CommandSourceStack source)
    {
        return HelianthusSavedData.get(source.getServer().overworld());
    }

    private static int report(CommandSourceStack source, GateCommand.Result result)
    {
        if (!result.success())
            return fail(source, result.message());
        source.sendSuccess(() -> Component.literal(result.message()), true);
        return 1;
    }

    private static int noAltar(CommandSourceStack source)
    {
        return fail(source, "No altar found there");
    }

    private static int fail(CommandSourceStack source, String message)
    {
        source.sendFailure(Component.literal(message));
        return 0;
    }

    private static void say(CommandSourceStack source, String message)
    {
        source.sendSuccess(() -> Component.literal(message), false);
    }

    private AStagesBridge astages()
    {
        if (astages == null)
            astages = AStagesBridge.create();
        return astages;
    }

    private TeamsBridge teams()
    {
        if (teams == null)
            teams = TeamsBridge.create(ConfigManager::getHouses);
        return teams;
    }
}
