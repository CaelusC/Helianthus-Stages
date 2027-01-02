package com.helianthus.gods;

import com.helianthus.core.bridge.TeamBridge;
import com.helianthus.core.bridge.TeamMatcher;
import com.helianthus.core.text.Placeholders;
import com.helianthus.core.time.Clock;
import com.helianthus.gods.config.Affix;
import com.helianthus.gods.config.DealDef;
import com.helianthus.gods.config.DebtLimit;
import com.helianthus.gods.config.EventDef;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodsConfig;
import com.helianthus.gods.config.GodsConfigLoader;
import com.helianthus.gods.config.HouseDef;
import com.helianthus.gods.config.LineDef;
import com.helianthus.gods.rule.DailyRotation;
import com.helianthus.gods.rule.DealRules;
import com.helianthus.gods.rule.DealText;
import com.helianthus.gods.rule.DebtRules;
import com.helianthus.gods.rule.DebtTiers;
import com.helianthus.gods.rule.GodHud;
import com.helianthus.gods.rule.GodView;
import com.helianthus.gods.rule.Ledger;
import com.helianthus.gods.rule.OfferBook;
import com.helianthus.gods.rule.Quote;
import com.helianthus.gods.rule.TransferBook;
import com.helianthus.gods.rule.TransferRules;
import com.helianthus.gods.rule.WeightedPicker;
import com.helianthus.gods.state.ActiveDeal;
import com.helianthus.gods.state.Curse;
import com.helianthus.gods.state.DailyPool;
import com.helianthus.gods.state.DebtClock;
import com.helianthus.gods.state.GodsSavedData;
import com.helianthus.gods.state.PlayerGodState;
import com.helianthus.gods.state.TimedEffect;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;
import java.util.stream.Stream;

