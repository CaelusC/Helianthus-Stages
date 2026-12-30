package com.helianthus.stages.gametest;

import com.helianthus.stages.HelianthusStages;
import com.helianthus.stages.block.entity.AltarCeremony;
import com.helianthus.stages.block.entity.HelianthusAltarBlockEntity;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.registry.HelianthusRegistry;
import com.helianthus.stages.state.HelianthusSavedData;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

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

    private AltarGameTests()
    {
    }

    @BeforeBatch(batch = "solo")
    public static void beforeSolo(ServerLevel level) throws IOException
    {
        prepare(level, 0);
    }

    @BeforeBatch(batch = "seal")
    public static void beforeSeal(ServerLevel level) throws IOException
    {
        prepare(level, 0);
        HelianthusSavedData.get(level).unlockStage("first", NOW, List.of());
    }

    @BeforeBatch(batch = "commands")
    public static void beforeCommands(ServerLevel level) throws IOException
    {
        prepare(level, 1);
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
            helper.assertTrue(altar.currentPacket().sealedByQuest().equals("trial"), "seal was not synced");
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

    private static int run(GameTestHelper helper, String command)
    {
        var server = helper.getLevel().getServer();
        return server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "helianthus gate " + command);
    }

    private static HelianthusAltarBlockEntity placeAltar(GameTestHelper helper)
    {
        helper.setBlock(ALTAR, HelianthusRegistry.ALTAR_BLOCK.get());
        BlockPos pos = helper.absolutePos(ALTAR);
        HelianthusAltarBlockEntity altar = new HelianthusAltarBlockEntity(HelianthusRegistry.ALTAR_BLOCK_ENTITY.get(), pos,
                helper.getLevel().getBlockState(pos), () -> NOW);
        helper.getLevel().setBlockEntity(altar);
        return altar;
    }

    // Joins the level but not the player list, which is all the altar looks at
    private static FakePlayer addPlayer(GameTestHelper helper)
    {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "solo"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(ALTAR.east())));
        helper.getLevel().addNewPlayer(player);
        return player;
    }

    private static void removePlayer(GameTestHelper helper, FakePlayer player)
    {
        helper.getLevel().removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
    }

    private static void prepare(ServerLevel level, int quorum) throws IOException
    {
        clear(level);
        Path dir = Files.createTempDirectory("helianthus-gametest");
        List<Path> files = List.of(dir.resolve(ConfigManager.HOUSES_FILE), dir.resolve(ConfigManager.GATE_FILE), dir.resolve(ConfigManager.STAGES_FILE));
        Files.writeString(files.get(0), HOUSES);
        Files.writeString(files.get(1), GATE.formatted(quorum));
        Files.writeString(files.get(2), STAGES);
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
