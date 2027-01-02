package com.helianthus.gods.rule;

import com.helianthus.gods.config.DebtLimit;
import com.helianthus.gods.config.Effect;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodsSettings;
import com.helianthus.gods.config.Tithe;
import com.helianthus.gods.state.DebtClock;
import com.helianthus.gods.state.PlayerGodState;
import com.helianthus.gods.state.TitheRecord;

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
            // Paying does not cut a penalty short
            if (clock.step() > 0 && nowEpochMs >= clock.nextEpochMs())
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

    // No deals until the debt is back within its limit and the penalty has run its time, or with the worst debt tier.
    // A god without a tithe only knows the former, as deals are the only way to pay it
    public static boolean isLockedOut(God god, PlayerGodState state)
    {
        DebtLimit limit = god.def().debtLimit();
        DebtClock clock = state.debtClock(god.id());
        return state.curse().forsaken() && god.def().tithe() != null
                || limit != null && clock != null && limit.lockoutStep() > 0 && clock.step() >= limit.lockoutStep();
    }

    // Returns what is wrong, or nothing when the tithe was paid. Only lowers the debt, the time to repay it keeps running
    public static Optional<String> payTithe(God god, PlayerGodState state, Purse purse, GodsSettings settings, long nowEpochMs)
    {
        Tithe tithe = god.def().tithe();
        if (tithe == null)
            return Optional.of(god.def().name() + " takes no tithe");
        if (state.debt(god.id()) == 0)
            return Optional.of("You owe " + god.def().name() + " nothing");
        if (titheWait(god, state, settings, nowEpochMs) > 0)
            return Optional.of(god.def().name() + " takes no more tithe today");
        int amount = titheAmount(god, state, nowEpochMs);
        if (purse.count(tithe.item()) < amount)
            return Optional.of("You need " + cost(tithe, amount) + " for the tithe");
        purse.take(tithe.item(), amount);
        state.addDebt(god.id(), -tithe.debt());
        long day = DailyRotation.start(settings, nowEpochMs);
        TitheRecord last = state.tithe(god.id());
        int paid = last != null && last.dayEpochMs() == day ? last.paid() : 0;
        state.setTithe(god.id(), new TitheRecord(Math.min(titheStep(tithe, last, nowEpochMs) + 1, maxStep(tithe)), nowEpochMs, day, paid + 1));
        return Optional.empty();
    }

    // What the next tithe costs more than the first one
    public static int surcharge(God god, PlayerGodState state, long nowEpochMs)
    {
        Tithe tithe = god.def().tithe();
        return Math.min(titheStep(tithe, state.tithe(god.id()), nowEpochMs) * tithe.surchargePercent(), tithe.maxSurchargePercent());
    }

    public static int titheAmount(God god, PlayerGodState state, long nowEpochMs)
    {
        return (int) (((long) god.def().tithe().amount() * (100 + surcharge(god, state, nowEpochMs)) + 99) / 100);
    }

    // How long until the god takes a tithe again, 0 for now
    public static long titheWait(God god, PlayerGodState state, GodsSettings settings, long nowEpochMs)
    {
        TitheRecord last = state.tithe(god.id());
        return last != null && last.dayEpochMs() == DailyRotation.start(settings, nowEpochMs) && last.paid() >= god.def().tithe().perDay()
                ? DailyRotation.end(settings, nowEpochMs) - nowEpochMs : 0;
    }

    private static int titheStep(Tithe tithe, TitheRecord last, long nowEpochMs)
    {
        if (last == null)
            return 0;
        long decayed = Math.max(0, nowEpochMs - last.lastEpochMs()) / (tithe.decayDays() * 86_400_000L);
        return (int) Math.max(0, last.step() - decayed);
    }

    private static int maxStep(Tithe tithe)
    {
        return tithe.surchargePercent() == 0 ? 0 : (tithe.maxSurchargePercent() + tithe.surchargePercent() - 1) / tithe.surchargePercent();
    }

    public static String cost(Tithe tithe, int amount)
    {
        return DealText.describe(new Effect(Effect.ITEM, amount, tithe.item()));
    }
}
