package com.helianthus.gods;

import com.helianthus.core.bridge.TeamBridge;
import com.helianthus.core.bridge.TeamMatcher;
import com.helianthus.core.text.Placeholders;
import com.helianthus.core.time.Clock;
import com.helianthus.gods.config.EventDef;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodsConfig;
import com.helianthus.gods.config.GodsConfigLoader;
import com.helianthus.gods.config.HouseDef;
import com.helianthus.gods.config.LineDef;
import com.helianthus.gods.rule.DealRules;
import com.helianthus.gods.rule.DealText;
import com.helianthus.gods.rule.Quote;
import com.helianthus.gods.rule.WeightedPicker;
import com.helianthus.gods.state.ActiveDeal;
import com.helianthus.gods.state.GodsSavedData;
import com.helianthus.gods.state.PlayerGodState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.level.ServerPlayer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.random.RandomGenerator;

// Connects the rules to live players. Runs on the server thread only.
public final class GodsService
{
    // Open offers are not saved; after a restart the god simply has to be asked again
    private record Offer(String token, God god, Quote quote, long expiresAtEpochMs)
    {
    }

    private record Candidate(God god, EventDef event)
    {
    }

    private final GodsConfigLoader loader;
    private final TeamBridge<ServerPlayer> teams;
    private final Clock clock;
    private final RandomGenerator random;
    private final Map<UUID, Offer> offers = new HashMap<>();

    public GodsService(GodsConfigLoader loader, TeamBridge<ServerPlayer> teams, Clock clock, RandomGenerator random)
    {
        this.loader = loader;
        this.teams = teams;
        this.clock = clock;
        this.random = random;
    }

    public GodsConfig config()
    {
        return loader.get();
    }

    public List<String> reload(Path directory)
    {
        List<String> errors = loader.reload(directory);
        if (errors.isEmpty())
            offers.clear();
        return errors;
    }

    // The player asks a god for a deal
    public boolean speak(ServerPlayer player, String godId)
    {
        Optional<God> god = config().god(godId);
        if (god.isEmpty())
            return fail(player, "Unknown god '" + godId + "'");
        Offer open = openOffer(player);
        if (open != null && open.god().id().equals(godId))
        {
            show(player, open);
            return true;
        }
        if (state(player).onCooldown(offerKey(god.get()), clock.nowEpochMs()))
        {
            say(player, god.get(), LineDef.NO_OFFER, null);
            return false;
        }
        say(player, god.get(), LineDef.GREET, null);
        return offer(player, god.get());
    }

    public boolean accept(ServerPlayer player, String token)
    {
        Offer offer = offerFor(player, token);
        if (offer == null)
            return fail(player, "That offer is no longer open");
        PlayerGodState state = state(player);
        PlayerPurse purse = new PlayerPurse(player);
        Optional<String> refusal = DealRules.refusal(offer.quote(), state, purse);
        if (refusal.isPresent())
            return fail(player, refusal.get());

        offers.remove(player.getUUID());
        DealRules.apply(offer.quote(), state, purse, clock.nowEpochMs());
        data(player).setDirty();
        syncHealth(player);
        say(player, offer.god(), LineDef.ACCEPT, offer.quote());
        return true;
    }

    public boolean decline(ServerPlayer player, String token)
    {
        Offer offer = offerFor(player, token);
        if (offer == null)
            return fail(player, "That offer is no longer open");
        offers.remove(player.getUUID());
        say(player, offer.god(), LineDef.DECLINE, offer.quote());
        return true;
    }

    // The token of the open offer, which is what the chat options send back
    public Optional<String> openToken(ServerPlayer player)
    {
        return Optional.ofNullable(openOffer(player)).map(Offer::token);
    }

    // At most one god reacts to a trigger, so several matching events do not flood the chat
    public void trigger(ServerPlayer player, String trigger)
    {
        trigger(player, trigger, config().gods());
    }

