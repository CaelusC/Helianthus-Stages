package com.helianthus.gods.rule;

import com.helianthus.gods.config.Affix;
import com.helianthus.gods.config.DebtLimit;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodsConfig;
import com.helianthus.gods.config.TierDef;
import com.helianthus.gods.state.AffixRoll;
import com.helianthus.gods.state.Curse;
import com.helianthus.gods.state.DebtClock;
import com.helianthus.gods.state.PlayerGodState;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

// Puts a player into a tier by the debt to all gods together, and draws the affixes of the day
public final class DebtTiers
{
    private DebtTiers()
    {
    }

    // changed means that the state has to be saved
    public record Update(boolean changed, Curse before, Curse after, int interest)
    {
    }

    public static Update update(GodsConfig config, UUID player, PlayerGodState state, long nowEpochMs)
    {
        long day = DailyRotation.start(config.settings(), nowEpochMs);
        Curse before = state.curse();
        int tier = tier(config, total(config, state));
        int interest = 0;
        // The first interest comes with the first reset in the tier. Days that were missed are not made up for
        if (tier > 0 && config.tiers().get(tier - 1).forsaken() && before.forsaken() && state.interestDay() < day)
            interest = chargeInterest(config, config.tiers().get(tier - 1).interestPercent(), state, nowEpochMs);

        Curse after = tier == 0 ? Curse.NONE : curse(config.tiers().get(tier - 1), tier, player, state, day);
        boolean newDay = after.forsaken() && state.interestDay() != day;
        if (newDay)
            state.setInterestDay(day);
        state.setCurse(after);
        return new Update(newDay || !before.equals(after), before, after, interest);
    }

    public static long total(GodsConfig config, PlayerGodState state)
    {
        return config.gods().stream().mapToLong(god -> state.debt(god.id())).sum();
    }

    // 0 without a tier, otherwise its place in the config from 1 on
    public static int tier(GodsConfig config, long debt)
    {
        return (int) config.tiers().stream().filter(tier -> debt >= tier.minDebt()).count();
    }

    // The same player, day and name always give the same seed
    public static long seed(UUID player, long dayEpochMs, Object name)
    {
        return UUID.nameUUIDFromBytes((player + "|" + dayEpochMs + "|" + name).getBytes(StandardCharsets.UTF_8)).getMostSignificantBits();
    }

    private static Curse curse(TierDef def, int tier, UUID player, PlayerGodState state, long day)
    {
        AffixRoll roll = state.roll(tier);
        if (roll == null || roll.dayEpochMs() != day)
        {
            Random random = new Random(seed(player, day, tier));
            roll = new AffixRoll(day, draw(def.upsides(), random), draw(def.downsides(), random));
            state.setRoll(tier, roll);
        }
        List<Affix> downsides = new ArrayList<>(roll.downsides());
        downsides.addAll(def.fixed());
        return new Curse(tier, def.name(), def.forsaken(), roll.upsides(), List.copyOf(downsides));
    }

    private static List<Affix> draw(List<Affix> pool, Random random)
    {
        return pool.isEmpty() ? List.of() : List.of(pool.get(random.nextInt(pool.size())));
    }

    // Gods that already punish the debt charge their own interest. Like there, twice the cap is the end
    private static int chargeInterest(GodsConfig config, int percent, PlayerGodState state, long nowEpochMs)
    {
        int charged = 0;
        for (God god : config.gods())
        {
            DebtLimit limit = god.def().debtLimit();
            int debt = state.debt(god.id());
            DebtClock clock = state.debtClock(god.id());
            if (limit == null || debt == 0 || clock != null && DebtRules.isOverdue(limit, debt, clock, nowEpochMs))
                continue;
            int interest = (int) Math.max(0, Math.min(2L * limit.cap() - debt, ((long) debt * percent + 99) / 100));
            state.addDebt(god.id(), interest);
            charged += interest;
        }
        return charged;
    }
}
