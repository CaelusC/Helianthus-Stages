package com.helianthus.gods.gametest;

import com.helianthus.core.bridge.TeamBridge;
import com.helianthus.gods.DebtTransfers;
import com.helianthus.gods.GlobalRequests;
import com.helianthus.gods.GodAltar;
import com.helianthus.gods.GodScreens;
import com.helianthus.gods.GodShrines;
import com.helianthus.gods.GodsModule;
import com.helianthus.gods.GodsService;
import com.helianthus.gods.command.GodCommand;
import com.helianthus.gods.config.Affix;
import com.helianthus.gods.config.EventDef;
import com.helianthus.gods.config.GodsConfigLoader;
import com.helianthus.gods.rule.GodView;
import com.helianthus.gods.rule.Ledger;
import com.helianthus.gods.state.Curse;
import com.helianthus.gods.state.GodsSavedData;
import com.helianthus.gods.state.PlayerGodState;
import com.helianthus.stages.HelianthusStages;
import com.helianthus.stages.block.LedgerPlaqueBlock;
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
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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

        helper.assertTrue(service.speak(player, "tester", false), "no offer was made");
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
        helper.assertTrue(service.speak(player, "tester", false), "no offer was made");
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
        GodCommand.register(dispatcher, service, shrines, new GlobalRequests(service, () -> 1_000L, new Random(1), server -> 0),
                new DebtTransfers(service, () -> 1_000L), () -> null);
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
        FakePlayer player = listener(helper, messages);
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

    // One deal a day is drawn from two, so once both were taken the days bring nothing new
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void altarOffersOneDealADayAndNeverTheSameTwice(GameTestHelper helper) throws IOException
    {
        AtomicLong now = new AtomicLong(1_000L);
        List<GodView> views = new ArrayList<>();
        List<String> messages = new ArrayList<>();
        GodsService service = service(now, (viewer, view, open) -> views.add(view));
        GodShrines shrines = new GodShrines(service, (operator, pos, gods) -> {});
        FakePlayer player = listener(helper, messages);
        GodsSavedData data = GodsSavedData.get(player.server);
        PlayerGodState state = data.player(player.getUUID());
        BlockPos altar = helper.absolutePos(new BlockPos(1, 1, 1));
        helper.getLevel().setBlockAndUpdate(altar, HelianthusRegistry.GODLY_ALTAR_BLOCK.get().defaultBlockState());
        helper.assertTrue(shrines.bind(helper.getLevel(), altar, "daily", "test").isEmpty(), "the altar was not bound");

        List<String> taken = new ArrayList<>();
        for (int day = 0; day < 30; day++)
        {
            if (shrines.open(player, altar))
            {
                String deal = last(views).offer().orElseThrow().dealName();
                helper.assertTrue(!taken.contains(deal), deal + " was offered twice");
                helper.assertTrue(data.pool("daily").equals(GodsSavedData.load(data.save(new CompoundTag())).pool("daily")), "the rotation was not saved");
                taken.add(deal);
                helper.assertTrue(service.accept(player, service.openToken(player).orElseThrow()), "the offer was not accepted");
            }
            helper.assertTrue(!shrines.open(player, altar) && last(views).notice() == GodView.Notice.NO_OFFER, "a second offer on the same day");
            now.addAndGet(24 * 3_600_000L);
        }
        helper.assertTrue(taken.size() == 2, "offered " + taken);
        helper.assertTrue(messages.isEmpty(), "the altar wrote to the chat: " + messages);

        // An open offer does not get around the rule either
        helper.assertTrue(service.speak(player, "tester", true), "no offer was made");
        player.giveExperienceLevels(5);
        int levels = player.experienceLevel;
        state.claim("tester", "trick");
        helper.assertTrue(!service.accept(player, service.openToken(player).orElseThrow()) && player.experienceLevel == levels, "a claimed deal was accepted");
        helper.getLevel().removeBlock(altar, false);
        data.forget(player.getUUID());
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void missedGlobalRequestPunishesEveryoneOnceAWeek(GameTestHelper helper) throws IOException
    {
        long hour = 3_600_000L;
        long start = 1_000 * hour;
        AtomicLong now = new AtomicLong(start);
        GlobalRequests requests = new GlobalRequests(service(now, (viewer, view, open) -> {}), now::get, new Random(1), server -> 0);
        FakePlayer player = player(helper, UUID.randomUUID());
        FakePlayer away = player(helper, UUID.randomUUID());
        GodsSavedData data = GodsSavedData.get(player.server);
        resetRequests(data);
        PlayerGodState state = data.player(player.getUUID());
        PlayerGodState awayState = data.player(away.getUUID());
        List<ServerPlayer> online = List.of(player);

        requests.tick(player.server, online);
        helper.assertTrue(data.request() != null && requests.showsBar(), "the request did not start with a boss bar");
        now.set(start + 4 * hour - 1);
        requests.tick(player.server, online);
        helper.assertTrue(requests.showsBar(), "the boss bar ended early");
        now.set(start + 4 * hour);
        requests.tick(player.server, online);
        helper.assertTrue(!requests.showsBar() && data.request() != null, "only the boss bar should end after 4 hours");
        now.set(start + 12 * hour - 1);
        requests.tick(player.server, online);
        helper.assertTrue(data.request() != null && state.debt("tester") == 0, "the request ended early");

        now.set(start + 12 * hour);
        requests.tick(player.server, online);
        helper.assertTrue(data.request() == null && state.debt("tester") == 5 && player.getMaxHealth() == 18F, "the player was not punished");
        helper.assertTrue(awayState.debt("tester") == 0 && awayState.penalties().size() == 1, "the penalty of the absent player was not saved");
        requests.deliver(away);
        requests.deliver(away);
        helper.assertTrue(awayState.debt("tester") == 5 && away.getMaxHealth() == 18F, "the penalty was not delivered exactly once");

        for (long time = 13; time < 7 * 24; time++)
        {
            now.set(start + time * hour);
            requests.tick(player.server, online);
            helper.assertTrue(data.request() == null, "a second request after " + time + " hours");
        }
        now.set(start + 7 * 24 * hour);
        requests.tick(player.server, online);
        helper.assertTrue(data.request() != null, "no request after the cooldown");
        helper.assertTrue(requests.clear(player.server, "test") && !requests.showsBar(), "the request was not cleared");

        resetRequests(data);
        data.forget(player.getUUID());
        data.forget(away.getUUID());
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void tributeEndsTheGlobalRequestAndCommandsNeedAnOperator(GameTestHelper helper) throws IOException, CommandSyntaxException
    {
        AtomicLong now = new AtomicLong(1_000L);
        List<GodView> views = new ArrayList<>();
        GodsService service = service(now, (viewer, view, open) -> views.add(view));
        GlobalRequests requests = new GlobalRequests(service, now::get, new Random(1), server -> 0);
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        GodCommand.register(dispatcher, service, new GodShrines(service, (operator, pos, gods) -> {}), requests, new DebtTransfers(service, () -> 1_000L), () -> null);
        FakePlayer player = player(helper, UUID.randomUUID());
        GodsSavedData data = GodsSavedData.get(player.server);
        resetRequests(data);
        CommandSourceStack source = player.createCommandSourceStack().withPermission(0);
        CommandSourceStack admin = source.withPermission(2);

        boolean refused = false;
        try
        {
            dispatcher.execute("god global trigger", source);
        }
        catch (CommandSyntaxException e)
        {
            refused = true;
        }
        helper.assertTrue(refused && data.request() == null, "a player started a global request");
        helper.assertTrue(dispatcher.execute("god global trigger daily", admin) == 0, "a god without requests started one");
        helper.assertTrue(dispatcher.execute("god global trigger tester", admin) == 1, "the request did not start");
        helper.assertTrue(dispatcher.execute("god global trigger", admin) == 0, "two requests at once");
        helper.assertTrue(dispatcher.execute("god global status", admin) == 1, "no status");

        player.getInventory().add(new ItemStack(Items.BREAD, 5));
        helper.assertTrue(!requests.contribute(player), "a tribute without an altar was taken");
        service.speak(player, "daily", true);
        helper.assertTrue(last(views).request().orElseThrow().needed() == 8, "the screen does not show the request");
        helper.assertTrue(requests.contribute(player) && data.request().given() == 5 && last(views).request().orElseThrow().given() == 5, "the tribute was not counted");
        helper.assertTrue(!requests.contribute(player), "an empty hand counted as a tribute");
        player.getInventory().add(new ItemStack(Items.BREAD, 5));
        helper.assertTrue(requests.contribute(player) && data.request() == null && !requests.showsBar(), "the full tribute did not end the request");
        helper.assertTrue(player.getInventory().countItem(Items.BREAD) == 2, "too much was taken");
        now.addAndGet(13 * 3_600_000L);
        requests.tick(player.server, List.of(player));
        helper.assertTrue(data.player(player.getUUID()).debts().isEmpty(), "a fulfilled request was punished");

        helper.assertTrue(dispatcher.execute("god global trigger", admin) == 1 && dispatcher.execute("god global clear", admin) == 1, "the request was not cleared");
        helper.assertTrue(data.request() == null && dispatcher.execute("god global clear", admin) == 0, "there was nothing left to clear");
        resetRequests(data);
        data.forget(player.getUUID());
        helper.succeed();
    }

    // The god lends 4 levels of debt above its cap of 3 and curses the player who takes it
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void debuffsSurviveDeathAndATitheEndsTheLockout(GameTestHelper helper) throws IOException
    {
        AtomicLong now = new AtomicLong(1_000L);
        List<GodView> views = new ArrayList<>();
        GodsService service = service(now, (viewer, view, open) -> views.add(view));
        FakePlayer player = player(helper, UUID.randomUUID());
        GodsSavedData data = GodsSavedData.get(player.server);
        PlayerGodState state = data.player(player.getUUID());

        helper.assertTrue(!service.tithe(player), "a tithe without an altar was taken");
        helper.assertTrue(service.speak(player, "lender", true) && service.accept(player, service.openToken(player).orElseThrow()), "the loan was not given");
        helper.assertTrue(player.hasEffect(MobEffects.WEAKNESS), "the curse did not start");
        now.addAndGet(60_000L);
        FakePlayer respawned = player(helper, player.getUUID());
        respawned.restoreFrom(player, false);
        helper.assertTrue(!respawned.hasEffect(MobEffects.WEAKNESS), "vanilla kept the effect, so this tests nothing");
        service.syncEffects(respawned);
        helper.assertTrue(respawned.getEffect(MobEffects.WEAKNESS).getDuration() == 540 * 20, "the rest of the curse was lost by dying");

        service.tick(respawned);
        helper.assertTrue(state.debt("lender") == 5 && respawned.getMaxHealth() == 18F, "the debt above the cap was not punished");
        helper.assertTrue(!service.speak(respawned, "lender", true) && last(views).notice() == GodView.Notice.LOCKED, "a deal despite the lockout");
        helper.assertTrue(!service.tithe(respawned), "a tithe without bread was taken");
        respawned.getInventory().add(new ItemStack(Items.BREAD, 10));
        helper.assertTrue(service.tithe(respawned) && state.debt("lender") == 3 && respawned.getInventory().countItem(Items.BREAD) == 6, "the tithe was not charged");
        respawned.getInventory().add(new ItemStack(Items.BREAD, 10));
        helper.assertTrue(!service.tithe(respawned) && state.debt("lender") == 3, "two tithes on one day");
        helper.assertTrue(!service.speak(respawned, "lender", true) && last(views).notice() == GodView.Notice.LOCKED, "the tithe cut the penalty short");

        now.addAndGet(86_400_000L);
        service.tick(respawned);
        service.speak(respawned, "lender", true);
        helper.assertTrue(last(views).notice() == GodView.Notice.NO_OFFER, "the lockout did not end");
        helper.assertTrue(last(views).tithe().orElseThrow().cost().startsWith("5x"), "the second tithe has no surcharge");
        helper.assertTrue(state.timedEffects().isEmpty(), "the curse did not end");
        helper.assertTrue(service.statsLines(player.server).size() == 3, "wrong stats");
        data.forget(player.getUUID());
        helper.succeed();
    }

    // 50 debt is the worst tier. Its hearts are read from the saved data, so neither death nor a restart gives them back
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void debtTierSurvivesDeathAndMilkAndEndsWithTheDebt(GameTestHelper helper) throws IOException
    {
        AtomicLong now = new AtomicLong(1_000L);
        GodsService service = service(now, (viewer, view, open) -> { });
        FakePlayer player = player(helper, UUID.randomUUID());
        GodsSavedData data = GodsSavedData.get(player.server);
        PlayerGodState state = data.player(player.getUUID());
        state.addDebt("tester", 50);
        service.tick(player);
        helper.assertTrue(state.curse().forsaken() && player.getMaxHealth() == 14F, "max health is " + player.getMaxHealth());
        player.curePotionEffects(new ItemStack(Items.MILK_BUCKET));
        service.tick(player);
        helper.assertTrue(player.getMaxHealth() == 14F, "milk ended the curse");
        FakePlayer respawned = player(helper, player.getUUID());
        respawned.restoreFrom(player, false);
        helper.assertTrue(respawned.getMaxHealth() == 14F, "death ended the curse");
        helper.assertTrue(GodsSavedData.load(data.save(new CompoundTag())).player(player.getUUID()).curse().equals(state.curse()), "a restart ended the curse");

        for (int debt : new int[] {35, 20, 5})
        {
            state.addDebt("tester", debt - state.debt("tester"));
            service.tick(respawned);
            var curse = state.curse();
            helper.assertTrue(curse.tier() == (debt + 10) / 15 && curse.upsides().size() == 1 && curse.downsides().size() == 1, "wrong tier for " + debt);
            helper.assertTrue(respawned.getMaxHealth() == 20F - curse.amount(Affix.MAX_HEALTH), "wrong max health for " + debt);
        }
        state.addDebt("tester", -5);
        service.tick(respawned);
        helper.assertTrue(state.curse().tier() == 0 && respawned.getMaxHealth() == 20F, "the curse outlived the debt");
        data.forget(player.getUUID());
        helper.succeed();
    }

    // The module of the game handles the events and reads the same saved data
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void affixesChangeDamageExperienceAndSpeed(GameTestHelper helper) throws IOException
    {
        GodsService service = service(new AtomicLong(1_000L), (viewer, view, open) -> { });
        FakePlayer player = player(helper, UUID.randomUUID());
        GodsSavedData data = GodsSavedData.get(player.server);
        data.player(player.getUUID()).setCurse(new Curse(3, "Test", false, List.of(new Affix(Affix.DAMAGE, 50, "d"), new Affix(Affix.XP, 100, "x"),
                new Affix(Affix.SPEED, 50, "s")), List.of()));
        service.syncHealth(player);
        helper.assertTrue(Math.abs(player.getAttributeValue(Attributes.MOVEMENT_SPEED) - 0.15) < 0.001, "the speed did not change");
        player.giveExperiencePoints(3);
        helper.assertTrue(player.totalExperience == 6, "experience is " + player.totalExperience);
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 2, 1));
        cow.hurt(cow.damageSources().playerAttack(player), 4F);
        helper.assertTrue(cow.getHealth() == cow.getMaxHealth() - 6F, "the cow has " + cow.getHealth());

        PlayerGodState state = data.player(player.getUUID());
        state.setCurse(new Curse(1, "Test", false, List.of(new Affix(Affix.LUCK, 100, "l")), List.of()));
        helper.assertTrue(drops(helper, player, Blocks.IRON_ORE) == 2, "the ore did not drop twice");
        helper.assertTrue(drops(helper, player, Blocks.ANCIENT_DEBRIS) == 1, "an ore that drops itself was doubled");
        helper.assertTrue(drops(helper, player, Blocks.STONE) == 1, "stone dropped twice");

        helper.assertTrue(healed(player) > 0, "no natural healing, so this tests nothing");
        state.setCurse(new Curse(3, "Test", false, List.of(), List.of(new Affix(Affix.NO_REGEN, 0, "n"))));
        helper.assertTrue(healed(player) == 0, "natural healing was not stopped");
        player.heal(2F);
        helper.assertTrue(player.getHealth() == 12F, "other healing was stopped");
        data.forget(player.getUUID());
        helper.succeed();
    }

    private static int drops(GameTestHelper helper, ServerPlayer player, Block block)
    {
        return Block.getDrops(block.defaultBlockState(), helper.getLevel(), player.blockPosition(), null, player, new ItemStack(Items.NETHERITE_PICKAXE)).size();
    }

    // What a full stomach heals in five seconds
    private static float healed(ServerPlayer player)
    {
        player.setHealth(10F);
        player.getFoodData().setFoodLevel(20);
        for (int i = 0; i < 100; i++)
            player.getFoodData().tick(player);
        return player.getHealth() - 10F;
    }

    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void debtMovesOnlyToAPlayerWhoAgrees(GameTestHelper helper) throws IOException
    {
        AtomicLong now = new AtomicLong(1_000L);
        GodsService service = service(now, (viewer, view, open) -> { });
        DebtTransfers transfers = new DebtTransfers(service, now::get);
        FakePlayer from = player(helper, UUID.randomUUID());
        FakePlayer to = player(helper, UUID.randomUUID());
        GodsSavedData data = GodsSavedData.get(from.server);
        PlayerGodState debtor = data.player(from.getUUID());
        PlayerGodState receiver = data.player(to.getUUID());
        debtor.addDebt("tester", 30);
        helper.assertTrue(!transfers.offer(from, to, 10), "a request without an altar");
        service.speak(from, "tester", true);
        receiver.setFirstSeen(1_000L);
        helper.assertTrue(!transfers.offer(from, to, 10), "a new player could take debt");
        now.addAndGet(86_400_000L);
        helper.assertTrue(!transfers.offer(from, null, 10) && !transfers.offer(from, from, 10), "a request to nobody");
        helper.assertTrue(transfers.offer(from, to, 10) && receiver.debt("tester") == 0, "debt moved without consent");
        String token = service.transferToken(to).orElseThrow();
        helper.assertTrue(!transfers.answer(from, token, true, id -> from), "the sender accepted");
        helper.assertTrue(transfers.answer(to, token, false, id -> from) && receiver.debt("tester") == 0, "declining moved debt");

        transfers.offer(from, to, 10);
        now.addAndGet(60_000L);
        helper.assertTrue(service.transferToken(to).isEmpty(), "the request did not expire");
        transfers.offer(from, to, 10);
        helper.assertTrue(!transfers.answer(to, service.transferToken(to).orElseThrow(), true, id -> null), "the sender was offline");
        transfers.offer(from, to, 10);
        helper.assertTrue(transfers.answer(to, service.transferToken(to).orElseThrow(), true, id -> from), "the request was not accepted");
        helper.assertTrue(debtor.debt("tester") == 20 && receiver.debt("tester") == 9 && receiver.curse().tier() == 1, "wrong debts");
        data.forget(from.getUUID());
        data.forget(to.getUUID());
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void plaqueShowsTheLedgerAndGlows(GameTestHelper helper) throws IOException
    {
        List<Ledger> shown = new ArrayList<>();
        GodsService service = service(new AtomicLong(1_000L), new GodScreens()
        {
            @Override
            public void show(ServerPlayer viewer, GodView view, boolean open)
            {
            }

            @Override
            public void showLedger(ServerPlayer viewer, Ledger ledger)
            {
                shown.add(ledger);
            }
        });
        List<String> messages = new ArrayList<>();
        FakePlayer player = listener(helper, messages);
        GodsSavedData data = GodsSavedData.get(player.server);
        data.player(player.getUUID()).addDebt("tester", 5_000);
        service.showLedger(player);
        data.player(player.getUUID()).addDebt("tester", 1);
        service.showLedger(player);
        helper.assertTrue(shown.get(0).debtors().stream().anyMatch(debtor -> debtor.debt() == 5_000
                && player.getUUID().toString().startsWith(debtor.name())) && shown.get(0).forsaken(), "the debtor is missing: " + shown);
        helper.assertTrue(shown.get(0) == shown.get(1), "the ledger is not cached");

        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, HelianthusRegistry.LEDGER_PLAQUE_BLOCK.get());
        helper.assertTrue(click(helper, player, helper.absolutePos(pos)) == InteractionResult.SUCCESS && messages.isEmpty(), "the plaque did not open silently");
        data.forget(player.getUUID());
        // The module of the game keeps resetting the flag, as its own gods are owed nothing
        helper.onEachTick(() -> data.setForsaken(true));
        helper.succeedWhen(() -> helper.assertBlockProperty(pos, LedgerPlaqueBlock.LIT, true));
    }

    // The saved data is shared with the other tests and with the module of the game
    private static void resetRequests(GodsSavedData data)
    {
        data.setRequest(null);
        data.setLastRequest(0);
        data.setNextRoll(0);
        data.knownPlayers().forEach(id -> data.player(id).takePenalties());
    }

    private static FakePlayer listener(GameTestHelper helper, List<String> messages)
    {
        return new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "visitor"))
        {
            @Override
            public void sendSystemMessage(Component message)
            {
                messages.add(message.getString());
            }
        };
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
            write(dir, "settings.json", "{\"require_altar_for_gods\": " + altarRequired + ", \"deals_per_day\": 1, \"global_request_chance_per_hour\": 1}");
            write(dir, "gods/tester/events/login.json", "{\"id\":\"login\",\"on\":\"login\",\"text\":\"Hi\",\"display\":\"chat\",\"chance\":1.0,\"cooldownSeconds\":60,\"offer\":true}");
            write(dir, "gods/tester/god.json", "{\"id\":\"tester\",\"name\":\"Tester\",\"color\":\"gold\",\"house\":\"h\","
                    + "\"homeHouse\":{\"gain\":1,\"cost\":1},\"offHouse\":{\"gain\":1,\"cost\":1},\"acceptLabel\":\"[Accept {deal}]\",\"declineLabel\":\"[Decline]\"}");
            write(dir, "gods/tester/deals/trick.json", "{\"id\":\"trick\",\"name\":\"Trick\",\"pitch\":\"{player}?\",\"weight\":1,\"deceptive\":true,"
                    + "\"gain\":[{\"type\":\"item\",\"item\":\"minecraft:emerald\",\"amount\":70},{\"type\":\"max_health\",\"amount\":4}],"
                    + "\"cost\":[{\"type\":\"levels\",\"amount\":3}],\"hiddenCost\":[{\"type\":\"max_health\",\"amount\":2}],\"durationSeconds\":60}");
            write(dir, "gods/tester/requests/tax.json", "{\"id\":\"tax\",\"name\":\"Tax\",\"text\":\"Pay\",\"reason\":\"impatience\",\"weight\":1,\"item\":\"minecraft:bread\","
                    + "\"amount\":8,\"penalty\":[{\"type\":\"debt\",\"amount\":5},{\"type\":\"max_health\",\"amount\":2}],\"penaltySeconds\":864000}");
            write(dir, "gods/daily/god.json", "{\"id\":\"daily\",\"name\":\"Daily\",\"color\":\"gold\",\"house\":\"h\","
                    + "\"homeHouse\":{\"gain\":1,\"cost\":1},\"offHouse\":{\"gain\":1,\"cost\":1},\"acceptLabel\":\"Yes\",\"declineLabel\":\"No\"}");
            for (String deal : List.of("first", "second"))
                write(dir, "gods/daily/deals/" + deal + ".json", "{\"id\":\"" + deal + "\",\"name\":\"" + deal + "\",\"pitch\":\"?\",\"weight\":1,"
                        + "\"gain\":[{\"type\":\"levels\",\"amount\":1}],\"cost\":[{\"type\":\"effect\",\"effect\":\"minecraft:weakness\",\"amount\":1,\"seconds\":5}]}");
            write(dir, "gods/lender/god.json", "{\"id\":\"lender\",\"name\":\"Lender\",\"color\":\"gold\",\"house\":\"h\","
                    + "\"homeHouse\":{\"gain\":1,\"cost\":1},\"offHouse\":{\"gain\":1,\"cost\":1},\"acceptLabel\":\"Yes\",\"declineLabel\":\"No\","
                    + "\"debtLimit\":{\"cap\":3,\"lockoutStep\":1,\"penalty\":[{\"type\":\"max_health\",\"amount\":2}]},"
                    + "\"tithe\":{\"item\":\"minecraft:bread\",\"amount\":4,\"debt\":2}}");
            write(dir, "gods/lender/deals/loan.json", "{\"id\":\"loan\",\"name\":\"Loan\",\"pitch\":\"?\",\"weight\":1,\"gain\":[{\"type\":\"levels\",\"amount\":1}],"
                    + "\"cost\":[{\"type\":\"debt\",\"amount\":4},{\"type\":\"effect\",\"effect\":\"minecraft:weakness\",\"amount\":1,\"seconds\":600}]}");
            GodsService service = new GodsService(new GodsConfigLoader(GodsModule::isKnownItem, GodsModule::isKnownEffect), new NoTeams(), (player, stage) -> false, now::get, new Random(1), screens);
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