    private void trigger(ServerPlayer player, String trigger, List<God> gods)
    {
        long now = clock.nowEpochMs();
        PlayerGodState state = state(player);
        String house = houseId(player);
        List<Candidate> candidates = new ArrayList<>();
        for (God god : gods)
            for (EventDef event : god.events())
                if (event.on().equals(trigger) && DealRules.matches(event.when(), god, house, state)
                        && !state.onCooldown(eventKey(god, event), now) && random.nextDouble() < event.chance())
                    candidates.add(new Candidate(god, event));
        WeightedPicker.pick(candidates, candidate -> 1, random).ifPresent(chosen -> {
            God god = chosen.god();
            EventDef event = chosen.event();
            state.startCooldown(eventKey(god, event), now, event.cooldownSeconds());
            data(player).setDirty();
            String text = format(player, god, event.text(), null);
            if (event.display().equals(EventDef.TITLE))
                player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(text).withStyle(color(god))));
            else
                sendLine(player, god, text);
            if (event.offer() && openOffer(player) == null && !state.onCooldown(offerKey(god), now))
                offer(player, god);
        });
    }

    public void expireDeals(ServerPlayer player)
    {
        List<ActiveDeal> expired = state(player).expire(clock.nowEpochMs());
        if (expired.isEmpty())
            return;
        data(player).setDirty();
        syncHealth(player);
        // Only a god whose own deal ran out has something to say
        trigger(player, EventDef.DEAL_EXPIRED, config().gods().stream()
                .filter(god -> expired.stream().anyMatch(deal -> deal.god().equals(god.id()))).toList());
    }

    public void syncHealth(ServerPlayer player)
    {
        MaxHealthModifier.apply(player, state(player).healthDelta());
    }

    void forgetOffers()
    {
        offers.clear();
    }

    public List<String> statusLines(ServerPlayer player)
    {
        PlayerGodState state = state(player);
        List<String> lines = new ArrayList<>();
        lines.add("House: " + house(player).map(HouseDef::name).orElse("none"));
        for (God god : config().gods())
            lines.add(god.def().name() + " (" + god.id() + "): " + state.debt(god.id()) + " debt");
        for (ActiveDeal deal : state.activeDeals())
            lines.add("Active: " + deal.god() + "/" + deal.deal() + ", " + secondsLeft(deal.expiresAtEpochMs()) + "s left");
        return lines;
    }

    // Includes what the player is not told
    public List<String> debugLines(ServerPlayer player)
    {
        PlayerGodState state = state(player);
        List<String> lines = new ArrayList<>(statusLines(player));
        lines.add("Saved debts: " + state.debts());
        lines.add("Flags: " + state.flags());
        lines.add("Max health change: " + state.healthDelta() + " (permanent " + state.permanentHealth() + ")");
        state.cooldowns().forEach((key, until) -> lines.add("Cooldown " + key + ": " + secondsLeft(until) + "s"));
        Offer offer = openOffer(player);
        if (offer != null)
            lines.add("Open offer: " + offer.god().id() + "/" + offer.quote().deal().id() + ": " + DealText.debugLine(offer.quote()));
        return lines;
    }

    private boolean offer(ServerPlayer player, God god)
    {
        long now = clock.nowEpochMs();
        PlayerGodState state = state(player);
        String house = houseId(player);
        var deal = WeightedPicker.pick(DealRules.available(god, house, state, now), option -> option.weight(), random);
        if (deal.isEmpty())
        {
            say(player, god, LineDef.NO_OFFER, null);
            return false;
        }
        String token = Long.toHexString(random.nextLong());
        Offer offer = new Offer(token, god, DealRules.quote(god, deal.get(), house), now + god.def().offerExpirySeconds() * 1000L);
        offers.put(player.getUUID(), offer);
        state.startCooldown(offerKey(god), now, god.def().offerCooldownSeconds());
        data(player).setDirty();
        show(player, offer);
        return true;
    }

    private void show(ServerPlayer player, Offer offer)
    {
        God god = offer.god();
        Quote quote = offer.quote();
        sendLine(player, god, format(player, god, quote.deal().pitch(), quote));
        player.sendSystemMessage(Component.literal(DealText.gainLine(quote)).withStyle(ChatFormatting.WHITE));
        player.sendSystemMessage(Component.literal(DealText.costLine(quote)).withStyle(ChatFormatting.GRAY));
        player.sendSystemMessage(option(format(player, god, god.def().acceptLabel(), quote), ChatFormatting.GREEN, "/god accept " + offer.token())
                .append(" ")
                .append(option(format(player, god, god.def().declineLabel(), quote), ChatFormatting.RED, "/god decline " + offer.token())));
    }

    private static MutableComponent option(String label, ChatFormatting color, String command)
    {
        return Component.literal(label).withStyle(style -> style.withColor(color).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    private void say(ServerPlayer player, God god, String trigger, Quote quote)
    {
        PlayerGodState state = state(player);
        String house = houseId(player);
        List<LineDef> lines = god.lines().stream()
                .filter(line -> line.on().equals(trigger) && DealRules.matches(line.when(), god, house, state)).toList();
        WeightedPicker.pick(lines, LineDef::weight, random).ifPresent(line -> sendLine(player, god, format(player, god, line.text(), quote)));
    }

    private static void sendLine(ServerPlayer player, God god, String text)
    {
        player.sendSystemMessage(Component.literal(god.def().name() + ": ").withStyle(color(god))
                .append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    // {debt_total} is what the player owes to the god that is speaking
    private String format(ServerPlayer player, God god, String template, Quote quote)
    {
        Map<String, Object> values = new HashMap<>();
        values.put(Placeholders.PLAYER, player.getGameProfile().getName());
        values.put(Placeholders.HOUSE, house(player).map(HouseDef::name).orElse("no house"));
        values.put(Placeholders.GOD, god.def().name());
        values.put(Placeholders.DEBT_TOTAL, state(player).debt(god.id()));
        if (quote != null)
            values.put(Placeholders.DEAL, quote.deal().name());
        return Placeholders.format(template, values);
    }

    private Offer offerFor(ServerPlayer player, String token)
    {
        Offer offer = openOffer(player);
        return offer != null && offer.token().equals(token) ? offer : null;
    }

    private Offer openOffer(ServerPlayer player)
    {
        Offer offer = offers.get(player.getUUID());
        if (offer == null || offer.expiresAtEpochMs() > clock.nowEpochMs())
            return offer;
        offers.remove(player.getUUID());
        return null;
    }

    private Optional<HouseDef> house(ServerPlayer player)
    {
        return teams.getTeamShortName(player).flatMap(team -> TeamMatcher.find(config().houses(), HouseDef::team, team));
    }

    private String houseId(ServerPlayer player)
    {
        return house(player).map(HouseDef::id).orElse(null);
    }

    private long secondsLeft(long untilEpochMs)
    {
        return Math.max(0, (untilEpochMs - clock.nowEpochMs() + 999) / 1000);
    }

    private static boolean fail(ServerPlayer player, String message)
    {
        player.sendSystemMessage(Component.literal(message).withStyle(ChatFormatting.RED));
        return false;
    }

    private static GodsSavedData data(ServerPlayer player)
    {
        return GodsSavedData.get(player.server);
    }

    private static PlayerGodState state(ServerPlayer player)
    {
        return data(player).player(player.getUUID());
    }

    private static ChatFormatting color(God god)
    {
        return ChatFormatting.getByName(god.def().color());
    }

    private static String offerKey(God god)
    {
        return "offer:" + god.id();
    }

    private static String eventKey(God god, EventDef event)
    {
        return "event:" + god.id() + "/" + event.id();
    }
}
