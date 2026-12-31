package com.helianthus.stages.gametest;

import com.helianthus.core.time.Clock;
import com.helianthus.stages.HelianthusStages;
import com.helianthus.stages.block.entity.AltarCeremony;
import com.helianthus.stages.block.entity.HelianthusAltarBlockEntity;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.integration.TeamsBridge;
import com.helianthus.stages.network.SyncCeremonyPacket;
import com.helianthus.stages.registry.HelianthusRegistry;
import com.helianthus.stages.state.HelianthusSavedData;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Altar scenes on a live server without FTB Teams or AStages. Config and saved data are global, so every scene
 * has its own batch: batches run one after another, while tests inside a batch overlap.
 */
@GameTestHolder(HelianthusStages.MODID)
@PrefixGameTestTemplate(false)
public final class AltarGameTests
{
    private static final String EMPTY = "gametest/empty";
    private static final BlockPos ALTAR = new BlockPos(2, 1, 2);
    private static final long NOW = 1234L;

    private static final String HOUSES = "[{\"name\":\"A\",\"team\":\"a\",\"color\":\"red\"},{\"name\":\"B\",\"team\":\"b\",\"color\":\"blue\"}]";
    private static final String GATE = "{\"radius\":4.0,\"quorumPerHouse\":%d,\"commitTimeoutSeconds\":30,\"ceremonySeconds\":1,"
            + "\"abortCooldownSeconds\":30,\"requireSameDimension\":true,\"allowedGameModes\":[\"survival\"],\"tickIntervalTicks\":2}";
    private static final String STAGES = "[{\"id\":\"first\",\"order\":0,\"displayName\":\"First\",\"astagesStage\":\"first\",\"messages\":{}},"
            + "{\"id\":\"second\",\"order\":1,\"displayName\":\"Second\",\"astagesStage\":\"second\",\"requiresStage\":\"first\","
            + "\"requiresQuest\":\"trial\",\"messages\":{}}]";

    // Two houses' stages on one tier
    private static final String TIER = "[{\"id\":\"first\",\"order\":0,\"displayName\":\"First\",\"astagesStage\":\"first\",\"messages\":{}},"
            + "{\"id\":\"second\",\"order\":0,\"displayName\":\"Second\",\"astagesStage\":\"second\",\"messages\":{}}]";

    private AltarGameTests()
    {
    }

    @BeforeBatch(batch = "solo")
    public static void beforeSolo(ServerLevel level)
    {
        prepare(level, 0);
    }

    @BeforeBatch(batch = "seal")
    public static void beforeSeal(ServerLevel level)
    {
        prepare(level, 0);
        HelianthusSavedData.get(level).unlockStage("first", NOW, List.of());
    }

    @BeforeBatch(batch = "commands")
    public static void beforeCommands(ServerLevel level)
    {
        prepare(level, 1);
    }

    @BeforeBatch(batch = "atomic")
    public static void beforeAtomic(ServerLevel level)
    {
        prepare(level, 1, TIER);
    }

    @BeforeBatch(batch = "locked")
    public static void beforeLocked(ServerLevel level)
    {
        prepare(level, 1);
    }

    @AfterBatch(batch = "atomic")
    public static void afterAtomic(ServerLevel level)
    {
        restore(level);
    }

    @AfterBatch(batch = "locked")
    public static void afterLocked(ServerLevel level)
    {
        restore(level);
    }

    @AfterBatch(batch = "solo")
    public static void afterSolo(ServerLevel level)
    {
        restore(level);
    }

    @AfterBatch(batch = "seal")
    public static void afterSeal(ServerLevel level)
    {
        restore(level);
    }

    @AfterBatch(batch = "commands")
    public static void afterCommands(ServerLevel level)
    {
        restore(level);
    }

    @GameTest(template = EMPTY, batch = "solo", timeoutTicks = 100)
    public static void soloPlayerCompletesCeremonyWithZeroQuorum(GameTestHelper helper)
    {
        placeAltar(helper);
        FakePlayer player = addPlayer(helper);
        helper.succeedWhen(() -> {
            var stage = HelianthusSavedData.get(helper.getLevel()).getStage("first");
            helper.assertTrue(stage.unlocked(), "first stage is not unlocked yet");
            helper.assertTrue(stage.unlockedAtEpochMs() == NOW, "unlock time did not come from the injected clock");
            helper.assertTrue(stage.participants().size() == 1, "the solo player was not recorded");
            removePlayer(helper, player);
        });
    }

