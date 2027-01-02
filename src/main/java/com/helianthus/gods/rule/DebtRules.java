package com.helianthus.gods.rule;

import com.helianthus.gods.config.DebtLimit;
import com.helianthus.gods.config.Effect;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.Tithe;
import com.helianthus.gods.state.DebtClock;
import com.helianthus.gods.state.PlayerGodState;

import java.util.List;
import java.util.Optional;

// What happens to a player who owes a god too much or for too long
public final class DebtRules
{
    public static final String OVERDUE = "Overdue debt";

    private DebtRules()
    {
    }

    // One round of penalties, as it was charged
    public record Strike(int interest, List<Effect> penalty)
    {
    }

    // Keeps the clock of the debt and charges a penalty when one is due. Missed rounds are not made up for
    public static Optional<Strike> update(God god, PlayerGodState state, Purse purse, long nowEpochMs)
    {
        DebtLimit limit = god.def().debtLimit();
        int debt = state.debt(god.id());
        if (limit == null || debt == 0)
        {
            state.setDebtClock(god.id(), null);
            return Optional.empty();
        }
        DebtClock clock = state.debtClock(god.id());
        if (clock == null)
            state.setDebtClock(god.id(), clock = new DebtClock(nowEpochMs, 0, 0));
        if (!isOverdue(limit, debt, clock, nowEpochMs))
        {
            if (clock.step() > 0)
                state.setDebtClock(god.id(), new DebtClock(clock.sinceEpochMs(), 0, 0));
            return Optional.empty();
        }
        if (nowEpochMs < clock.nextEpochMs())
            return Optional.empty();

        int step = Math.min(clock.step() + 1, limit.maxStep());
        state.setDebtClock(god.id(), new DebtClock(clock.sinceEpochMs(), step, nowEpochMs + limit.repeatMs()));
        // Interest alone never lifts a debt above twice the cap, so it can always be paid back
        int interest = (int) Math.max(0, Math.min(2L * limit.cap() - debt, ((long) debt * limit.interestPercent() + 99) / 100));
        state.addDebt(god.id(), interest);
        List<Effect> penalty = DealRules.scale(limit.penalty(), step);
        DealRules.punish(god.id(), OVERDUE, penalty, limit.repeatHours() * 3600, state, purse, nowEpochMs);
        return Optional.of(new Strike(interest, penalty));
    }

    public static boolean isOverdue(DebtLimit limit, int debt, DebtClock clock, long nowEpochMs)
    {
        return debt > limit.cap() || nowEpochMs >= clock.sinceEpochMs() + limit.repaymentMs();
    }

    // No deals until the debt is back within its limit
    public static boolean isLockedOut(God god, PlayerGodState state)
    {
        DebtLimit limit = god.def().debtLimit();
        DebtClock clock = state.debtClock(god.id());
        return limit != null && clock != null && limit.lockoutStep() > 0 && clock.step() >= limit.lockoutStep();
    }

    // Returns what is wrong, or nothing when the tithe was paid
    public static Optional<String> payTithe(God god, PlayerGodState state, Purse purse)
    {
        Tithe tithe = god.def().tithe();
        if (tithe == null)
            return Optional.of(god.def().name() + " takes no tithe");
        if (state.debt(god.id()) == 0)
            return Optional.of("You owe " + god.def().name() + " nothing");
        if (purse.count(tithe.item()) < tithe.amount())
            return Optional.of("You need " + cost(tithe) + " for the tithe");
        purse.take(tithe.item(), tithe.amount());
        state.addDebt(god.id(), -tithe.debt());
        return Optional.empty();
    }

    public static String cost(Tithe tithe)
    {
        return DealText.describe(new Effect(Effect.ITEM, tithe.amount(), tithe.item()));
    }
}
