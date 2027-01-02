package com.helianthus.gods.rule;

import com.helianthus.core.time.ManualClock;
import com.helianthus.gods.config.DebtLimit;
import com.helianthus.gods.config.Effect;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodDef;
import com.helianthus.gods.config.GodsConfig;
import com.helianthus.gods.config.GodsSettings;
import com.helianthus.gods.config.RequestDef;
import com.helianthus.gods.config.Tithe;
import com.helianthus.gods.config.Weighting;
import com.helianthus.gods.state.DebtClock;
import com.helianthus.gods.state.PlayerGodState;
import com.helianthus.gods.state.TimedEffect;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DebtRulesTest
{
    private static final long HOUR = 3_600_000L;
    private static final Weighting EVEN = new Weighting(1, 1);

    // Cap 20, a week to pay, 10% interest, a round a day, three steps, no deals from the second on
    private final DebtLimit limit = new DebtLimit(20, 168, 10, 24, 3, 2,
            List.of(new Effect(Effect.MAX_HEALTH, 2, null), new Effect(Effect.EFFECT, 1, null, "minecraft:hunger", 60)));
    private final God god = new God(new GodDef("g", "G", "red", "h", EVEN, EVEN, "a", "d", limit, new Tithe("minecraft:bread", 8, 5)),
            List.of(), List.of(), List.of(), List.of());
    private final GodsConfig config = new GodsConfig(List.of(), List.of(god), GodsSettings.DEFAULT);
    private final PlayerGodState state = new PlayerGodState();
    private final ManualClock clock = new ManualClock(1_000_000);
    private final BreadPurse purse = new BreadPurse();

    private static final class BreadPurse implements Purse
    {
        private int bread;

        @Override
        public int levels()
        {
            return 0;
        }

        @Override
        public void addLevels(int amount)
        {
        }

        @Override
        public void removeLevels(int amount)
        {
        }

        @Override
        public int count(String item)
        {
            return bread;
        }

        @Override
        public void give(String item, int amount)
        {
            throw new AssertionError("a tithe pays nothing out");
        }

        @Override
        public void take(String item, int amount)
        {
            bread -= amount;
        }

        @Override
        public void addFood(int amount)
        {
        }

        @Override
        public void addEffect(String effect, int level, int seconds)
        {
            throw new AssertionError("a penalty has to be in the saved state");
        }
    }

    @Test
    void crossingTheCapEscalatesUntilTheDebtIsBackBelowIt()
    {
        state.addDebt("g", 20);
        assertTrue(update().isEmpty());
        state.addDebt("g", 1);
        assertEquals(3, update().orElseThrow().interest());
        assertEquals(24, state.debt("g"));
        assertEquals(-2, state.healthDelta());
        assertEquals(List.of(new TimedEffect("minecraft:hunger", 1, clock.nowEpochMs() + 60_000)), state.timedEffects());
        assertFalse(DebtRules.isLockedOut(god, state));
        assertTrue(update().isEmpty(), "two rounds at once");

        nextRound();
        assertEquals(-4, state.healthDelta(), "the second round counts double and replaces the first");
        assertTrue(DebtRules.isLockedOut(god, state));
        nextRound();
        nextRound();
        nextRound();
        nextRound();
        assertEquals(-6, state.healthDelta(), "the penalty stops at the last step");
        assertEquals(40, state.debt("g"), "interest stops at twice the cap");

        state.addDebt("g", -20);
        assertTrue(update().isEmpty());
        assertTrue(DebtRules.isLockedOut(god, state), "paying cut the penalty short");
        clock.advance(24 * HOUR);
        assertTrue(update().isEmpty());
        assertFalse(DebtRules.isLockedOut(god, state));
    }

    @Test
    void deadlineOnlyStartsOverWithoutDebt()
    {
        state.addDebt("g", 2);
        assertTrue(update().isEmpty());
        clock.advance(168 * HOUR - 1);
        assertTrue(update().isEmpty());
        clock.advance(1);
        assertTrue(update().isPresent());

        state.addDebt("g", -100);
        assertTrue(update().isEmpty());
        assertEquals(null, state.debtClock("g"));
        state.addDebt("g", 2);
        assertTrue(update().isEmpty());
    }

    @Test
    void titheNeedsDebtAndTheFullPrice()
    {
        purse.bread = 7;
        assertTrue(tithe().isPresent());
        state.addDebt("g", 3);
        assertTrue(tithe().orElseThrow().contains("8x bread"));
        assertEquals(7, purse.bread);
        purse.bread = 8;
        assertTrue(tithe().isEmpty());
        assertEquals(0, state.debt("g"));
        assertEquals(0, purse.bread);
    }

    @Test
    void tithesAreLimitedPerDayAndGetMoreExpensive()
    {
        long day = 24 * HOUR;
        clock.advance(20 * day - clock.nowEpochMs());
        state.addDebt("g", 50);
        purse.bread = 1000;
        int[] prices = {8, 10, 12, 14, 16, 18, 20, 20};
        for (int price : prices)
        {
            int before = purse.bread;
            assertEquals(price, DebtRules.titheAmount(god, state, clock.nowEpochMs()));
            assertTrue(tithe().isEmpty());
            assertEquals(price, before - purse.bread);
            clock.advance(day - 1);
            assertTrue(tithe().isPresent(), "two tithes on one day");
            clock.advance(1);
        }
        assertEquals(10, state.debt("g"));

        // The last tithe is a day ago. A step wears off every three days
        assertEquals(150, DebtRules.surcharge(god, state, clock.nowEpochMs()));
        clock.advance(2 * day);
        assertEquals(125, DebtRules.surcharge(god, state, clock.nowEpochMs()));
        clock.advance(15 * day);
        assertEquals(0, DebtRules.surcharge(god, state, clock.nowEpochMs()));
    }

    @Test
    void titheKeepsTheDeadline()
    {
        state.addDebt("g", 15);
        update();
        DebtClock before = state.debtClock("g");
        purse.bread = 8;
        assertTrue(tithe().isEmpty());
        update();
        assertEquals(before, state.debtClock("g"));
    }

    @Test
    void hudOnlyWarnsWhenALimitIsClose()
    {
        assertEquals(GodHud.EMPTY, hud());
        state.addDebt("g", 15);
        update();
        assertEquals(new GodHud(15, Optional.empty(), Optional.empty()), hud());
        state.addDebt("g", 1);
        GodHud.Warning warning = hud().warning().orElseThrow();
        assertEquals(20, warning.cap());
        assertFalse(warning.overdue());
        state.addDebt("g", -10);
        assertTrue(hud().warning().isEmpty());
        clock.advance(144 * HOUR);
        assertEquals(24 * HOUR, hud().withDurations(clock.nowEpochMs()).warning().orElseThrow().at());
        clock.advance(24 * HOUR);
        assertTrue(hud().warning().orElseThrow().overdue());
    }

    @Test
    void requestScalesWithinItsBounds()
    {
        RequestDef scaled = new RequestDef("r", "R", "r", RequestDef.DEBT, 1, "minecraft:bread", 0, List.of(), 0, 10, 25, 80);
        assertEquals(25, scaled.forPlayers(0).amount());
        assertEquals(25, scaled.forPlayers(2).amount());
        assertEquals(50, scaled.forPlayers(5).amount());
        assertEquals(80, scaled.forPlayers(500).amount());
        RequestDef fixed = new RequestDef("r", "R", "r", RequestDef.DEBT, 1, "minecraft:bread", 8, List.of(), 0);
        assertEquals(fixed, fixed.forPlayers(500));
    }

    private void nextRound()
    {
        clock.advance(24 * HOUR);
        state.expire(clock.nowEpochMs());
        assertTrue(update().isPresent());
    }

    private Optional<String> tithe()
    {
        return DebtRules.payTithe(god, state, purse, GodsSettings.DEFAULT, clock.nowEpochMs());
    }

    private Optional<DebtRules.Strike> update()
    {
        return DebtRules.update(god, state, purse, clock.nowEpochMs());
    }

    private GodHud hud()
    {
        return GodHud.of(config, state, Optional.empty(), clock.nowEpochMs());
    }
}