// Connects the rules to live players. Runs on the server thread only.
public final class GodsService
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final long SEEN_INTERVAL_MS = 3_600_000L;
    private static final long LEDGER_CACHE_MS = 10_000L;

    private record Candidate(God god, EventDef event)
    {
    }

    private final GodsConfigLoader loader;
    private final TeamBridge<ServerPlayer> teams;
    private final BiPredicate<ServerPlayer, String> stages;
    private final Clock clock;
    private final RandomGenerator random;
    private final GodScreens screens;
    private final OfferBook offers;
    private final TransferBook transfers;
    // The god each player last opened the screen for, which is the one to show when something changes
    private final Map<UUID, String> viewedGods = new HashMap<>();
    private final Map<UUID, GodHud> shownHuds = new HashMap<>();
    private Ledger ledger;
    private long ledgerUntilEpochMs;

    // stages tells whether the player's server has a stage
    public GodsService(GodsConfigLoader loader, TeamBridge<ServerPlayer> teams, BiPredicate<ServerPlayer, String> stages, Clock clock,
                       RandomGenerator random, GodScreens screens)
    {
        this.loader = loader;
        this.teams = teams;
        this.stages = stages;
        this.clock = clock;
        this.random = random;
        this.screens = screens;
        this.offers = new OfferBook(clock);
        this.transfers = new TransferBook(clock);
    }

    public GodsConfig config()
    {
        return loader.get();
    }

    public List<String> reload(Path directory)
    {
        List<String> errors = loader.reload(directory);
        if (errors.isEmpty())
        {
            offers.clear();
            transfers.clear();
            ledger = null;
        }
        return errors;
    }

    // The player asks a god for a deal. Quiet means that only the screen answers, not the chat
    public boolean speak(ServerPlayer player, String godId, boolean quiet)
    {
        Optional<God> god = config().god(godId);
        if (god.isEmpty())
            return fail(player, "Unknown god '" + godId + "'");
        OfferBook.Offer open = openOffer(player);
        if (open != null && open.god().id().equals(godId))
        {
            if (!quiet)
                show(player, open);
            openScreen(player, godId, GodView.Notice.OFFERED);
            return true;
        }
        if (DebtRules.isLockedOut(god.get(), state(player)))
        {
            if (!quiet)
                fail(player, god.get().def().name() + " makes no deals until you have paid enough of your debt");
            openScreen(player, godId, GodView.Notice.LOCKED);
            return false;
        }
        boolean offered = !state(player).onCooldown(offerKey(god.get()), clock.nowEpochMs()) && offer(player, god.get(), quiet);
        if (!offered && !quiet)
            say(player, god.get(), LineDef.NO_OFFER, null);
        openScreen(player, godId, offered ? GodView.Notice.OFFERED : GodView.Notice.NO_OFFER);
        return offered;
    }

    public boolean accept(ServerPlayer player, String token)
    {
        OfferBook.Offer offer = offerFor(player, token);
        if (offer == null)
            return offerClosed(player);
        PlayerGodState state = state(player);
        String dealId = offer.quote().deal().id();
        if (state.hasClaimed(offer.god().id(), dealId))
        {
            offers.close(player.getUUID());
            logDuplicate(player, offer.god(), dealId, "accept");
            return offerClosed(player);
        }
        PlayerPurse purse = new PlayerPurse(player);
        Optional<String> refusal = DealRules.refusal(offer.quote(), state, purse);
        if (refusal.isPresent())
        {
            screens.show(player, view(player, offer.god().id(), GodView.Notice.REFUSED, refusal.get()), false);
            return fail(player, refusal.get());
        }

        offers.close(player.getUUID());
        DealRules.apply(offer.quote(), state, purse, clock.nowEpochMs());
        endVisit(player, offer);
        data(player).setDirty();
        updateCurse(player);
        syncHealth(player);
        syncEffects(player);
        if (!offer.quiet())
            say(player, offer.god(), LineDef.ACCEPT, offer.quote());
        screens.show(player, view(player, offer.god().id(), GodView.Notice.ACCEPTED, ""), false);
        return true;
    }

    public boolean decline(ServerPlayer player, String token)
    {
        OfferBook.Offer offer = offerFor(player, token);
        if (offer == null)
            return offerClosed(player);
        offers.close(player.getUUID());
        endVisit(player, offer);
        if (!offer.quiet())
            say(player, offer.god(), LineDef.DECLINE, offer.quote());
        screens.show(player, view(player, offer.god().id(), GodView.Notice.DECLINED, ""), false);
        return true;
    }

    // The token of the open offer, which is what the chat options send back
    public Optional<String> openToken(ServerPlayer player)
    {
        return Optional.ofNullable(openOffer(player)).map(OfferBook.Offer::token);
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
                if (event.on().equals(trigger) && DealRules.matches(event.when(), god, house, state, hasStage(player))
                        && !state.onCooldown(eventKey(god, event), now) && random.nextDouble() < event.chance())
                {
                    // Dropped with its text, which would announce an offer that never comes
                    if (event.offer() && config().settings().requireAltarForGods())
                        LOGGER.info("[helianthus/gods] event=suppressed player={} uuid={} god={} at={} detail=altar_required",
                                player.getGameProfile().getName(), player.getUUID(), god.id(), trigger);
                    else
                        candidates.add(new Candidate(god, event));
                }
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
            {
                if (offer(player, god, false))
                    refreshScreen(player, GodView.Notice.OFFERED);
            }
        });
    }

    // Once a second for everyone online
    public void tick(ServerPlayer player)
    {
        PlayerGodState state = state(player);
        long now = clock.nowEpochMs();
        String house = houseKey(player);
        // An hour is exact enough to count active players, and keeps the file from being written all the time
        String name = player.getGameProfile().getName();
        if (!house.equals(state.house()) || !name.equals(state.name()) || now - state.lastSeenEpochMs() >= SEEN_INTERVAL_MS)
        {
            state.setHouse(house);
            state.setName(name);
            state.setLastSeen(now);
            data(player).setDirty();
        }
        expireDeals(player);
        // The dead pay when they are back
        if (player.isAlive())
        {
            config().gods().forEach(god -> checkDebt(player, god));
            updateCurse(player);
            syncEffects(player);
            CurseEffects.applySpeed(player);
            CurseEffects.tick(player);
        }
        GodHud hud = GodHud.of(config(), state, Optional.ofNullable(data(player).request()), now);
        if (!hud.equals(shownHuds.getOrDefault(player.getUUID(), GodHud.EMPTY)))
        {
            shownHuds.put(player.getUUID(), hud);
            screens.showHud(player, hud.withDurations(now));
        }
    }

    private void checkDebt(ServerPlayer player, God god)
    {
        PlayerGodState state = state(player);
        DebtClock before = state.debtClock(god.id());
        Optional<DebtRules.Strike> strike = DebtRules.update(god, state, new PlayerPurse(player), clock.nowEpochMs());
        if (!Objects.equals(before, state.debtClock(god.id())))
            data(player).setDirty();
        if (strike.isEmpty())
            return;
        boolean locked = DebtRules.isLockedOut(god, state);
        OfferBook.Offer open = openOffer(player);
        if (locked && open != null && open.god().id().equals(god.id()))
            offers.close(player.getUUID());
        List<String> parts = new ArrayList<>();
        if (strike.get().interest() > 0)
            parts.add(strike.get().interest() + " more debt");
        if (!strike.get().penalty().isEmpty())
            parts.add(DealText.join(strike.get().penalty()));
        if (locked)
            parts.add("no more deals");
        sendLine(player, god, "You owe me too much, or for too long. The price: " + (parts.isEmpty() ? "my patience" : String.join(", ", parts))
                + ". Pay me back at my altar.");
        LOGGER.info("[helianthus/gods] event=debt_penalty player={} uuid={} god={} debt={} step={} locked={}",
                player.getGameProfile().getName(), player.getUUID(), god.id(), state.debt(god.id()), state.debtClock(god.id()).step(), locked);
        syncHealth(player);
        refreshScreen(player, GodView.Notice.NONE);
    }

    // Puts the player into the debt tier that fits now, and gives out the affixes of the day
    private void updateCurse(ServerPlayer player)
    {
        PlayerGodState state = state(player);
        DebtTiers.Update update = DebtTiers.update(config(), player.getUUID(), state, clock.nowEpochMs());
        if (!update.changed())
            return;
        data(player).setDirty();
        syncHealth(player);
        OfferBook.Offer open = openOffer(player);
        if (open != null && DebtRules.isLockedOut(open.god(), state))
            offers.close(player.getUUID());
        Curse curse = update.after();
        if (update.interest() > 0)
        {
            player.sendSystemMessage(Component.literal(curse.name() + ": " + update.interest() + " more debt for another day").withStyle(ChatFormatting.DARK_RED));
            LOGGER.info("[helianthus/gods] event=tier_interest player={} uuid={} interest={} debt={}",
                    player.getGameProfile().getName(), player.getUUID(), update.interest(), DebtTiers.total(config(), state));
        }
        if (update.before().tier() != curse.tier())
        {
            // Above the hotbar, so it is gone after a moment
            player.displayClientMessage(Component.literal(curse.tier() == 0 ? "Your debts no longer weigh on you" : "Your debts mark you: " + curse.name())
                    .withStyle(curse.tier() > update.before().tier() ? ChatFormatting.RED : ChatFormatting.GREEN), true);
            LOGGER.info("[helianthus/gods] event=debt_tier player={} uuid={} from={} to={} debt={} upside={} downside={}",
                    player.getGameProfile().getName(), player.getUUID(), update.before().tier(), curse.tier(), DebtTiers.total(config(), state),
                    Curse.text(curse.upsides()), Curse.text(curse.downsides()));
        }
        refreshScreen(player, GodView.Notice.NONE);
    }

    // After debt was paid or moved, instead of waiting for the next tick
    void debtChanged(ServerPlayer player)
    {
        data(player).setDirty();
        config().gods().forEach(god -> checkDebt(player, god));
        updateCurse(player);
        refreshScreen(player, GodView.Notice.NONE);
    }

    Optional<God> viewedGod(ServerPlayer player)
    {
        return Optional.ofNullable(viewedGods.get(player.getUUID())).flatMap(config()::god);
    }

    TransferBook transfers()
    {
        return transfers;
    }

    // The token of the request that waits for the player's answer
    public Optional<String> transferToken(ServerPlayer player)
    {
        return transfers.incoming(player.getUUID()).map(TransferBook.Transfer::token);
    }

    String newToken()
    {
        return Long.toHexString(random.nextLong());
    }

    // Pays the god whose altar the player opened last. Gives nothing but less debt
    public boolean tithe(ServerPlayer player)
    {
        Optional<God> god = viewedGod(player);
        if (god.isEmpty())
            return fail(player, "Bring your tithe to a Godly Altar");
        PlayerGodState state = state(player);
        Optional<String> refusal = DebtRules.payTithe(god.get(), state, new PlayerPurse(player), config().settings(), clock.nowEpochMs());
        if (refusal.isPresent())
            return fail(player, refusal.get());
        LOGGER.info("[helianthus/gods] event=tithe player={} uuid={} god={} debt={} surcharge={}",
                player.getGameProfile().getName(), player.getUUID(), god.get().id(), state.debt(god.get().id()),
                DebtRules.surcharge(god.get(), state, clock.nowEpochMs()));
        debtChanged(player);
        return true;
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
        refreshScreen(player, GodView.Notice.NONE);
    }

    public void syncHealth(ServerPlayer player)
    {
        MaxHealthModifier.apply(player, state(player).healthDelta());
        CurseEffects.applySpeed(player);
    }

    // The saved data decides which debuffs a player has. Death and milk only take the potion effect, so it is put back
    public void syncEffects(ServerPlayer player)
    {
        long now = clock.nowEpochMs();
        PlayerPurse purse = new PlayerPurse(player);
        // Strongest first, so a weaker one that lasts longer waits for its turn
        Set<String> done = new HashSet<>();
        state(player).timedEffects().stream().filter(effect -> effect.expiresAtEpochMs() > now)
                .sorted(Comparator.comparingInt(TimedEffect::level).reversed())
                .filter(effect -> done.add(effect.effect()))
                .forEach(effect -> purse.keepEffect(effect.effect(), effect.level(), (int) secondsLeft(effect.expiresAtEpochMs())));
    }

    // After a change that did not come from the player, such as a reload
    public void refreshScreen(ServerPlayer player)
    {
        refreshScreen(player, GodView.Notice.NONE);
    }

    void forgetOffers()
    {
        offers.clear();
        transfers.clear();
        ledger = null;
        viewedGods.clear();
        shownHuds.clear();
    }

    void forgetPlayer(ServerPlayer player)
    {
        shownHuds.remove(player.getUUID());
        viewedGods.remove(player.getUUID());
        transfers.forget(player.getUUID());
    }

    boolean hasOpenedScreen(ServerPlayer player)
    {
        return viewedGods.containsKey(player.getUUID());
    }

    public List<String> statusLines(ServerPlayer player)
    {
        PlayerGodState state = state(player);
        List<String> lines = new ArrayList<>();
        lines.add("House: " + house(player).map(HouseDef::name).orElse("none"));
        for (God god : config().gods())
            lines.add(god.def().name() + " (" + god.id() + "): " + debtLine(god, state));
        Curse curse = state.curse();
        if (curse.tier() > 0)
            lines.add("Tier " + curse.tier() + " (" + curse.name() + "): " + Curse.text(Stream.concat(curse.upsides().stream(), curse.downsides().stream()).toList()));
        for (ActiveDeal deal : state.activeDeals())
            lines.add("Active: " + deal.god() + "/" + deal.deal() + ", " + secondsLeft(deal.expiresAtEpochMs()) + "s left");
        for (TimedEffect effect : state.timedEffects())
            lines.add("Curse: " + effect.effect() + " " + effect.level() + ", " + secondsLeft(effect.expiresAtEpochMs()) + "s left");
        return lines;
    }

    private String debtLine(God god, PlayerGodState state)
    {
        DebtLimit limit = god.def().debtLimit();
        DebtClock debtClock = state.debtClock(god.id());
        if (limit == null || debtClock == null)
            return state.debt(god.id()) + " debt";
        long hours = (secondsLeft(debtClock.sinceEpochMs() + limit.repaymentMs()) + 3599) / 3600;
        return state.debt(god.id()) + " of " + limit.cap() + " debt, " + (hours > 0 ? "due in " + hours + "h" : "overdue")
                + (DebtRules.isLockedOut(god, state) ? ", no deals" : "");
    }

    // Built at most every few seconds, as anyone can click a plaque
    public Ledger ledger(MinecraftServer server)
    {
        long now = clock.nowEpochMs();
        if (ledger == null || now >= ledgerUntilEpochMs || now < ledgerUntilEpochMs - LEDGER_CACHE_MS)
        {
            GodsSavedData data = GodsSavedData.get(server);
            ledger = Ledger.of(config(), data.players(), data.tributes(), (id, state) -> nameOf(server, id, state));
            ledgerUntilEpochMs = now + LEDGER_CACHE_MS;
            data.setForsaken(ledger.forsaken());
        }
        return ledger;
    }

    // Players who were not online since names are saved may still be in the cache of the server
    private static String nameOf(MinecraftServer server, UUID id, PlayerGodState state)
    {
        if (!state.name().isEmpty() || server.getProfileCache() == null)
            return state.name().isEmpty() ? id.toString().substring(0, 8) : state.name();
        return server.getProfileCache().get(id).map(GameProfile::getName).orElse(id.toString().substring(0, 8));
    }

    public void showLedger(ServerPlayer player)
    {
        screens.showLedger(player, ledger(player.server));
    }

    // What each house owes and gave
    public List<String> statsLines(MinecraftServer server)
    {
        List<String> lines = new ArrayList<>();
        lines.add("House: debt / items given to global requests");
        for (Ledger.House house : ledger(server).houses())
            lines.add((house.name().isEmpty() ? "No house" : house.name()) + ": " + house.debt() + " / " + house.tributes());
        return lines;
    }

    // Includes what the player is not told
    public List<String> debugLines(ServerPlayer player)
    {
        PlayerGodState state = state(player);
        List<String> lines = new ArrayList<>(statusLines(player));
        lines.add("Saved debts: " + state.debts());
        lines.add("Flags: " + state.flags());
        lines.add("Claimed deals: " + state.claimed());
        lines.add("Max health change: " + state.healthDelta() + " (permanent " + state.permanentHealth() + ")");
        state.cooldowns().forEach((key, until) -> lines.add("Cooldown " + key + ": " + secondsLeft(until) + "s"));
        OfferBook.Offer offer = openOffer(player);
        if (offer != null)
            lines.add("Open offer: " + offer.god().id() + "/" + offer.quote().deal().id() + ": " + DealText.debugLine(offer.quote()));
        return lines;
    }

    // The first deal of today's pool that fits the player, so asking again after a restart gives the same one
    private boolean offer(ServerPlayer player, God god, boolean quiet)
    {
        PlayerGodState state = state(player);
        String house = houseId(player);
        if (DebtRules.isLockedOut(god, state))
            return false;
        DailyPool pool = pool(player, god);
        List<DealDef> available = DealRules.available(god, house, state, hasStage(player));
        List<DealDef> options = new ArrayList<>();
        for (String id : pool.deals())
        {
            if (state.hasClaimed(god.id(), id))
                logDuplicate(player, god, id, "offer");
            else
                available.stream().filter(option -> option.id().equals(id)).forEach(options::add);
        }
        Optional<DealDef> deal = options.stream().findFirst();
        int rareBonus = state.curse().amount(Affix.RARE_DEALS);
        if (rareBonus > 0)
            deal = WeightedPicker.pick(options, DealRules.rareWeight(god, rareBonus), new Random(DebtTiers.seed(player.getUUID(), pool.fromEpochMs(), god.id())));
        if (deal.isEmpty())
            return false;
        String token = newToken();
        OfferBook.Offer offer = offers.open(player.getUUID(), token, god, DealRules.quote(god, deal.get(), house, state.curse().amount(Affix.DEAL_PAYOUT)), pool.untilEpochMs(), quiet);
        if (!quiet)
        {
            say(player, god, LineDef.GREET, null);
            show(player, offer);
        }
        return true;
    }

    // The pool is the same for everyone and is drawn when the first player asks. Only stages count here, the rest depends on the player
    private DailyPool pool(ServerPlayer player, God god)
    {
        long now = clock.nowEpochMs();
        DailyPool pool = data(player).pool(god.id());
        if (pool != null && pool.covers(now))
            return pool;
        List<DealDef> open = god.deals().stream().filter(deal -> DealRules.stagesMatch(deal.when(), hasStage(player))).toList();
        DailyPool rolled = DailyRotation.roll(open, config().settings(), now, random);
        data(player).setPool(god.id(), rolled);
        LOGGER.info("[helianthus/gods] event=rotation god={} deals={} until={}", god.id(), rolled.deals(), Instant.ofEpochMilli(rolled.untilEpochMs()));
        return rolled;
    }

    // One answer per god until the next rotation
    private void endVisit(ServerPlayer player, OfferBook.Offer offer)
    {
        state(player).setCooldown(offerKey(offer.god()), offer.expiresAtEpochMs());
        data(player).setDirty();
    }

    private static void logDuplicate(ServerPlayer player, God god, String deal, String at)
    {
        LOGGER.info("[helianthus/gods] event=duplicate_deal player={} uuid={} god={} deal={} at={}",
                player.getGameProfile().getName(), player.getUUID(), god.id(), deal, at);
    }

    private void show(ServerPlayer player, OfferBook.Offer offer)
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

    private void openScreen(ServerPlayer player, String godId, GodView.Notice notice)
    {
        viewedGods.put(player.getUUID(), godId);
        screens.show(player, view(player, godId, notice, ""), true);
    }

    private void refreshScreen(ServerPlayer player, GodView.Notice notice)
    {
        String godId = viewedGods.get(player.getUUID());
        if (godId != null)
            screens.show(player, view(player, godId, notice, ""), false);
    }

    private GodView view(ServerPlayer player, String godId, GodView.Notice notice, String detail)
    {
        long now = clock.nowEpochMs();
        Optional<GodView.Offer> offer = offers.current(player.getUUID()).filter(open -> open.god().id().equals(godId))
                .map(open -> GodView.Offer.of(open, format(player, open.god(), open.quote().deal().pitch(), open.quote()),
                        format(player, open.god(), open.god().def().acceptLabel(), open.quote()),
                        format(player, open.god(), open.god().def().declineLabel(), open.quote()), now));
        return GodView.of(godId, notice, detail, offer, config(), state(player),
                Optional.ofNullable(data(player).request()), transfers.incoming(player.getUUID()).map(transfer -> transferView(player.server, transfer, now)), now);
    }

    private GodView.Transfer transferView(MinecraftServer server, TransferBook.Transfer transfer, long now)
    {
        Optional<God> god = config().god(transfer.god());
        DebtLimit limit = god.map(from -> from.def().debtLimit()).orElse(null);
        DebtClock due = GodsSavedData.get(server).player(transfer.from()).debtClock(transfer.god());
        return new GodView.Transfer(transfer.token(), transfer.fromName(), god.map(from -> from.def().name()).orElse(transfer.god()),
                god.map(from -> from.def().color()).orElse("white"), transfer.amount(), TransferRules.added(config().settings().transfer(), transfer.amount()),
                Math.max(0, transfer.expiresAtEpochMs() - now),
                limit == null ? 0 : Math.max(0, (due == null ? now : due.sinceEpochMs()) + limit.repaymentMs() - now));
    }

    static MutableComponent option(String label, ChatFormatting color, String command)
    {
        return Component.literal(label).withStyle(style -> style.withColor(color).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    private void say(ServerPlayer player, God god, String trigger, Quote quote)
    {
        PlayerGodState state = state(player);
        String house = houseId(player);
        List<LineDef> lines = god.lines().stream()
                .filter(line -> line.on().equals(trigger) && DealRules.matches(line.when(), god, house, state, hasStage(player))).toList();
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

    private OfferBook.Offer offerFor(ServerPlayer player, String token)
    {
        return offers.find(player.getUUID(), token).orElse(null);
    }

    private OfferBook.Offer openOffer(ServerPlayer player)
    {
        return offers.current(player.getUUID()).orElse(null);
    }

    private Optional<HouseDef> house(ServerPlayer player)
    {
        return teams.getTeamShortName(player).flatMap(team -> TeamMatcher.find(config().houses(), HouseDef::team, team));
    }

    private Predicate<String> hasStage(ServerPlayer player)
    {
        return stage -> stages.test(player, stage);
    }

    private String houseId(ServerPlayer player)
    {
        return house(player).map(HouseDef::id).orElse(null);
    }

    // Empty without a house
    String houseKey(ServerPlayer player)
    {
        return house(player).map(HouseDef::id).orElse("");
    }

    private long secondsLeft(long untilEpochMs)
    {
        return Math.max(0, (untilEpochMs - clock.nowEpochMs() + 999) / 1000);
    }

    private boolean offerClosed(ServerPlayer player)
    {
        refreshScreen(player, GodView.Notice.OFFER_CLOSED);
        return fail(player, "That offer is no longer open");
    }

    static boolean fail(ServerPlayer player, String message)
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
