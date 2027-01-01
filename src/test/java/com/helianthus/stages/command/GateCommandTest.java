package com.helianthus.stages.command;

import com.helianthus.core.bridge.TeamMatcher;
import com.helianthus.core.bridge.TeamMatcher.Outcome;
import com.helianthus.core.bridge.TeamMatcher.Party;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.HouseConfig;
import com.helianthus.stages.config.StageConfig;
import com.helianthus.stages.state.HelianthusSavedData;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.coordinates.Coordinates;
import net.minecraft.commands.arguments.selector.EntitySelector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GateCommandTest
{
    private static final List<HouseConfig> HOUSES = List.of(new HouseConfig("Sun House", "sun", "gold"));
    private static final List<HouseConfig> SEASON = List.of(new HouseConfig("Greed", "greed", "yellow"),
            new HouseConfig("Gluttony", "gluttony", "green"), new HouseConfig("Vanity", "vanity", "light_purple"));
    private static final List<StageConfig> STAGES = List.of(
            new StageConfig("first", 0, "First", "a_first", null, null, null, null),
            new StageConfig("second", 1, "Second", "a_second", "first", "trial", null, null, null));

    private final List<String> calls = new ArrayList<>();
    private final CommandDispatcher<Boolean> dispatcher = new CommandDispatcher<>();
    private final HelianthusSavedData data = new HelianthusSavedData();

    @TempDir
    Path dir;

    @BeforeEach
    void setUp()
    {
        ConfigManager.load(dir);
        dispatcher.register(GateCommand.build(operator -> operator, new GateCommand.Actions<>()
        {
            private int call(String call)
            {
                calls.add(call);
                return 1;
            }

            @Override
            public int reload(Boolean source)
            {
                return call("reload");
            }

            @Override
            public int status(Boolean source)
            {
                return call("status");
            }

            @Override
            public int whoami(Boolean source, EntitySelector player)
            {
                return call("whoami " + (player != null));
            }

            @Override
            public int ready(Boolean source, String house, String stageId, boolean ready)
            {
                return call("ready " + house + " " + stageId + " " + ready);
            }

            @Override
            public int unlock(Boolean source, String stageId, boolean force)
            {
                return call("unlock " + stageId + " " + force);
            }

            @Override
            public int lock(Boolean source, String stageId)
            {
                return call("lock " + stageId);
            }

            @Override
            public int abort(Boolean source, Coordinates altar)
            {
                return call("abort " + (altar != null));
            }

            @Override
            public int bind(Boolean source, String stageId, Coordinates altar)
            {
                return call("bind " + stageId + " " + (altar != null));
            }

            @Override
            public int debug(Boolean source, Coordinates altar)
            {
                return call("debug " + (altar != null));
            }
        }));
    }

    @Test
    void operatorReachesEverySubcommand() throws CommandSyntaxException
    {
        for (String command : List.of("status", "reload", "ready", "ready \"sun#1a2b3c4d\"", "unready sun first", "unlock first",
                "unlock first --force", "lock first", "abort", "abort 1 2 3", "bind first", "bind first ~ ~ ~", "bind --clear", "debug", "whoami", "whoami Steve"))
            dispatcher.execute("gate " + command, true);
        assertEquals(List.of("status", "reload", "ready null null true", "ready sun#1a2b3c4d null true", "ready sun first false",
                "unlock first false", "unlock first true", "lock first", "abort false", "abort true", "bind first false",
                "bind first true", "bind null false", "debug false", "whoami false", "whoami true"), calls);
    }

    @Test
    void nonOperatorOnlyGetsStatus() throws CommandSyntaxException
    {
        for (String command : List.of("reload", "ready", "unready", "unlock first", "lock first", "abort", "bind first", "debug", "whoami"))
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("gate " + command, false), command);
        dispatcher.execute("gate status", false);
        assertEquals(List.of("status"), calls);
    }

    @Test
    void readyPledgesTheNextStageUntilRevoked()
    {
        assertTrue(GateCommand.setReady(data, STAGES, HOUSES, "sun#1a2b3c4d", null, true, 7L).success());
        assertEquals(Set.of("sun"), data.getStage("first").pledgedHouses());
        assertEquals(7L, data.getStage("first").readiness().get("sun").atEpochMs());

        assertTrue(GateCommand.setReady(data, STAGES, HOUSES, "sun", "first", false, 8L).success());
        assertTrue(data.getStage("first").pledgedHouses().isEmpty());

        assertFalse(GateCommand.setReady(data, STAGES, HOUSES, "nope", null, true, 9L).success());
        assertFalse(GateCommand.setReady(data, STAGES, HOUSES, "sun", "nope", true, 9L).success());
    }

    private static String blocker(String party, String house)
    {
        return claim(SEASON, false, party, house).message();
    }

    private static GateCommand.Claim claim(List<HouseConfig> houses, boolean broken, String party, String house)
    {
        return GateCommand.checkClaim(houses, broken, TeamMatcher.resolve(houses, HouseConfig::team, HouseConfig::pin,
                party == null ? null : new Party(party), List.of()), house);
    }

    @Test
    void playersOnlyPassForTheirOwnHouse()
    {
        for (String party : List.of("vanity#1a2b3c4d", "Vanity#1a2b3c4d", "VANITY"))
            for (String house : Arrays.asList("vanity", "Vanity", "vanity#1a2b3c4d", null))
                assertNull(blocker(party, house), party + " " + house);

        assertEquals("You belong to Gluttony, not Vanity", blocker("gluttony#1a2b3c4d", "vanity"));
        assertEquals("You belong to Greed, not Vanity", blocker("Greed#1a2b3c4d", "vanity"));
        assertEquals("Unknown house 'vanitty'", blocker("vanity#1a2b3c4d", "vanitty"));
    }

    @Test
    void playersWithoutAHouseNeverGetADefault()
    {
        for (String house : Arrays.asList("greed", "vanity", null))
        {
            assertEquals("You are not in a house party", blocker(null, house));
            assertEquals("Your party 'stars#1a2b3c4d' is not a house", blocker("stars#1a2b3c4d", house));
        }
    }

    @Test
    void pinnedHouseRefusesAPartyWithTheSameName()
    {
        List<HouseConfig> pinned = List.of(SEASON.get(0), new HouseConfig("Vanity", "vanity", "light_purple", null, "1a2b3c4d"));
        for (String house : Arrays.asList("vanity", "vanity#deadbeef", null))
            assertEquals(Outcome.UNMAPPED, claim(pinned, false, "vanity#deadbeef", house).outcome(), house);
        for (String house : Arrays.asList("vanity", "renamed#1a2b3c4d", null))
            assertEquals(Outcome.MATCHED, claim(pinned, false, "renamed#1a2b3c4d", house).outcome(), house);
        assertEquals(Outcome.WRONG_HOUSE, claim(pinned, false, "greed#deadbeef", "vanity").outcome());
        assertFalse(GateCommand.setReady(data, STAGES, pinned, "vanity#deadbeef", null, true, 1L).success());
    }

    @Test
    void brokenHousesFileBlocksEveryPlayer()
    {
        assertTrue(claim(SEASON, true, "vanity", "vanity").message().contains("houses.json has errors"));
    }

    @Test
    void unlockNeedsPrerequisiteThenQuest()
    {
        assertNull(GateCommand.unlockBlocker(data, STAGES, "first", id -> false));
        assertTrue(GateCommand.unlockBlocker(data, STAGES, "second", id -> false).contains("requires stage 'first'"));
        data.unlockStage("first", 1L, List.of());
        assertTrue(GateCommand.unlockBlocker(data, STAGES, "second", id -> false).contains("sealed by quest 'trial'"));
        assertNull(GateCommand.unlockBlocker(data, STAGES, "second", "trial"::equals));
    }

    @Test
    void lockForgetsTheStageAndRemovesItFromAStages()
    {
        List<String> removed = new ArrayList<>();
        assertFalse(GateCommand.lock(data, STAGES, "first", removed::add).success());
        data.unlockStage("first", 1L, List.of());
        assertTrue(GateCommand.lock(data, STAGES, "first", removed::add).success());
        assertFalse(data.getStage("first").unlocked());
        assertEquals(List.of("a_first"), removed);
    }

    @Test
    void bindRejectsUnknownStagesAndClears()
    {
        assertFalse(GateCommand.bind(data, STAGES, "altar", "nope").success());
        assertTrue(GateCommand.bind(data, STAGES, "altar", "second").success());
        assertEquals("second", data.getBinding("altar"));
        assertTrue(GateCommand.bind(data, STAGES, "altar", null).success());
        assertNull(data.getBinding("altar"));
    }
}
