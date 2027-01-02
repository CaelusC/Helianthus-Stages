package com.helianthus.gods.rule;

import com.helianthus.gods.config.DebtLimit;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodsConfig;
import com.helianthus.gods.config.TierDef;
import com.helianthus.gods.config.TransferSettings;
import com.helianthus.gods.state.AbsorbedDebt;
import com.helianthus.gods.state.DebtClock;
import com.helianthus.gods.state.PlayerGodState;

import java.util.Optional;

// Moves debt from one player to another who agreed to it
public final class TransferRules
{
    private static final long HOUR = 3_600_000L;

    private TransferRules()
    {
    }

    // What the other player gets of it. At least 1 is forgiven
    public static int added(TransferSettings settings, int amount)
    {
        return amount - Math.max(1, (int) ((long) amount * settings.discountPercent() / 100));
    }

    // Why the debt cannot be moved
    public static Optional<String> refusal(GodsConfig config, God god, PlayerGodState from, PlayerGodState to, int amount, long nowEpochMs)
    {
        TransferSettings settings = config.settings().transfer();
        if (amount < settings.minAmount())
            return Optional.of("At least " + settings.minAmount() + " debt has to be taken over at once");
        if (from.debt(god.id()) < amount)
            return Optional.of("There is not that much debt to " + god.def().name());
        if (from.debt(god.id()) - from.lockedDebt(god.id(), nowEpochMs) < amount)
            return Optional.of("Debt that was taken over cannot be passed on for " + settings.lockHours() + " hours");
        if (to.firstSeenEpochMs() == 0 || nowEpochMs - to.firstSeenEpochMs() < settings.minHoursSinceJoin() * HOUR)
            return Optional.of("Players can only take over debt " + settings.minHoursSinceJoin() + " hours after they first joined");
        int added = added(settings, amount);
        DebtLimit limit = god.def().debtLimit();
        if (limit != null && (long) to.debt(god.id()) + added > limit.cap())
            return Optional.of("That is more than " + god.def().name() + " lets one player owe");
        Optional<TierDef> forsaken = config.tiers().stream().filter(TierDef::forsaken).findFirst();
        if (forsaken.isPresent() && DebtTiers.total(config, to) + added >= forsaken.get().minDebt())
            return Optional.of("That would make the other player " + forsaken.get().name());
        return Optional.empty();
    }

    // Call refusal first. The deadline that is closer counts for the receiver
    public static void apply(GodsConfig config, God god, PlayerGodState from, PlayerGodState to, int amount, long nowEpochMs)
    {
        TransferSettings settings = config.settings().transfer();
        int added = added(settings, amount);
        if (god.def().debtLimit() != null)
        {
            DebtClock other = from.debtClock(god.id());
            DebtClock own = to.debtClock(god.id());
            long since = Math.min(other == null ? nowEpochMs : other.sinceEpochMs(), own == null ? nowEpochMs : own.sinceEpochMs());
            to.setDebtClock(god.id(), new DebtClock(since, own == null ? 0 : own.step(), own == null ? 0 : own.nextEpochMs()));
        }
        from.addDebt(god.id(), -amount);
        to.addDebt(god.id(), added);
        to.addAbsorbed(new AbsorbedDebt(god.id(), added, nowEpochMs + settings.lockHours() * HOUR));
    }
}
