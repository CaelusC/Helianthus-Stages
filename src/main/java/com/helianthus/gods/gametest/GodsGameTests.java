package com.helianthus.gods.gametest;

import com.helianthus.core.bridge.TeamBridge;
import com.helianthus.gods.GodAltar;
import com.helianthus.gods.GodScreens;
import com.helianthus.gods.GodShrines;
import com.helianthus.gods.GodsModule;
import com.helianthus.gods.GodsService;
import com.helianthus.gods.command.GodCommand;
import com.helianthus.gods.config.EventDef;
import com.helianthus.gods.config.GodsConfigLoader;
import com.helianthus.gods.rule.GodView;
import com.helianthus.gods.state.GodsSavedData;
import com.helianthus.gods.state.PlayerGodState;
import com.helianthus.stages.HelianthusStages;
import com.helianthus.stages.registry.HelianthusRegistry;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

@GameTestHolder(HelianthusStages.MODID)
@PrefixGameTestTemplate(false)
public final class GodsGameTests
{
    private static final String EMPTY = "gametest/empty";

    private GodsGameTests()
    {
    }

    // The deal hides a cost of one heart, gives emeralds and two hearts, and lasts a minute
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void deceptiveDealIsChargedKeptThroughCloneAndExpires(GameTestHelper helper) throws IOException
    {
        AtomicLong now = new AtomicLong(1_000L);
        List<GodView> views = new ArrayList<>();
        GodsService service = service(now, (viewer, view, open) -> views.add(view));
        FakePlayer player = player(helper, UUID.randomUUID());
        GodsSavedData data = GodsSavedData.get(player.server);
        PlayerGodState state = data.player(player.getUUID());
        player.giveExperienceLevels(5);

        helper.assertTrue(service.speak(player, "tester"), "no offer was made");
        helper.assertTrue(last(views).offer().orElseThrow().costLine().equals("Cost: 3 levels"), "wrong cost line on the screen");
        helper.assertTrue(!service.accept(player, "stale"), "a wrong token was accepted");
        String token = service.openToken(player).orElseThrow();
        helper.assertTrue(service.accept(player, token), "the offer was not accepted");
        helper.assertTrue(last(views).notice() == GodView.Notice.ACCEPTED && last(views).offer().isEmpty() && last(views).pacts().size() == 1, "the screen does not show the pact");
        helper.assertTrue(!service.accept(player, token), "the offer was accepted twice");
        helper.assertTrue(last(views).notice() == GodView.Notice.OFFER_CLOSED, "the screen does not show the closed offer");
        helper.assertTrue(player.experienceLevel == 2, "levels were not charged");
        helper.assertTrue(player.getInventory().countItem(Items.EMERALD) == 70, "items were not given");
        helper.assertTrue(player.getMaxHealth() == 22F, "max health is " + player.getMaxHealth());

        // restoreFrom posts PlayerEvent.Clone, which the registered module handles using the same saved data
        FakePlayer respawned = player(helper, player.getUUID());
        respawned.restoreFrom(player, false);
        helper.assertTrue(respawned.getMaxHealth() == 22F && respawned.getHealth() == 22F, "max health was lost on respawn");
        respawned.setHealth(21F);
        FakePlayer returned = player(helper, player.getUUID());
        returned.restoreFrom(respawned, true);
        helper.assertTrue(returned.getHealth() == 21F, "health was cut off when leaving the End");

        now.addAndGet(60_000L);
        service.expireDeals(returned);
        helper.assertTrue(state.activeDeals().isEmpty() && returned.getMaxHealth() == 20F, "the deal did not expire");
        helper.assertTrue(last(views).pacts().isEmpty(), "the screen still shows the pact");
        data.forget(player.getUUID());
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void rejectedReloadKeepsTheOfferAndDeclineClosesIt(GameTestHelper helper) throws IOException
    {
        List<GodView> views = new ArrayList<>();
        GodsService service = service(new AtomicLong(1_000L), (viewer, view, open) -> views.add(view));
        FakePlayer player = player(helper, UUID.randomUUID());
        helper.assertTrue(service.speak(player, "tester"), "no offer was made");
        String token = service.openToken(player).orElseThrow();
        helper.assertTrue(!service.accept(player, token) && last(views).notice() == GodView.Notice.REFUSED && last(views).offer().isPresent(),
                "an unaffordable offer was not refused, or was closed");

        Path broken = Files.createTempDirectory("helianthus-gods-gametest");
        Path houses = broken.resolve("houses.json");
        Files.writeString(houses, "[{");
        List<String> errors = service.reload(broken);
        try (Stream<Path> files = Files.walk(broken))
        {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList())
                Files.delete(file);
        }
        helper.assertTrue(errors.stream().anyMatch(error -> error.contains("houses.json")), "the errors do not name the file: " + errors);
        helper.assertTrue(service.decline(player, token), "the offer did not survive a rejected reload");
        helper.assertTrue(last(views).notice() == GodView.Notice.DECLINED && last(views).offer().isEmpty(), "the screen still shows the offer");
        helper.assertTrue(!service.accept(player, token), "a declined offer was accepted");
        GodsSavedData.get(player.server).forget(player.getUUID());
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void bundledConfigLoadsWithRealItemsAndReloads(GameTestHelper helper)
    {
        var server = helper.getLevel().getServer();
        helper.assertTrue(server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "god reload") == 1, "/god reload failed");
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void playersNeedAnAltarAndOperatorsDoNot(GameTestHelper helper) throws IOException, CommandSyntaxException
    {
        List<GodView> views = new ArrayList<>();
        List<BlockPos> asked = new ArrayList<>();
        GodsService service = service(new AtomicLong(1_000L), (viewer, view, open) -> views.add(view));
        GodShrines shrines = new GodShrines(service, (operator, pos, gods) -> asked.add(pos));
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        GodCommand.register(dispatcher, service, shrines, () -> null);
        BlockPos altar = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos progression = altar.east();
        helper.getLevel().setBlockAndUpdate(altar, HelianthusRegistry.GODLY_ALTAR_BLOCK.get().defaultBlockState());
        helper.getLevel().setBlockAndUpdate(progression, HelianthusRegistry.ALTAR_BLOCK.get().defaultBlockState());
        FakePlayer player = player(helper, UUID.randomUUID());
        FakePlayer operator = operator(helper);
        player.setPos(Vec3.atBottomCenterOf(altar.above()));
        operator.setPos(player.position());
        CommandSourceStack source = player.createCommandSourceStack().withPermission(0);
        CommandSourceStack admin = source.withPermission(2);
        String at = " " + altar.getX() + " " + altar.getY() + " " + altar.getZ();

        helper.assertTrue(dispatcher.execute("god speak tester", source) == 0 && views.isEmpty(), "a player opened a deal by command");
        helper.assertTrue(!shrines.open(player, progression) && views.isEmpty(), "the Helianthus Altar opened a deal");
        helper.assertTrue(!shrines.open(player, altar) && views.isEmpty() && asked.isEmpty(), "an unbound altar answered a player");
        helper.assertTrue(!shrines.open(operator, altar) && asked.equals(List.of(altar)), "an operator was not asked for a god");

        shrines.placed(player, altar);
        helper.assertTrue(asked.size() == 1, "a player was asked for a god after placing an altar");
        shrines.placed(operator, altar);
        helper.assertTrue(asked.size() == 2, "an operator was not asked for a god after placing an altar");

        helper.assertTrue(!shrines.choose(player, altar, "tester"), "a player bound an altar");
        helper.assertTrue(!shrines.choose(operator, altar, "nobody"), "an unknown god was bound");
        helper.assertTrue(!shrines.choose(operator, progression, "tester"), "the Helianthus Altar was bound");
        operator.setPos(Vec3.atBottomCenterOf(altar.above(20)));
        helper.assertTrue(!shrines.choose(operator, altar, "tester"), "an altar was bound from far away");
        operator.setPos(player.position());
        helper.assertTrue(shrines.choose(operator, altar, "tester"), "the altar was not bound");
        helper.assertTrue(dispatcher.execute("god bind tester" + at, admin) == 0, "a bound altar was bound again");
        shrines.placed(operator, altar);
        helper.assertTrue(asked.size() == 2, "an altar that was placed with its god asked again");
        helper.assertTrue(shrines.open(player, altar) && last(views).notice() == GodView.Notice.OFFERED, "the altar did not open its god");
        helper.assertTrue(dispatcher.execute("god speak tester", admin) == 1, "an operator was refused");

        // Each side restores the other
        GodsSavedData data = GodsSavedData.get(player.server);
        GlobalPos place = GlobalPos.of(helper.getLevel().dimension(), altar);
        GodsSavedData.Shrine shrine = new GodsSavedData.Shrine("tester", "helianthus_stages:godly_altar");
        helper.assertTrue(shrine.equals(GodsSavedData.load(data.save(new CompoundTag())).shrine(place)), "the binding was not saved");
        BlockEntity entity = helper.getLevel().getBlockEntity(altar);
        helper.assertTrue(entity.saveWithoutMetadata().getString("god").equals("tester"), "the block entity did not save its god");
        data.unbindShrine(place);
        helper.assertTrue(shrines.open(player, altar) && shrine.equals(data.shrine(place)), "the saved data was not restored");
        entity.load(new CompoundTag());
        helper.assertTrue(shrines.open(player, altar) && "tester".equals(((GodAltar) entity).god()), "the block entity was not restored");

        helper.assertTrue(dispatcher.execute("god unbind" + at, admin) == 1, "the altar was not unbound");
        helper.assertTrue(!shrines.open(player, altar) && data.shrine(place) == null, "the altar still has a god");
        // A removed altar takes its binding along
        helper.assertTrue(dispatcher.execute("god bind tester" + at, admin) == 1, "the altar was not bound by command");
        helper.getLevel().removeBlock(altar, false);
        helper.assertTrue(data.shrine(place) == null, "the altar left its binding behind");
        helper.getLevel().removeBlock(progression, false);
        data.forget(player.getUUID());
        helper.succeed();
    }

    // Goes through the events and the module that is registered with the game
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void onlyABoundGodlyAltarReactsToClicks(GameTestHelper helper)
    {
        BlockPos altar = helper.absolutePos(new BlockPos(1, 1, 1));
        List<String> messages = new ArrayList<>();
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "visitor"))
        {
            @Override
            public void sendSystemMessage(Component message)
            {
                messages.add(message.getString());
            }
        };
        player.setPos(Vec3.atBottomCenterOf(altar.above()));

