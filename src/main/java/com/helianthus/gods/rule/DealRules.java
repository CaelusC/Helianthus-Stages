package com.helianthus.gods.rule;

import com.helianthus.gods.config.Condition;
import com.helianthus.gods.config.DealDef;
import com.helianthus.gods.config.Effect;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.Weighting;
import com.helianthus.gods.state.ActiveDeal;
import com.helianthus.gods.state.PlayerGodState;
import com.helianthus.gods.state.TimedEffect;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

public final class DealRules
{
    private DealRules()
    {
    }

    // house is the player's house id, or null without one
    public static boolean isHome(God god, String house)
    {
        return god.def().house().equals(house);
    }

    // hasStage tells whether the server has a stage
    public static boolean matches(Condition when, God god, String house, PlayerGodState state, Predicate<String> hasStage)
    {
        int debt = state.debt(god.id());
        return (when.house() == null || when.house().equals(isHome(god, house) ? Condition.HOME : Condition.OFF))
                && (when.minDebt() == null || debt >= when.minDebt())
                && (when.maxDebt() == null || debt <= when.maxDebt())
                && (when.flag() == null || state.flags().contains(when.flag()))
                && (when.notFlag() == null || !state.flags().contains(when.notFlag()))
                && stagesMatch(when, hasStage);
    }

    public static boolean stagesMatch(Condition when, Predicate<String> hasStage)
    {
        return (when.stage() == null || hasStage.test(when.stage())) && (when.notStage() == null || !hasStage.test(when.notStage()));
    }

    public static List<DealDef> available(God god, String house, PlayerGodState state, Predicate<String> hasStage)
    {
        return god.deals().stream()
                .filter(deal -> matches(deal.when(), god, house, state, hasStage))
                .filter(deal -> !state.isActive(god.id(), deal.id()) && !state.hasClaimed(god.id(), deal.id()))
                .toList();
    }

    public static Quote quote(God god, DealDef deal, String house)
    {
        return quote(god, deal, house, 0);
    }

    // The bonus raises everything the player gets, except for debt that is paid back
    public static Quote quote(God god, DealDef deal, String house, int bonusPercent)
    {
        Weighting weighting = isHome(god, house) ? god.def().homeHouse() : god.def().offHouse();
        return new Quote(god.id(), deal, deal.gain().stream()
                .map(gain -> gain.scale(weighting.gain() * (gain.type().equals(Effect.DEBT) ? 1 : 1 + bonusPercent / 100.0))).toList(), scale(deal.cost(), weighting.cost()),
                scale(deal.hiddenCost(), weighting.cost()));
    }

    // Deals with less than the average weight of the god count as rare
    public static ToIntFunction<DealDef> rareWeight(God god, int bonusPercent)
    {
        double average = god.deals().stream().mapToInt(DealDef::weight).average().orElse(0);
        // In percent, so that small weights are not rounded
        return deal -> deal.weight() * (deal.weight() < average ? 100 + bonusPercent : 100);
    }

    // Why the player cannot take the deal. Only looks at what the player was shown, so it never gives away a hidden cost.
    public static Optional<String> refusal(Quote quote, PlayerGodState state, Purse purse)
    {
        for (Effect cost : quote.cost())
        {
            int owned = switch (cost.type())
            {
                case Effect.LEVELS -> purse.levels();
                case Effect.ITEM -> purse.count(cost.item());
                default -> Integer.MAX_VALUE;
            };
            if (owned < cost.amount())
                return Optional.of("You need " + DealText.describe(cost) + " for this deal");
        }
        int change = sum(quote.gain(), Effect.MAX_HEALTH) - sum(quote.cost(), Effect.MAX_HEALTH);
        int health = state.healthDelta() + change;
        if (change < 0 && health < PlayerGodState.MIN_HEALTH_DELTA)
            return Optional.of("Your max health is too low for this deal");
        if (change > 0 && health > PlayerGodState.MAX_HEALTH_DELTA)
            return Optional.of("Your max health cannot go any higher");
        return Optional.empty();
    }

    // Charges and pays out the whole quote, hidden costs included. Call refusal first.
    public static void apply(Quote quote, PlayerGodState state, Purse purse, long nowEpochMs)
    {
        charge(quote.god(), quote.cost(), state, purse, nowEpochMs);
        charge(quote.god(), quote.hiddenCost(), state, purse, nowEpochMs);
        for (Effect gain : quote.gain())
        {
            switch (gain.type())
            {
                case Effect.LEVELS -> purse.addLevels(gain.amount());
                case Effect.ITEM -> purse.give(gain.item(), gain.amount());
                case Effect.DEBT -> state.addDebt(quote.god(), -gain.amount());
                case Effect.FOOD -> purse.addFood(gain.amount());
                case Effect.EFFECT -> purse.addEffect(gain.effect(), gain.amount(), gain.seconds());
                default -> { }
            }
        }

        DealDef deal = quote.deal();
        int health = sum(quote.gain(), Effect.MAX_HEALTH) - sum(quote.cost(), Effect.MAX_HEALTH) - sum(quote.hiddenCost(), Effect.MAX_HEALTH);
        changeHealth(quote.god(), deal.id(), health, deal.durationSeconds(), state, nowEpochMs);
        if (deal.setFlag() != null)
            state.setFlag(deal.setFlag());
        state.claim(quote.god(), deal.id());
    }

    // What a missed request or an overdue debt costs one player. The max health part is permanent with 0 seconds
    public static void punish(String god, String name, List<Effect> penalty, int seconds, PlayerGodState state, Purse purse, long nowEpochMs)
    {
        charge(god, penalty, state, purse, nowEpochMs);
        int health = sum(penalty, Effect.MAX_HEALTH);
        if (health > 0)
            changeHealth(god, name, -health, seconds, state, nowEpochMs);
    }

    // Permanent without a duration
    private static void changeHealth(String god, String deal, int health, int seconds, PlayerGodState state, long nowEpochMs)
    {
        if (seconds > 0)
            state.addActive(new ActiveDeal(god, deal, nowEpochMs + seconds * 1000L, health));
        else
            state.addPermanentHealth(health);
    }

    // Status effects go into the saved state, so neither death nor a restart ends them. Those that a player gains stay normal potion effects
    private static void charge(String god, List<Effect> costs, PlayerGodState state, Purse purse, long nowEpochMs)
    {
        for (Effect cost : costs)
        {
            switch (cost.type())
            {
                case Effect.LEVELS -> purse.removeLevels(cost.amount());
                case Effect.ITEM -> purse.take(cost.item(), cost.amount());
                case Effect.DEBT -> state.addDebt(god, cost.amount());
                case Effect.FOOD -> purse.addFood(-cost.amount());
                case Effect.EFFECT -> state.addTimedEffect(new TimedEffect(cost.effect(), cost.amount(), nowEpochMs + cost.seconds() * 1000L));
                default -> { } // max health is summed up in apply
            }
        }
    }

    static List<Effect> scale(List<Effect> effects, double factor)
    {
        return effects.stream().map(effect -> effect.scale(factor)).toList();
    }

    private static int sum(List<Effect> effects, String type)
    {
        return effects.stream().filter(effect -> effect.type().equals(type)).mapToInt(Effect::amount).sum();
    }
}