    @GameTest(template = EMPTY, batch = "seal", timeoutTicks = 160)
    public static void questSealHoldsAltarUntilFulfilled(GameTestHelper helper)
    {
        HelianthusAltarBlockEntity altar = placeAltar(helper);
        FakePlayer player = addPlayer(helper);
        HelianthusSavedData data = HelianthusSavedData.get(helper.getLevel());
        helper.runAtTickTime(60, () -> {
            helper.assertTrue(altar.getCeremony().getPhase() == AltarCeremony.Phase.IDLE, "sealed altar started a session");
            helper.assertTrue(altar.currentPacket().equals(SyncCeremonyPacket.sealed(altar.getBlockPos(), "second", "trial")), "seal was not synced");
            data.unlockStage("trial", NOW, List.of());
            helper.succeedWhen(() -> {
                helper.assertTrue(data.getStage("second").unlocked(), "second stage is not unlocked yet");
                removePlayer(helper, player);
            });
        });
    }

    @GameTest(template = EMPTY, batch = "commands", timeoutTicks = 60)
    public static void gateCommandsDriveAltarAndSavedData(GameTestHelper helper)
    {
        HelianthusAltarBlockEntity altar = placeAltar(helper);
        HelianthusSavedData data = HelianthusSavedData.get(helper.getLevel());
        BlockPos pos = altar.getBlockPos();
        String at = pos.getX() + " " + pos.getY() + " " + pos.getZ();

        helper.assertTrue(run(helper, "bind second " + at) == 1, "bind failed");
        helper.assertTrue("second".equals(data.getBinding(altar.altarKey(helper.getLevel()))), "binding was not stored");
        helper.assertTrue(run(helper, "unlock second") == 0, "unlock ignored the missing prerequisite");
        helper.assertTrue(run(helper, "unlock second --force") == 1, "forced unlock failed");
        helper.assertTrue(run(helper, "lock second") == 1 && !data.getStage("second").unlocked(), "lock failed");
        helper.assertTrue(run(helper, "ready a first") == 1 && data.getStage("first").pledgedHouses().contains("a"), "ready failed");
        helper.assertTrue(run(helper, "unready a first") == 1 && data.getStage("first").pledgedHouses().isEmpty(), "unready failed");
        helper.assertTrue(run(helper, "abort " + at) == 0, "abort reported a session on an idle altar");
        helper.assertTrue(run(helper, "status") == 1 && run(helper, "debug " + at) == 1, "status or debug failed");

        helper.setBlock(ALTAR, Blocks.AIR);
        helper.assertTrue(data.getBindings().isEmpty(), "removing the altar kept its binding");
        helper.succeed();
    }

    // Every way to interrupt a running ceremony, then one that finishes. Each round needs a fresh altar without a cooldown
    @GameTest(template = EMPTY, batch = "atomic", timeoutTicks = 400)
    public static void interruptedCeremonyUnlocksNothingAndClearsItsBar(GameTestHelper helper)
    {
        HelianthusSavedData data = HelianthusSavedData.get(helper.getLevel());
        AtomicBoolean broken = new AtomicBoolean();
        Clock clock = () -> {
            if (broken.getAndSet(false))
                throw new IllegalStateException("Expected by the interrupt game test");
            return NOW;
        };
        HelianthusAltarBlockEntity[] altar = {placeAltar(helper, clock)};
        FakePlayer a = addPlayer(helper, "a");
        FakePlayer[] b = {addPlayer(helper, "b")};

        GameTestSequence sequence = helper.startSequence();
        List<Runnable> interruptions = List.of(
                () -> helper.getLevel().removePlayerImmediately(b[0], Entity.RemovalReason.CHANGED_DIMENSION),
                () -> loadConfig(1, TIER),
                () -> broken.set(true),
                () -> helper.setBlock(ALTAR, Blocks.AIR));
        for (Runnable interruption : interruptions)
            sequence.thenWaitUntil(() -> helper.assertTrue(altar[0].getCeremony().getPhase() == AltarCeremony.Phase.CEREMONY
                            && altar[0].currentPacket().status() == SyncCeremonyPacket.Status.ACTIVE, "ceremony is not running"))
                    .thenExecute(interruption)
                    .thenWaitUntil(() -> helper.assertTrue(altar[0].currentPacket().isIdle(), "bar was not cleared"))
                    .thenExecute(() -> {
                        helper.assertTrue(!data.getStage("first").unlocked() && !data.getStage("second").unlocked(), "a stage was unlocked");
                        helper.assertTrue(data.getStage("first").readiness().isEmpty() && data.getStage("second").readiness().isEmpty(),
                                "attendance was left behind");
                        helper.setBlock(ALTAR, Blocks.AIR);
                        altar[0] = placeAltar(helper, clock);
                        if (b[0].isRemoved())
                            b[0] = addPlayer(helper, "b");
                    });
        sequence.thenWaitUntil(() -> helper.assertTrue(data.getStage("first").unlocked(), "tier is not unlocked yet"))
                .thenExecute(() -> {
                    helper.assertTrue(data.getStage("second").unlocked(), "only one house's stage was unlocked");
                    helper.assertTrue(data.getStage("second").participants().size() == 2, "both houses should be recorded");
                    removePlayer(helper, a);
                    removePlayer(helper, b[0]);
                })
                .thenSucceed();
    }