        helper.getLevel().setBlockAndUpdate(altar, HelianthusRegistry.ALTAR_BLOCK.get().defaultBlockState());
        click(helper, player, altar);
        helper.assertTrue(messages.isEmpty(), "the Helianthus Altar answered: " + messages);

        helper.getLevel().setBlockAndUpdate(altar, HelianthusRegistry.GODLY_ALTAR_BLOCK.get().defaultBlockState());
        helper.assertTrue(click(helper, player, altar).consumesAction(), "the click was not handled");
        helper.assertTrue(messages.equals(List.of("No god has claimed this altar yet")), "unexpected answer: " + messages);

        ((GodAltar) helper.getLevel().getBlockEntity(altar)).setGod("nobody");
        click(helper, player, altar);
        helper.assertTrue(messages.size() == 2 && messages.get(1).equals("Unknown god 'nobody'"), "the altar did not ask its own god: " + messages);
        helper.getLevel().removeBlock(altar, false);
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void eventsOfferNothingWhileTheAltarIsRequired(GameTestHelper helper) throws IOException
    {
        for (boolean required : List.of(true, false))
        {
            GodsService service = service(new AtomicLong(1_000L), (viewer, view, open) -> {}, required);
            FakePlayer player = player(helper, UUID.randomUUID());
            service.trigger(player, EventDef.LOGIN);
            helper.assertTrue(service.openToken(player).isPresent() != required, "wrong login offer with require_altar_for_gods " + required);
            PlayerGodState state = GodsSavedData.get(player.server).player(player.getUUID());
            helper.assertTrue(state.cooldowns().isEmpty() == required, "a suppressed offer started a cooldown");
            GodsSavedData.get(player.server).forget(player.getUUID());
        }
        helper.succeed();
    }

