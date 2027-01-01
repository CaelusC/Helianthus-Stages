package com.helianthus.stages.gametest;

import com.helianthus.core.bridge.TeamMatcher.Party;
import com.helianthus.core.time.Clock;
import com.helianthus.stages.HelianthusStages;
import com.helianthus.stages.block.AltarState;
import com.helianthus.stages.block.HelianthusAltarBlock;
import com.helianthus.stages.block.entity.AltarCeremony;
import com.helianthus.stages.block.entity.HelianthusAltarBlockEntity;
import com.helianthus.stages.command.HelianthusCommand;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.HouseConfig;
import com.helianthus.stages.integration.HouseTagSync;
import com.helianthus.stages.integration.HouseTagSync.Reason;
import com.helianthus.stages.integration.TeamsBridge;
import com.helianthus.stages.network.SyncCeremonyPacket;
import com.helianthus.stages.registry.HelianthusRegistry;
import com.helianthus.stages.state.HelianthusSavedData;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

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

    @BeforeBatch(batch = "tags")
    public static void beforeTags(ServerLevel level)
    {
        prepare(level, 1);
    }

    @AfterBatch(batch = "tags")
    public static void afterTags(ServerLevel level)
    {
        restore(level);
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

    @BeforeBatch(batch = "spoof")
    public static void beforeSpoof(ServerLevel level)
    {
        prepare(level, 1);
    }

    @AfterBatch(batch = "spoof")
    public static void afterSpoof(ServerLevel level)
    {
        restore(level);
    }

    @BeforeBatch(batch = "houses")
    public static void beforeHouses(ServerLevel level)
    {
        prepare(level, 1);
    }

    @AfterBatch(batch = "houses")
    public static void afterHouses(ServerLevel level)
    {
        restore(level);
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

    @BeforeBatch(batch = "bedrock")
    public static void beforeBedrock(ServerLevel level)
    {
        prepare(level, 1);
    }

    @AfterBatch(batch = "bedrock")
    public static void afterBedrock(ServerLevel level)
    {
        restore(level);
    }

    @BeforeBatch(batch = "looks")
    public static void beforeLooks(ServerLevel level)
    {
        prepare(level, 0);
    }

    @AfterBatch(batch = "looks")
    public static void afterLooks(ServerLevel level)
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

    @GameTest(template = EMPTY, batch = "bedrock", timeoutTicks = 100)
    public static void onlyCreativeRemovesTheAltar(GameTestHelper helper)
    {
        HelianthusAltarBlockEntity altar = placeAltar(helper);
        ServerLevel level = helper.getLevel();
        BlockPos pos = altar.getBlockPos();
        FakePlayer player = addPlayer(helper, "a");
        HelianthusSavedData data = HelianthusSavedData.get(level);
        data.bind(altar.altarKey(level), "first");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(altar.getCeremony().isRunning() && !data.getStage("first").readiness().isEmpty(),
                        "altar did not start a session"))
                .thenExecute(() -> {
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_PICKAXE));
                    helper.assertTrue(level.getBlockState(pos).getDestroyProgress(player, level, pos) == 0, "survival can mine the altar");
                    mine(player, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos);
                    mine(player, ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos);

                    helper.setBlock(ALTAR.above(), Blocks.STONE);
                    Vec3 blast = Vec3.atCenterOf(pos.above(2));
                    level.explode(null, blast.x, blast.y, blast.z, 4.0F, Level.ExplosionInteraction.TNT);
                    helper.assertBlockNotPresent(Blocks.STONE, ALTAR.above());
                    helper.assertTrue(level.getBlockEntity(pos) == altar && altar.getCeremony().isRunning(), "altar did not survive");

                    player.setGameMode(GameType.CREATIVE);
                    mine(player, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos);
                    helper.assertBlockPresent(Blocks.AIR, ALTAR);
                    helper.assertTrue(altar.currentPacket().isIdle(), "removal did not clear the bar");
                    helper.assertTrue(data.getStage("first").readiness().isEmpty(), "removal kept the attendance");
                    helper.assertTrue(data.getBindings().isEmpty(), "removal kept the binding");
                    removePlayer(helper, player);
                })
                .thenSucceed();
    }

    // Walks through every look and sound: complete, denied, then an abort. The block entity and binding must survive each change
    @GameTest(template = EMPTY, batch = "looks", timeoutTicks = 300)
    public static void altarShowsAndSoundsItsState(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        HelianthusSavedData data = HelianthusSavedData.get(level);
        HelianthusAltarBlockEntity altar = placeAltar(helper);
        Vec3 center = Vec3.atCenterOf(altar.getBlockPos());
        List<SoundEvent> heard = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
            if (event.getLevel() == level && event.getPosition().equals(center))
                heard.add(event.getSound().value());
        };
        MinecraftForge.EVENT_BUS.addListener(listener);
        helper.assertBlockProperty(ALTAR, HelianthusAltarBlock.STATE, AltarState.IDLE);
        FakePlayer[] player = {addPlayer(helper)};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertBlockProperty(ALTAR, HelianthusAltarBlock.STATE, AltarState.ACTIVE))
                .thenWaitUntil(() -> helper.assertBlockProperty(ALTAR, HelianthusAltarBlock.STATE, AltarState.COMPLETE))
                .thenExecute(() -> {
                    helper.assertTrue(heard.get(0) == HelianthusRegistry.ALTAR_START.get(), "no start sound");
                    helper.assertTrue(heard.contains(HelianthusRegistry.ALTAR_TICK.get()), "no tick sound");
                    helper.assertTrue(heard.get(heard.size() - 1) == HelianthusRegistry.ALTAR_UNLOCK.get(), "no unlock sound");
                    heard.clear();
                })
                .thenWaitUntil(() -> helper.assertBlockProperty(ALTAR, HelianthusAltarBlock.STATE, AltarState.SEALED))
                .thenExecute(() -> {
                    helper.assertTrue(heard.isEmpty(), "players who just finished were denied");
                    removePlayer(helper, player[0]);
                })
                .thenIdle(5)
                .thenExecute(() -> player[0] = addPlayer(helper))
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(heard.equals(List.of(HelianthusRegistry.ALTAR_DENIED.get())), "a visit should be denied once");
                    data.bind(altar.altarKey(level), "second");
                    data.unlockStage("trial", NOW, List.of());
                })
                .thenWaitUntil(() -> helper.assertTrue(altar.getCeremony().getPhase() == AltarCeremony.Phase.CEREMONY, "ceremony is not running"))
                .thenExecute(() -> {
                    helper.assertBlockProperty(ALTAR, HelianthusAltarBlock.STATE, AltarState.ACTIVE);
                    removePlayer(helper, player[0]);
                })
                .thenWaitUntil(() -> helper.assertBlockProperty(ALTAR, HelianthusAltarBlock.STATE, AltarState.IDLE))
                .thenExecute(() -> {
                    MinecraftForge.EVENT_BUS.unregister(listener);
                    helper.assertTrue(heard.get(heard.size() - 1) == HelianthusRegistry.ALTAR_ABORT.get(), "no abort sound");
                    helper.assertTrue(level.getBlockEntity(altar.getBlockPos()) == altar, "a look change replaced the block entity");
                    helper.assertTrue("second".equals(data.getBinding(altar.altarKey(level))), "a look change dropped the binding");
                    helper.setBlock(ALTAR, Blocks.AIR);
                })
                .thenSucceed();
    }

    // Runs the command like an elevated, silent FTB Quests reward
    @GameTest(template = EMPTY, batch = "houses")
    public static void playersOnlyReadyTheirOwnHouse(GameTestHelper helper) throws CommandSyntaxException
    {
        AtomicReference<String> party = new AtomicReference<>();
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        HelianthusCommand.register(dispatcher, () -> NOW, new TeamsBridge(player -> Optional.ofNullable(party.get()).map(Party::new), ConfigManager::getHouses));
        FakePlayer player = addPlayer(helper);
        CommandSourceStack reward = player.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        CommandSourceStack console = helper.getLevel().getServer().createCommandSourceStack();
        HelianthusSavedData data = HelianthusSavedData.get(helper.getLevel());
        String readyB = "helianthus gate ready b first";

        for (String other : Arrays.asList(null, "stars#1a2b3c4d", "a#1a2b3c4d", "a#1a2b3c4d"))
        {
            party.set(other);
            helper.assertTrue(dispatcher.execute(readyB, reward) == 0, other + " readied house b");
            helper.assertTrue(dispatcher.execute(readyB, reward.withEntity(helper.spawn(EntityType.ARMOR_STAND, ALTAR))) == 0,
                    other + " readied house b through another entity");
            helper.assertTrue(data.getStage("first").readiness().isEmpty(), "a denied claim changed the readiness");
        }

        party.set("B#1a2b3c4d");
        helper.assertTrue(dispatcher.execute(readyB, reward) == 1, "house b was refused");
        helper.assertTrue(data.getStage("first").pledgedHouses().equals(Set.of("b")), "house b is not ready");

        party.set("a#1a2b3c4d");
        helper.assertTrue(dispatcher.execute("helianthus gate unready b first", reward) == 0, "switched party still acts for house b");
        helper.assertTrue(data.getStage("first").pledgedHouses().equals(Set.of("b")), "a denied unready changed the readiness");
        helper.assertTrue(dispatcher.execute("helianthus gate unready b first", console) == 1, "the console was refused");

        // Shared rewards are not tied to a house
        party.set(null);
        helper.assertTrue(dispatcher.execute("helianthus gate unlock first", reward) == 1 && data.getStage("first").unlocked(),
                "a player without a party was refused a shared unlock");

        removePlayer(helper, player);
        helper.succeed();
    }

    // Two parties are both called a
    @GameTest(template = EMPTY, batch = "spoof")
    public static void sameNamedPartyCannotActForAHouse(GameTestHelper helper) throws CommandSyntaxException
    {
        Party real = new Party("1a2b3c4d-0000-4000-8000-000000000001", "a#1a2b3c4d");
        Party spoof = new Party("deadbeef-0000-4000-8000-000000000002", "a#deadbeef");
        AtomicReference<Party> party = new AtomicReference<>();
        AtomicReference<String> pin = new AtomicReference<>();
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        HelianthusCommand.register(dispatcher, () -> NOW, new TeamsBridge(new TeamsBridge.Backend()
        {
            @Override
            public Optional<Party> party(ServerPlayer player)
            {
                return Optional.of(party.get());
            }

            @Override
            public List<Party> parties()
            {
                return List.of(real, spoof);
            }
        }, () -> List.of(new HouseConfig("A", "a", "red", null, pin.get()))));
        FakePlayer player = addPlayer(helper);
        CommandSourceStack reward = player.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        HelianthusSavedData data = HelianthusSavedData.get(helper.getLevel());
        String ready = "helianthus gate ready a first";
        String unready = "helianthus gate unready a first";

        for (Party each : List.of(real, spoof))
        {
            party.set(each);
            helper.assertTrue(dispatcher.execute(ready, reward) == 0, "an ambiguous party readied house a");
        }
        pin.set(real.id());
        helper.assertTrue(dispatcher.execute(ready, reward) == 0, "the spoofed party readied house a");
        helper.assertTrue(data.getStage("first").readiness().isEmpty(), "a denied claim changed the readiness");

        party.set(real);
        helper.assertTrue(dispatcher.execute(ready, reward) == 1, "the pinned party was refused");
        helper.assertTrue(dispatcher.execute(unready, reward) == 0, "an elevated reward may unready");
        helper.assertTrue(data.getStage("first").pledgedHouses().equals(Set.of("a")), "a denied unready changed the readiness");

        FakePlayer operator = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "operator"))
        {
            @Override
            protected int getPermissionLevel()
            {
                return 2;
            }
        };
        party.set(spoof);
        helper.assertTrue(dispatcher.execute(unready, operator.createCommandSourceStack()) == 0, "an operator acted for another house");
        party.set(real);
        helper.assertTrue(dispatcher.execute("helianthus gate whoami", operator.createCommandSourceStack()) == 1, "whoami failed");
        helper.assertTrue(dispatcher.execute(unready, operator.createCommandSourceStack()) == 1, "an operator could not unready");
        helper.assertTrue(data.getStage("first").pledgedHouses().isEmpty(), "house a is still ready");

        removePlayer(helper, player);
        helper.succeed();
    }

    // Join, clash of names, switch and leave, on a real player entity
    @GameTest(template = EMPTY, batch = "tags", timeoutTicks = 40)
    public static void houseTagsFollowTheParty(GameTestHelper helper)
    {
        AtomicReference<Party> party = new AtomicReference<>(new Party("a#11111111"));
        List<Party> parties = new ArrayList<>(List.of(new Party("a#11111111"), new Party("b#22222222")));
        HouseTagSync sync = new HouseTagSync(new TeamsBridge(new TeamsBridge.Backend()
        {
            @Override
            public Optional<Party> party(ServerPlayer player)
            {
                if (party.get() != null && party.get().shortName().equals("broken"))
                    throw new IllegalStateException("simulated FTB Teams failure");
                return Optional.ofNullable(party.get());
            }

            @Override
            public List<Party> parties()
            {
                return parties;
            }
        }, ConfigManager::getHouses));
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "member"));
        player.addTag("unrelated");

        expectTags(helper, sync, player, List.of(Reason.ADDED), "unrelated", "house_a_member");
        expectTags(helper, sync, player, List.of(Reason.UNCHANGED), "unrelated", "house_a_member");
        parties.add(new Party("A#33333333"));
        expectTags(helper, sync, player, List.of(Reason.COLLISION_SKIPPED), "unrelated", "house_a_member");
        party.set(new Party("b#22222222"));
        expectTags(helper, sync, player, List.of(Reason.REMOVED, Reason.ADDED), "unrelated", "house_b_member");
        party.set(new Party("broken"));
        expectTags(helper, sync, player, List.of(Reason.SYNC_ERROR), "unrelated", "house_b_member");
        party.set(null);
        expectTags(helper, sync, player, List.of(Reason.REMOVED, Reason.UNMAPPED_TEAM), "unrelated");
        helper.assertTrue(sync.sync(player.server, UUID.randomUUID(), "test").get(0).reason() == Reason.MISSING_PLAYER, "an offline player was not reported");
        helper.succeed();
    }

    private static void expectTags(GameTestHelper helper, HouseTagSync sync, FakePlayer player, List<Reason> reasons, String... tags)
    {
        List<Reason> actual = sync.sync(player, "test").stream().map(HouseTagSync.Change::reason).toList();
        helper.assertTrue(actual.equals(reasons), "expected " + reasons + " but got " + actual);
        helper.assertTrue(player.getTags().equals(Set.of(tags)), "wrong tags: " + player.getTags());
    }

    private static void mine(FakePlayer player, ServerboundPlayerActionPacket.Action action, BlockPos pos)
    {
        player.gameMode.handleBlockBreakAction(pos, action, Direction.UP, player.level().getMaxBuildHeight(), 0);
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
                new TeamsBridge(player -> Optional.of(new Party(player.getGameProfile().getName())), ConfigManager::getHouses));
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
