package com.helianthus.gods;

import com.helianthus.core.time.Clock;
import com.helianthus.gods.config.Effect;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodsSettings;
import com.helianthus.gods.config.RequestDef;
import com.helianthus.gods.rule.DealRules;
import com.helianthus.gods.rule.DealText;
import com.helianthus.gods.rule.WeightedPicker;
import com.helianthus.gods.state.GlobalRequest;
import com.helianthus.gods.state.GodsSavedData;
import com.helianthus.gods.state.PendingPenalty;
import com.helianthus.gods.state.PlayerGodState;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;
import java.util.random.RandomGenerator;
import java.util.stream.Stream;

/**
 * The rare requests of a god to the whole server. At most one runs at a time. Everything but the boss bar is in the saved
 * data, and the deadline is a real time, so it also passes while the server is off. Runs on the server thread only.
 */
public final class GlobalRequests
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long HOUR = Duration.ofHours(1).toMillis();
    private static final long DAY = Duration.ofDays(1).toMillis();

    private record Candidate(God god, RequestDef def)
    {
    }

    private final GodsService service;
    private final Clock clock;
    private final RandomGenerator random;
    private final ToIntFunction<MinecraftServer> unlockedStages;
    private ServerBossEvent bar;

    public GlobalRequests(GodsService service, Clock clock, RandomGenerator random, ToIntFunction<MinecraftServer> unlockedStages)
    {
        this.service = service;
        this.clock = clock;
        this.random = random;
        this.unlockedStages = unlockedStages;
    }

    public void tick(MinecraftServer server)
    {
        tick(server, server.getPlayerList().getPlayers());
    }

    public void tick(MinecraftServer server, List<ServerPlayer> online)
    {
        GodsSavedData data = GodsSavedData.get(server);
        long now = clock.nowEpochMs();
        data.stagesSince(unlockedStages.applyAsInt(server), now);
        GlobalRequest request = data.request();
        if (request == null)
            roll(server, data, online, now);
        else if (now >= request.deadlineEpochMs())
            fail(server, data, request);
        updateBar(server, online);
        online.forEach(this::deliver);
    }

    // An operator starts a request, also during the cooldown, which then starts over. A null god means any.
    // Returns what is wrong, or nothing
    public Optional<String> trigger(MinecraftServer server, String godId, String by)
    {
        if (GodsSavedData.get(server).request() != null)
            return Optional.of("A global request is already running");
        List<Candidate> candidates = candidates().stream().filter(candidate -> godId == null || candidate.god().id().equals(godId)).toList();
        if (candidates.isEmpty())
            return Optional.of(godId == null ? "No god has a global request" : "No global request for '" + godId + "'");
        start(server, candidates, by);
        return Optional.empty();
    }

    // Ends the request without a penalty. False when none is running
    public boolean clear(MinecraftServer server, String by)
    {
        GodsSavedData data = GodsSavedData.get(server);
        GlobalRequest request = data.request();
        if (request == null)
            return false;
        end(server, data);
        broadcast(server, request, "takes back the request. Nobody has to pay.");
        log("global_clear", request, "by=" + by);
        return true;
    }

    // Takes as much of the tribute as the player carries
    public boolean contribute(ServerPlayer player)
    {
        GodsSavedData data = GodsSavedData.get(player.server);
        GlobalRequest request = data.request();
        if (request == null || clock.nowEpochMs() >= request.deadlineEpochMs())
        {
            service.refreshScreen(player);
            return GodsService.fail(player, "No god is asking for a tribute");
        }
        // The button is on the god screen, so the player opened one at an altar
        if (!service.hasOpenedScreen(player))
            return GodsService.fail(player, "Bring your tribute to a Godly Altar");
        PlayerPurse purse = new PlayerPurse(player);
        int amount = Math.min(purse.count(request.def().item()), request.missing());
        if (amount == 0)
            return GodsService.fail(player, "You carry nothing of " + tribute(request));
        purse.take(request.def().item(), amount);
        GlobalRequest updated = request.give(amount);
        data.setRequest(updated);
        data.addTribute(service.houseKey(player), amount);
        log("global_tribute", updated, "player=" + player.getGameProfile().getName() + " amount=" + amount);
        if (updated.missing() == 0)
        {
            end(player.server, data);
            broadcast(player.server, updated, "is satisfied. The tribute is complete and the server is safe.");
            log("global_complete", updated, "fulfilled");
        }
        // Only every quarter, so many small hand-ins do not flood the chat
        else if (quarter(updated) > quarter(request))
            broadcast(player.server, updated, "has received " + updated.given() + " of " + tribute(updated) + ".");
        service.refreshScreen(player);
        updateBar(player.server);
        return true;
    }

    // Penalties wait in the saved data until the player is online and alive
    public void deliver(ServerPlayer player)
    {
        GodsSavedData data = GodsSavedData.get(player.server);
        PlayerGodState state = data.player(player.getUUID());
        if (!player.isAlive() || state.penalties().isEmpty())
            return;
        for (PendingPenalty penalty : state.takePenalties())
        {
            DealRules.punish(penalty.god(), penalty.def().name(), penalty.def().penalty(), penalty.def().penaltySeconds(), state, new PlayerPurse(player), clock.nowEpochMs());
            player.sendSystemMessage(name(penalty.god()).append(Component.literal("makes you pay for the missed tribute: "
                    + DealText.join(penalty.def().penalty())).withStyle(ChatFormatting.RED)));
            LOGGER.info("[helianthus/gods] event=global_penalty player={} uuid={} god={} request={}",
                    player.getGameProfile().getName(), player.getUUID(), penalty.god(), penalty.def().id());
        }
        data.setDirty();
        service.syncHealth(player);
        service.syncEffects(player);
        service.refreshScreen(player);
    }

    public List<String> statusLines(MinecraftServer server)
    {
        GodsSavedData data = GodsSavedData.get(server);
        long now = clock.nowEpochMs();
        GlobalRequest request = data.request();
        if (request != null)
            return List.of("Request: " + request.god() + "/" + request.def().id() + " (" + request.def().reason() + ")",
                    "Tribute: " + request.given() + " of " + tribute(request),
                    "Time left: " + time(request.deadlineEpochMs() - now) + ", boss bar " + (showsBar() ? "shown" : "hidden"),
                    "Penalty: " + DealText.join(request.def().penalty()));
        long wait = cooldownEnd(data) - now;
        return List.of("No global request", wait > 0 ? "Cooldown: " + time(wait) : "The next one can start at any hour");
    }

    public boolean showsBar()
    {
        return bar != null;
    }

    // The bar belongs to a server that is gone
    void forgetBar()
    {
        bar = null;
    }

    private void roll(MinecraftServer server, GodsSavedData data, List<ServerPlayer> online, long now)
    {
        if (now < data.nextRollEpochMs() || online.isEmpty())
            return;
        data.setNextRoll(now + HOUR);
        if (now < cooldownEnd(data) || random.nextDouble() >= service.config().settings().globalChancePerHour())
            return;
        List<Candidate> candidates = candidates().stream().filter(candidate -> hasReason(server, data, candidate, online, now)).toList();
        if (!candidates.isEmpty())
            start(server, candidates, "roll");
    }

    private boolean hasReason(MinecraftServer server, GodsSavedData data, Candidate candidate, List<ServerPlayer> online, long now)
    {
        return switch (candidate.def().reason())
        {
            case RequestDef.DEBT -> 2 * online.stream().filter(player -> data.player(player.getUUID()).debt(candidate.god().id()) > 0).count() >= online.size();
            case RequestDef.STALLED -> now - data.stagesSince(unlockedStages.applyAsInt(server), now) >= service.config().settings().globalStalledDays() * DAY;
            default -> true;
        };
    }

    private List<Candidate> candidates()
    {
        return service.config().gods().stream().flatMap(god -> god.requests().stream().map(def -> new Candidate(god, def))).toList();
    }

    private void start(MinecraftServer server, List<Candidate> candidates, String by)
    {
        GodsSettings settings = service.config().settings();
        GodsSavedData data = GodsSavedData.get(server);
        long now = clock.nowEpochMs();
        Candidate chosen = WeightedPicker.pick(candidates, candidate -> candidate.def().weight(), random).orElseThrow();
        // Online players count even if they were not written down yet
        int players = Math.max(server.getPlayerList().getPlayerCount(), data.playersSince(now - settings.globalActiveDays() * DAY));
        GlobalRequest request = new GlobalRequest(chosen.god().id(), chosen.def().forPlayers(players), 0, now,
                now + settings.globalBossBarHours() * HOUR, now + settings.globalDeadlineHours() * HOUR);
        data.setRequest(request);
        data.setLastRequest(now);
        broadcast(server, request, request.def().text());
        broadcast(server, request, "demands " + tribute(request) + " from all of you within " + time(request.deadlineEpochMs() - now)
                + ". Hand it in at any Godly Altar. Otherwise everyone pays: " + DealText.join(request.def().penalty()));
        log("global_start", request, "by=" + by + " reason=" + request.def().reason() + " players=" + players);
        updateBar(server);
    }

    private void fail(MinecraftServer server, GodsSavedData data, GlobalRequest request)
    {
        end(server, data);
        Set<UUID> players = everyone(server, data);
        players.forEach(id -> data.player(id).addPenalty(new PendingPenalty(request.god(), request.def())));
        data.setDirty();
        broadcast(server, request, "did not get the tribute in time. Everyone pays, also those who are away.");
        log("global_failed", request, "players=" + players.size());
    }

    private void end(MinecraftServer server, GodsSavedData data)
    {
        data.setRequest(null);
        updateBar(server);
    }

    // The player files also name those who never met a god
    private static Set<UUID> everyone(MinecraftServer server, GodsSavedData data)
    {
        Set<UUID> ids = new HashSet<>(data.knownPlayers());
        server.getPlayerList().getPlayers().forEach(player -> ids.add(player.getUUID()));
        Path folder = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
        if (!Files.isDirectory(folder))
            return ids;
        try (Stream<Path> files = Files.list(folder))
        {
            files.map(file -> file.getFileName().toString()).filter(name -> name.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.dat"))
                    .forEach(name -> ids.add(UUID.fromString(name.substring(0, name.length() - 4))));
        }
        catch (IOException e)
        {
            LOGGER.error("[helianthus/gods] Could not list the player files, only players known to the gods are punished", e);
        }
        return ids;
    }

    private void updateBar(MinecraftServer server)
    {
        updateBar(server, server.getPlayerList().getPlayers());
    }

    private void updateBar(MinecraftServer server, List<ServerPlayer> online)
    {
        GlobalRequest request = GodsSavedData.get(server).request();
        long now = clock.nowEpochMs();
        if (request == null || now >= request.barUntilEpochMs())
        {
            if (bar != null)
                bar.removeAllPlayers();
            bar = null;
            return;
        }
        Component title = name(request.god()).append(Component.literal(request.given() + " of " + tribute(request) + ", "
                + time(request.deadlineEpochMs() - now) + " left").withStyle(ChatFormatting.WHITE));
        if (bar == null)
            bar = new ServerBossEvent(title, BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_12);
        bar.setName(title);
        bar.setProgress((float) request.given() / request.def().amount());
        // A respawned player is a new object on the same connection, so the old one has to go first
        new ArrayList<>(bar.getPlayers()).stream().filter(player -> !online.contains(player)).forEach(bar::removePlayer);
        online.forEach(bar::addPlayer);
    }

    private long cooldownEnd(GodsSavedData data)
    {
        return data.lastRequestEpochMs() == 0 ? 0 : data.lastRequestEpochMs() + service.config().settings().globalCooldownDays() * DAY;
    }

    private void broadcast(MinecraftServer server, GlobalRequest request, String text)
    {
        server.getPlayerList().broadcastSystemMessage(name(request.god()).append(Component.literal(text).withStyle(ChatFormatting.WHITE)), false);
    }

    private MutableComponent name(String godId)
    {
        return service.config().god(godId)
                .map(god -> Component.literal(god.def().name() + ": ").withStyle(ChatFormatting.getByName(god.def().color())))
                .orElseGet(() -> Component.literal(godId + ": "));
    }

    private static String tribute(GlobalRequest request)
    {
        return DealText.describe(new Effect(Effect.ITEM, request.def().amount(), request.def().item()));
    }

    private static int quarter(GlobalRequest request)
    {
        return request.given() * 4 / request.def().amount();
    }

    // Rounded up, so the last minute is not shown as 0
    private static String time(long millis)
    {
        long minutes = (Math.max(0, millis) + 59_999) / 60_000;
        return minutes / 60 + "h " + minutes % 60 + "m";
    }

    private static void log(String event, GlobalRequest request, String detail)
    {
        LOGGER.info("[helianthus/gods] event={} god={} request={} given={}/{} {}", event, request.god(), request.def().id(),
                request.given(), request.def().amount(), detail);
    }
}