    private static InteractionResult click(GameTestHelper helper, FakePlayer player, BlockPos pos)
    {
        return player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    private static FakePlayer operator(GameTestHelper helper)
    {
        return new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "operator"))
        {
            @Override
            protected int getPermissionLevel()
            {
                return 2;
            }
        };
    }

    private static GodsService service(AtomicLong now, GodScreens screens) throws IOException
    {
        return service(now, screens, true);
    }

    private static GodsService service(AtomicLong now, GodScreens screens, boolean altarRequired) throws IOException
    {
        Path dir = Files.createTempDirectory("helianthus-gods-gametest");
        try
        {
            write(dir, "houses.json", "[{\"id\":\"h\",\"name\":\"H\",\"team\":\"h\"}]");
            write(dir, "settings.json", "{\"require_altar_for_gods\": " + altarRequired + "}");
            write(dir, "gods/tester/events/login.json", "{\"id\":\"login\",\"on\":\"login\",\"text\":\"Hi\",\"display\":\"chat\",\"chance\":1.0,\"cooldownSeconds\":60,\"offer\":true}");
            write(dir, "gods/tester/god.json", "{\"id\":\"tester\",\"name\":\"Tester\",\"color\":\"gold\",\"house\":\"h\","
                    + "\"homeHouse\":{\"gain\":1,\"cost\":1},\"offHouse\":{\"gain\":1,\"cost\":1},\"offerExpirySeconds\":30,"
                    + "\"acceptLabel\":\"[Accept {deal}]\",\"declineLabel\":\"[Decline]\"}");
            write(dir, "gods/tester/deals/trick.json", "{\"id\":\"trick\",\"name\":\"Trick\",\"pitch\":\"{player}?\",\"weight\":1,\"deceptive\":true,"
                    + "\"gain\":[{\"type\":\"item\",\"item\":\"minecraft:emerald\",\"amount\":70},{\"type\":\"max_health\",\"amount\":4}],"
                    + "\"cost\":[{\"type\":\"levels\",\"amount\":3}],\"hiddenCost\":[{\"type\":\"max_health\",\"amount\":2}],\"durationSeconds\":60}");
            GodsService service = new GodsService(new GodsConfigLoader(GodsModule::isKnownItem), new NoTeams(), (player, stage) -> false, now::get, new Random(1), screens);
            List<String> errors = service.reload(dir);
            if (!errors.isEmpty())
                throw new IllegalStateException("Test config was rejected: " + errors);
            return service;
        }
        finally
        {
            try (Stream<Path> files = Files.walk(dir))
            {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList())
                    Files.delete(file);
            }
        }
    }

    private static GodView last(List<GodView> views)
    {
        return views.get(views.size() - 1);
    }

    private static void write(Path dir, String file, String json) throws IOException
    {
        Files.createDirectories(dir.resolve(file).getParent());
        Files.writeString(dir.resolve(file), json);
    }

    private static FakePlayer player(GameTestHelper helper, UUID id)
    {
        return new FakePlayer(helper.getLevel(), new GameProfile(id, "deal_taker"));
    }

    private record NoTeams() implements TeamBridge<ServerPlayer>
    {
        @Override
        public boolean isAvailable()
        {
            return false;
        }

        @Override
        public Optional<String> getTeamShortName(ServerPlayer player)
        {
            return Optional.empty();
        }
    }
}
