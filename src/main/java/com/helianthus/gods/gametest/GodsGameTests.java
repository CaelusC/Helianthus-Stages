package com.helianthus.gods.gametest;

import com.helianthus.core.bridge.TeamBridge;
import com.helianthus.gods.GodsModule;
import com.helianthus.gods.GodsService;
import com.helianthus.gods.config.GodsConfigLoader;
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
        GodsService service = service(now);
        FakePlayer player = player(helper, UUID.randomUUID());
        GodsSavedData data = GodsSavedData.get(player.server);
        PlayerGodState state = data.player(player.getUUID());
        player.giveExperienceLevels(5);

        helper.assertTrue(service.speak(player, "tester"), "no offer was made");
        helper.assertTrue(!service.accept(player, "stale"), "a wrong token was accepted");
        String token = service.openToken(player).orElseThrow();
        helper.assertTrue(service.accept(player, token), "the offer was not accepted");
        helper.assertTrue(!service.accept(player, token), "the offer was accepted twice");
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
        data.forget(player.getUUID());
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void bundledConfigLoadsWithRealItemsAndReloads(GameTestHelper helper)
    {
        var server = helper.getLevel().getServer();
        helper.assertTrue(server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "god reload") == 1, "/god reload failed");
        helper.succeed();
    }

    private static GodsService service(AtomicLong now) throws IOException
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
            GodsService service = new GodsService(new GodsConfigLoader(GodsModule::isKnownItem), new NoTeams(), now::get, new Random(1));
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
