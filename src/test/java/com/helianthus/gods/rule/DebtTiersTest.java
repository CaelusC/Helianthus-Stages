package com.helianthus.gods.rule;

import com.helianthus.core.time.ManualClock;
import com.helianthus.gods.config.Affix;
import com.helianthus.gods.config.DealDef;
import com.helianthus.gods.config.DebtLimit;
import com.helianthus.gods.config.Effect;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodDef;
import com.helianthus.gods.config.GodsConfig;
import com.helianthus.gods.config.GodsConfigLoader;
import com.helianthus.gods.config.GodsSettings;
import com.helianthus.gods.config.HouseDef;
import com.helianthus.gods.config.TierDef;
import com.helianthus.gods.config.Tithe;
import com.helianthus.gods.config.Weighting;
import com.helianthus.gods.state.AffixRoll;
import com.helianthus.gods.state.Curse;
import com.helianthus.gods.state.DebtClock;
import com.helianthus.gods.state.PlayerGodState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Uses the bundled debt_tiers.json with two gods that have a cap of 40
class DebtTiersTest
{
    private static final long HOUR = 3_600_000L;
    private static final long DAY = 24 * HOUR;
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final ManualClock clock = new ManualClock(100 * DAY);
    private final PlayerGodState state = new PlayerGodState();
    private final God god = god("a");
    private GodsConfig config;

    @BeforeEach
    void loadTiers(@TempDir Path dir)
    {
        GodsConfigLoader loader = new GodsConfigLoader(item -> true, effect -> true);
        assertEquals(List.of(), loader.reload(dir));
        config = new GodsConfig(List.of(new HouseDef("h", "H", "h")), List.of(god, god("b")), GodsSettings.DEFAULT, loader.get().tiers());
    }

    private static God god(String id)
    {
        Weighting even = new Weighting(1, 1);
        return new God(new GodDef(id, id, "red", "h", even, even, "a", "d", new DebtLimit(40, null, null, null, null, null, null),
                new Tithe("minecraft:bread", 8, 5)), List.of(), List.of(), List.of(), List.of());
    }

    private DebtTiers.Update update()
    {
        return DebtTiers.update(config, PLAYER, state, clock.nowEpochMs());
    }

    @Test
    void tierFollowsTheDebtToAllGods()
    {
        int[] debts = {0, 1, 14, 15, 29, 30, 44, 45, 500};
        int[] tiers = {0, 1, 1, 2, 2, 3, 3, 4, 4};
        for (int i = 0; i < debts.length; i++)
            assertEquals(tiers[i], DebtTiers.tier(config, debts[i]), debts[i] + " debt");
        state.addDebt("a", 10);
        state.addDebt("b", 10);
        state.addDebt("removed_god", 100);
        update();
        assertEquals(2, state.curse().tier());
    }

    @Test
    void affixesStayForTheDayAndAreTheSameForTheSameSeed()
    {
        state.addDebt("a", 15);
        assertTrue(update().changed());
        Curse first = state.curse();
        assertEquals(1, first.upsides().size());
        assertEquals(1, first.downsides().size());
        AffixRoll roll = state.roll(2);

        state.addDebt("a", -10);
        update();
        assertEquals(1, state.curse().tier());
        state.addDebt("a", 10);
        clock.advance(DAY - 1);
        update();
        assertEquals(first, state.curse(), "leaving the tier drew again");
        assertFalse(update().changed());

        PlayerGodState other = new PlayerGodState();
        other.addDebt("a", 15);
        DebtTiers.update(config, PLAYER, other, 100 * DAY + 5 * HOUR);
        assertEquals(first, other.curse(), "the draw depends on more than player, day and tier");

        clock.advance(1);
        update();
        assertEquals(101 * DAY, state.roll(2).dayEpochMs());
        assertEquals(100 * DAY, roll.dayEpochMs());
    }

    @Test
    void everyAffixOfAPoolIsDrawnSometime()
    {
        state.addDebt("a", 30);
        Set<Affix> drawn = new HashSet<>();
        for (int i = 0; i < 100; i++)
        {
            update();
            drawn.addAll(state.curse().upsides());
            drawn.addAll(state.curse().downsides());
            clock.advance(DAY);
        }
        TierDef cursed = config.tiers().get(2);
        assertEquals(cursed.upsides().size() + cursed.downsides().size(), drawn.size());
    }

    @Test
    void forsakenIsFixedLocksDealsAndCompounds()
    {
        state.addDebt("a", 25);
        state.addDebt("b", 20);
        assertEquals(0, update().interest());
        assertTrue(state.curse().upsides().isEmpty());
        assertEquals(-6, state.healthDelta());
        assertTrue(DebtRules.isLockedOut(god, state));
        assertEquals(0, update().interest());

        clock.advance(DAY);
        assertEquals(5, update().interest());
        assertEquals(28, state.debt("a"));
        assertEquals(22, state.debt("b"));
        assertEquals(0, update().interest(), "charged twice on one day");
        clock.advance(3 * DAY);
        assertEquals(6, update().interest(), "missed days were made up for");

        // Its own penalties already add interest
        state.setDebtClock("a", new DebtClock(0, 1, Long.MAX_VALUE));
        clock.advance(DAY);
        assertEquals(3, update().interest());

        state.addDebt("a", -100);
        update();
        assertFalse(DebtRules.isLockedOut(god, state));
        assertEquals(state.curse().amount(Affix.MAX_HEALTH), -state.healthDelta());
    }

