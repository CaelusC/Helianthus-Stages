package com.helianthus.gods.rule;

import com.helianthus.core.time.ManualClock;
import com.helianthus.gods.config.Condition;
import com.helianthus.gods.config.DealDef;
import com.helianthus.gods.config.Effect;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodDef;
import com.helianthus.gods.config.GodsSettings;
import com.helianthus.gods.config.RequestDef;
import com.helianthus.gods.config.Weighting;
import com.helianthus.gods.state.DailyPool;
import com.helianthus.gods.state.PlayerGodState;
import com.helianthus.gods.state.TimedEffect;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DealRulesTest
{
    private static final class FakePurse implements Purse
    {
        private int levels;
        private int food = 20;
        private final List<String> effects = new ArrayList<>();
        private final Map<String, Integer> items = new HashMap<>();

        @Override
        public int levels()
        {
            return levels;
        }

        @Override
        public void addLevels(int amount)
        {
            levels += amount;
        }

        @Override
        public void removeLevels(int amount)
        {
            levels = Math.max(0, levels - amount);
        }

        @Override
        public int count(String item)
        {
            return items.getOrDefault(item, 0);
        }

        @Override
        public void give(String item, int amount)
        {
            items.merge(item, amount, Integer::sum);
        }

        @Override
        public void take(String item, int amount)
        {
            items.put(item, Math.max(0, count(item) - amount));
        }

        @Override
        public void addFood(int amount)
        {
            food += amount;
        }

        @Override
        public void addEffect(String effect, int level, int seconds)
        {
            effects.add(effect + " " + level + " " + seconds);
        }
    }

    private static final String STONE = "minecraft:smooth_stone";

    private final ManualClock clock = new ManualClock(1000);
    private final PlayerGodState state = new PlayerGodState();
    private final FakePurse purse = new FakePurse();
    private final Set<String> stages = new HashSet<>();

    private final DealDef honest = deal("honest", List.of(health(4)), List.of(levels(5)), List.of(), 60, null);
    private final DealDef deceptive = deal("deceptive", List.of(item(3)), List.of(levels(2)), List.of(health(3), debt(7)), 0, null);
    private final DealDef indebtedOnly = deal("settle", List.of(debt(5)), List.of(levels(1)), List.of(), 0, new Condition("home", 1, null, null, "banned", null, null));
    private final God god = new God(new GodDef("g", "G", "red", "h", new Weighting(1, 1), new Weighting(0.5, 2), "a", "d"),
            List.of(), List.of(honest, deceptive, indebtedOnly), List.of(), List.of());

    @Test
    void costLineOmitsHiddenCosts()
    {
        Quote quote = DealRules.quote(god, deceptive, "h");

        assertEquals("Cost: 2 levels", DealText.costLine(quote));
        assertEquals("You get: 3x smooth stone", DealText.gainLine(quote));
        assertEquals("You get: 3x smooth stone; Cost: 2 levels; Hidden: 1.5 max hearts, 7 debt", DealText.debugLine(quote));
        assertEquals("Cost: nothing", DealText.costLine(new Quote("g", deceptive, quote.gain(), List.of(), quote.hiddenCost())));
    }

    @Test
    void honestCostLineListsEveryCost()
    {
        Quote quote = DealRules.quote(god, deal("d", List.of(item(1)), List.of(levels(1), health(2), debt(4)), List.of(), 0, null), "h");
        assertEquals("Cost: 1 level, 1 max heart, 4 debt", DealText.costLine(quote));
    }

    @Test
    void offHousePlayersGetLessAndPayMore()
    {
        for (String house : new String[] {"other", null})
        {
            Quote quote = DealRules.quote(god, honest, house);
            assertEquals("You get: 1 max heart (lasts 1 min)", DealText.gainLine(quote));
            assertEquals("Cost: 10 levels", DealText.costLine(quote));
        }
    }

    @Test
    void refusalNeverMentionsHiddenCosts()
    {
        Quote quote = DealRules.quote(god, deceptive, "h");
        assertEquals("You need 2 levels for this deal", DealRules.refusal(quote, state, purse).orElseThrow());

        purse.levels = 2;
        state.addPermanentHealth(PlayerGodState.MIN_HEALTH_DELTA);
        assertTrue(DealRules.refusal(quote, state, purse).isEmpty());
    }

    @Test
    void maxHealthLimitsAreRefused()
    {
        purse.levels = 100;
        state.addPermanentHealth(PlayerGodState.MAX_HEALTH_DELTA);
        assertTrue(DealRules.refusal(DealRules.quote(god, honest, "h"), state, purse).isPresent());
    }

    @Test
    void acceptingChargesHiddenCosts()
    {
        purse.levels = 5;
        DealRules.apply(DealRules.quote(god, deceptive, "h"), state, purse, clock.nowEpochMs());

        assertEquals(3, purse.levels);
        assertEquals(3, purse.count(STONE));
        assertEquals(7, state.debt("g"));
        assertEquals(-3, state.healthDelta());
        assertTrue(state.activeDeals().isEmpty());
    }

    @Test
    void timedDealExpiresOnTheInjectedClock()
    {
        purse.levels = 5;
        DealRules.apply(DealRules.quote(god, honest, "h"), state, purse, clock.nowEpochMs());
        assertEquals(4, state.healthDelta());
        assertFalse(available("h").contains(honest));

        clock.advance(59_999);
        assertTrue(state.expire(clock.nowEpochMs()).isEmpty());
        clock.advance(1);
        assertEquals(1, state.expire(clock.nowEpochMs()).size());
        assertEquals(0, state.healthDelta());
        assertFalse(available("h").contains(honest), "a deal can only be taken once");

        clock.advance(365L * 24 * 3_600_000);
        assertFalse(available("h").contains(honest));
    }

    @Test
    void conditionsCheckHouseDebtAndFlags()
    {
        assertFalse(available("h").contains(indebtedOnly));
        state.addDebt("g", 1);
        assertTrue(available("h").contains(indebtedOnly));
        assertFalse(available(null).contains(indebtedOnly));
        state.setFlag("banned");
        assertFalse(available("h").contains(indebtedOnly));
    }

    @Test
    void repaymentStopsAtZeroDebt()
    {
        state.addDebt("g", 3);
        purse.levels = 1;
        DealRules.apply(DealRules.quote(god, indebtedOnly, "h"), state, purse, clock.nowEpochMs());
        assertEquals(0, state.debt("g"));
    }

    @Test
    void statusEffectsScaleTheirTimeAndFoodIsTaken()
    {
        Effect curse = new Effect(Effect.EFFECT, 2, null, "minecraft:mining_fatigue", 300);
        DealDef deal = deal("curse", List.of(levels(4)), List.of(curse, new Effect(Effect.FOOD, 3, null)), List.of(), 0, null);
        Quote quote = DealRules.quote(god, deal, null);
        assertEquals("Cost: mining fatigue 2 for 10 min, 6 food", DealText.costLine(quote));
        DealRules.apply(quote, state, purse, clock.nowEpochMs());
        assertEquals(List.of(new TimedEffect("minecraft:mining_fatigue", 2, clock.nowEpochMs() + 600_000)), state.timedEffects());
        assertTrue(purse.effects.isEmpty(), "a potion effect would be lost by dying");
        assertEquals(14, purse.food);
    }

    @Test
    void penaltyIsUndoneAfterItsTime()
    {
        RequestDef request = new RequestDef("r", "R", "r", RequestDef.STALLED, 1, STONE, 1, List.of(health(2), debt(5)), 60);
        DealRules.punish("g", request.name(), request.penalty(), request.penaltySeconds(), state, purse, clock.nowEpochMs());
        assertEquals(-2, state.healthDelta());
        assertEquals(5, state.debt("g"));
        clock.advance(60_000);
        state.expire(clock.nowEpochMs());
        assertEquals(0, state.healthDelta());
    }

    @Test
    void rotationChangesAtFixedTimesAndDrawsNoDealTwice()
    {
        long day = 24 * 3_600_000L;
        DailyPool pool = DailyRotation.roll(god.deals(), GodsSettings.DEFAULT, day + 5, new Random(1));
        assertEquals(3, Set.copyOf(pool.deals()).size());
        assertTrue(pool.covers(day) && pool.covers(2 * day - 1) && !pool.covers(2 * day) && !pool.covers(day - 1));
        GodsSettings shifted = new GodsSettings(null, 1, null, 60, null, null, null, null, null, null, null);
        DailyPool early = DailyRotation.roll(god.deals(), shifted, day + 5, new Random(1));
        assertEquals(1, early.deals().size());
        assertEquals(day + 3_600_000, early.untilEpochMs());
    }

    @Test
    void pickerFollowsWeights()
    {
        Random random = new Random(1);
        int heavy = 0;
        for (int i = 0; i < 1000; i++)
            heavy += WeightedPicker.pick(List.of(1, 9), weight -> weight, random).orElseThrow() == 9 ? 1 : 0;
        assertTrue(heavy > 850 && heavy < 950, "picked " + heavy);
        assertTrue(WeightedPicker.pick(List.<Integer>of(), weight -> weight, random).isEmpty());
    }

    @Test
    void stageConditionsFollowTheServerStages()
    {
        Condition after = new Condition(null, null, null, null, null, "first", null);
        Condition until = new Condition(null, null, null, null, null, null, "first");
        assertFalse(DealRules.matches(after, god, null, state, stages::contains));
        assertTrue(DealRules.matches(until, god, null, state, stages::contains));
        stages.add("first");
        assertTrue(DealRules.matches(after, god, null, state, stages::contains));
        assertFalse(DealRules.matches(until, god, null, state, stages::contains));
        // Combines with the other fields
        assertFalse(DealRules.matches(new Condition(null, 1, null, null, null, "first", null), god, null, state, stages::contains));
    }

    private List<DealDef> available(String house)
    {
        return DealRules.available(god, house, state, stages::contains);
    }

    private static DealDef deal(String id, List<Effect> gain, List<Effect> cost, List<Effect> hidden, int duration, Condition when)
    {
        return new DealDef(id, id, id, 1, !hidden.isEmpty(), gain, cost, hidden, duration, null, when);
    }

    private static Effect levels(int amount)
    {
        return new Effect(Effect.LEVELS, amount, null);
    }

    private static Effect health(int amount)
    {
        return new Effect(Effect.MAX_HEALTH, amount, null);
    }

    private static Effect debt(int amount)
    {
        return new Effect(Effect.DEBT, amount, null);
    }

    private static Effect item(int amount)
    {
        return new Effect(Effect.ITEM, amount, STONE);
    }
}
