package com.helianthus.gods.gametest;

import com.helianthus.core.bridge.TeamBridge;
import com.helianthus.gods.GodScreens;
import com.helianthus.gods.GodsModule;
import com.helianthus.gods.GodsService;
import com.helianthus.gods.config.GodsConfigLoader;
import com.helianthus.gods.rule.GodView;
import com.helianthus.gods.state.GodsSavedData;
import com.helianthus.gods.state.PlayerGodState;
import com.helianthus.stages.HelianthusStages;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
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

    private static GodsService service(AtomicLong now, GodScreens screens) throws IOException
    {
        Path dir = Files.createTempDirectory("helianthus-gods-gametest");
        try
        {
            write(dir, "houses.json", "[{\"id\":\"h\",\"name\":\"H\",\"team\":\"h\"}]");
            write(dir, "gods/tester/god.json", "{\"id\":\"tester\",\"name\":\"Tester\",\"color\":\"gold\",\"house\":\"h\","
                    + "\"homeHouse\":{\"gain\":1,\"cost\":1},\"offHouse\":{\"gain\":1,\"cost\":1},\"offerExpirySeconds\":30,"
                    + "\"acceptLabel\":\"[Accept {deal}]\",\"declineLabel\":\"[Decline]\"}");
            write(dir, "gods/tester/deals/trick.json", "{\"id\":\"trick\",\"name\":\"Trick\",\"pitch\":\"{player}?\",\"weight\":1,\"deceptive\":true,"
                    + "\"gain\":[{\"type\":\"item\",\"item\":\"minecraft:emerald\",\"amount\":70},{\"type\":\"max_health\",\"amount\":4}],"
                    + "\"cost\":[{\"type\":\"levels\",\"amount\":3}],\"hiddenCost\":[{\"type\":\"max_health\",\"amount\":2}],\"durationSeconds\":60}");
            GodsService service = new GodsService(new GodsConfigLoader(GodsModule::isKnownItem), new NoTeams(), now::get, new Random(1), screens);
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