    @Test
    void payoutBonusLeavesDebtAloneAndRareDealsWeighMore()
    {
        DealDef common = deal("common", 12);
        DealDef rare = deal("rare", 4);
        Quote quote = DealRules.quote(god, common, "h", 15);
        assertEquals(List.of(23, 20), quote.gain().stream().map(Effect::amount).toList());
        God seller = new God(god.def(), List.of(), List.of(common, rare), List.of(), List.of());
        assertEquals(1200, DealRules.rareWeight(seller, 100).applyAsInt(common));
        assertEquals(800, DealRules.rareWeight(seller, 100).applyAsInt(rare));
    }

    private static DealDef deal(String id, int weight)
    {
        return new DealDef(id, id, "?", weight, false, List.of(new Effect(Effect.ITEM, 20, "minecraft:bread"), new Effect(Effect.DEBT, 20, null)),
                List.of(), List.of(), 0, null, null);
    }

    @Test
    void transferForgivesATenthAndKeepsTheOlderDeadline()
    {
        PlayerGodState to = known();
        state.addDebt("a", 30);
        state.setDebtClock("a", new DebtClock(5, 1, 9));
        to.addDebt("a", 2);
        to.setDebtClock("a", new DebtClock(50, 2, 70));
        assertEquals("", refusal(to, 10));
        TransferRules.apply(config, god, state, to, 10, clock.nowEpochMs());
        assertEquals(20, state.debt("a"));
        assertEquals(11, to.debt("a"));
        assertEquals(new DebtClock(5, 2, 70), to.debtClock("a"));
        assertEquals(new DebtClock(5, 1, 9), state.debtClock("a"));

        PlayerGodState third = known();
        assertTrue(refusalBetween(to, third, 10).contains("48 hours"));
        clock.advance(48 * HOUR);
        assertEquals("", refusalBetween(to, third, 10));
        assertEquals(14, TransferRules.added(config.settings().transfer(), 15));
    }

    @Test
    void transferRefusesAltsCapsAndTheWorstTier()
    {
        state.addDebt("a", 40);
        assertTrue(refusal(new PlayerGodState(), 10).contains("first joined"));
        PlayerGodState fresh = new PlayerGodState();
        fresh.setLastSeen(clock.nowEpochMs() - DAY + 1);
        assertTrue(refusal(fresh, 10).contains("first joined"));
        assertTrue(refusal(known(), 9).contains("At least 10"));
        assertTrue(refusal(known(), 41).contains("not that much"));
        PlayerGodState capped = known();
        capped.addDebt("a", 32);
        assertTrue(refusal(capped, 10).contains("lets one player owe"));
        PlayerGodState indebted = known();
        indebted.addDebt("b", 36);
        assertTrue(refusal(indebted, 10).contains("Forsaken"));
        indebted.addDebt("b", -1);
        assertEquals("", refusal(indebted, 10));
    }

    @Test
    void transferRequestsExpireAndBlockASecondOne()
    {
        TransferBook book = new TransferBook(clock);
        UUID other = UUID.randomUUID();
        TransferBook.Transfer transfer = new TransferBook.Transfer("t", PLAYER, "P", other, "a", 10, clock.nowEpochMs() + 60_000);
        assertTrue(book.open(transfer));
        assertFalse(book.open(transfer));
        clock.advance(59_999);
        assertTrue(book.incoming(other).isPresent());
        clock.advance(1);
        assertTrue(book.incoming(other).isEmpty());
    }

    @Test
    void ledgerSumsHousesPlayersAndGods()
    {
        PlayerGodState member = known();
        member.setHouse("h");
        member.addDebt("a", 45);
        PlayerGodState idle = known();
        idle.setHouse("h");
        PlayerGodState loner = known();
        loner.addDebt("a", 5);
        loner.addDebt("b", 10);
        PlayerGodState small = known();
        small.addDebt("b", 1);
        PlayerGodState smaller = known();
        smaller.addDebt("b", 1);
        Map<UUID, PlayerGodState> players = Map.of(UUID.randomUUID(), member, UUID.randomUUID(), idle, UUID.randomUUID(), loner,
                UUID.randomUUID(), small, UUID.randomUUID(), smaller);
        Ledger ledger = Ledger.of(config, players, Map.of("h", 7L), (id, player) -> "p" + DebtTiers.total(config, player));
        assertEquals(List.of(new Ledger.House("H", 45, 2, 7), new Ledger.House("", 17, 3, 0)), ledger.houses());
        assertEquals(22.5, ledger.houses().get(0).average());
        assertEquals(List.of(new Ledger.Debtor("p45", 45, 4, "Forsaken"), new Ledger.Debtor("p15", 15, 2, "Indebted"),
                new Ledger.Debtor("p1", 1, 1, "Marked")), ledger.debtors());
        assertEquals(List.of(new Ledger.Creditor("a", "red", 50, 2), new Ledger.Creditor("b", "red", 12, 3)), ledger.gods());
        assertTrue(ledger.forsaken());
    }

    private PlayerGodState known()
    {
        PlayerGodState known = new PlayerGodState();
        known.setLastSeen(clock.nowEpochMs() - DAY);
        return known;
    }

    private String refusal(PlayerGodState to, int amount)
    {
        return refusalBetween(state, to, amount);
    }

    private String refusalBetween(PlayerGodState from, PlayerGodState to, int amount)
    {
        return TransferRules.refusal(config, god, from, to, amount, clock.nowEpochMs()).orElse("");
    }
}