    @GameTest(template = EMPTY, batch = "locked", timeoutTicks = 100)
    public static void blockedAltarSaysWhy(GameTestHelper helper)
    {
        HelianthusAltarBlockEntity altar = placeAltar(helper, () -> NOW);
        FakePlayer a = addPlayer(helper, "a");
        HelianthusSavedData data = HelianthusSavedData.get(helper.getLevel());
        BlockPos pos = altar.getBlockPos();
        data.bind(altar.altarKey(helper.getLevel()), "second");
        helper.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(altar.getCeremony().getPhase() == AltarCeremony.Phase.IDLE, "locked altar started a session");
                    helper.assertTrue(altar.currentPacket().equals(SyncCeremonyPacket.locked(pos, "second", "first")), "lock was not synced");
                    data.bind(altar.altarKey(helper.getLevel()), null);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(altar.currentPacket().equals(SyncCeremonyPacket.pending(pos, "first", Map.of("a", true, "b", false))),
                            "missing house was not synced");
                    helper.assertTrue(!data.getStage("first").unlocked(), "one house unlocked the stage alone");
                    removePlayer(helper, a);
                })
                .thenSucceed();
    }

    private static int run(GameTestHelper helper, String command)
    {
        var server = helper.getLevel().getServer();
        return server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "helianthus gate " + command);
    }

    private static HelianthusAltarBlockEntity placeAltar(GameTestHelper helper)
    {
        return placeAltar(helper, () -> NOW);
    }

    // Players belong to the house named like them
    private static HelianthusAltarBlockEntity placeAltar(GameTestHelper helper, Clock clock)
    {
        helper.setBlock(ALTAR, HelianthusRegistry.ALTAR_BLOCK.get());
        BlockPos pos = helper.absolutePos(ALTAR);
        HelianthusAltarBlockEntity altar = new HelianthusAltarBlockEntity(HelianthusRegistry.ALTAR_BLOCK_ENTITY.get(), pos,
                helper.getLevel().getBlockState(pos), clock,
                new TeamsBridge(player -> Optional.of(player.getGameProfile().getName()), ConfigManager::getHouses));
        helper.getLevel().setBlockEntity(altar);
        return altar;
    }

    // Joins the level but not the player list, which is all the altar looks at
    private static FakePlayer addPlayer(GameTestHelper helper)
    {
        return addPlayer(helper, "solo");
    }

    private static FakePlayer addPlayer(GameTestHelper helper, String name)
    {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(ALTAR.east())));
        helper.getLevel().addNewPlayer(player);
        return player;
    }

    private static void removePlayer(GameTestHelper helper, FakePlayer player)
    {
        helper.getLevel().removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
    }

    private static void prepare(ServerLevel level, int quorum)
    {
        prepare(level, quorum, STAGES);
    }

    private static void prepare(ServerLevel level, int quorum, String stages)
    {
        clear(level);
        loadConfig(quorum, stages);
    }

    private static void loadConfig(int quorum, String stages)
    {
        try
        {
            writeAndLoad(quorum, stages);
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    private static void writeAndLoad(int quorum, String stages) throws IOException
    {
        Path dir = Files.createTempDirectory("helianthus-gametest");
        List<Path> files = List.of(dir.resolve(ConfigManager.HOUSES_FILE), dir.resolve(ConfigManager.GATE_FILE), dir.resolve(ConfigManager.STAGES_FILE));
        Files.writeString(files.get(0), HOUSES);
        Files.writeString(files.get(1), GATE.formatted(quorum));
        Files.writeString(files.get(2), stages);
        ConfigManager.load(dir);
        for (Path file : files)
            Files.delete(file);
        Files.delete(dir);
        if (!ConfigManager.getLastErrors().isEmpty())
            throw new IllegalStateException("Test config was rejected: " + ConfigManager.getLastErrors());
    }

    private static void restore(ServerLevel level)
    {
        clear(level);
        ConfigManager.load(FMLPaths.CONFIGDIR.get().resolve(ConfigManager.DIRECTORY));
    }

    private static void clear(ServerLevel level)
    {
        HelianthusSavedData data = HelianthusSavedData.get(level);
        List.of("first", "second", "trial").forEach(data::lockStage);
    }
}
