package com.helianthus.gods.rule;

import com.helianthus.gods.config.Affix;
import com.helianthus.gods.config.DebtLimit;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodsConfig;
import com.helianthus.gods.state.Curse;
import com.helianthus.gods.state.DebtClock;
import com.helianthus.gods.state.GlobalRequest;
import com.helianthus.gods.state.PlayerGodState;

import java.util.Comparator;
import java.util.Optional;

/**
 * The small line in the corner of the screen: the debt to all gods together, the most urgent limit when one is close, and the
 * running request. Holds points in time, so it only changes when there is something new; the client gets durations.
 */
public record GodHud(int debt, Optional<Warning> warning, Optional<Timer> request, Optional<CurseLine> curse)
{
    public static final GodHud EMPTY = new GodHud(0, Optional.empty(), Optional.empty());

    private static final long CLOSE_MS = 24 * 3_600_000L;

    // The debt tier. The client needs miningSpeed to break blocks as fast as the server expects
    public record CurseLine(int tier, String name, String upside, String downside, int miningSpeed)
    {
        public static Optional<CurseLine> of(Curse curse)
        {
            return curse.tier() == 0 ? Optional.empty() : Optional.of(new CurseLine(curse.tier(), curse.name(), Curse.text(curse.upsides()),
                    Curse.text(curse.downsides()), curse.amount(Affix.MINING_SPEED)));
        }
    }

    public GodHud(int debt, Optional<Warning> warning, Optional<Timer> request)
    {
        this(debt, warning, request, Optional.empty());
    }

    // at is an epoch time on the server and a duration on the wire
    public record Warning(String godName, String color, int amount, int cap, long at, boolean overdue)
    {
    }

    public record Timer(String godName, String color, long at)
    {
    }

    public static GodHud of(GodsConfig config, PlayerGodState state, Optional<GlobalRequest> request, long nowEpochMs)
    {
        int debt = (int) Math.min(Integer.MAX_VALUE, config.gods().stream().mapToLong(god -> state.debt(god.id())).sum());
        Optional<Warning> warning = config.gods().stream().flatMap(god -> warning(god, state, nowEpochMs).stream())
                .min(Comparator.comparing((Warning close) -> !close.overdue()).thenComparingLong(Warning::at));
        return new GodHud(debt, warning, request.map(active -> new Timer(
                config.god(active.god()).map(god -> god.def().name()).orElse(active.god()),
                config.god(active.god()).map(god -> god.def().color()).orElse("white"), active.deadlineEpochMs())), CurseLine.of(state.curse()));
    }

    private static Optional<Warning> warning(God god, PlayerGodState state, long nowEpochMs)
    {
        DebtLimit limit = god.def().debtLimit();
        int debt = state.debt(god.id());
        DebtClock clock = state.debtClock(god.id());
        if (limit == null || debt == 0 || clock == null)
            return Optional.empty();
        long due = clock.sinceEpochMs() + limit.repaymentMs();
        boolean overdue = DebtRules.isOverdue(limit, debt, clock, nowEpochMs);
        // From 80% of the cap on
        if (!overdue && debt * 5L < limit.cap() * 4L && due - nowEpochMs > CLOSE_MS)
            return Optional.empty();
        return Optional.of(new Warning(god.def().name(), god.def().color(), debt, limit.cap(), due, overdue));
    }

    public GodHud withDurations(long nowEpochMs)
    {
        return new GodHud(debt,
                warning.map(close -> new Warning(close.godName(), close.color(), close.amount(), close.cap(), Math.max(0, close.at() - nowEpochMs), close.overdue())),
                request.map(timer -> new Timer(timer.godName(), timer.color(), Math.max(0, timer.at() - nowEpochMs))), curse);
    }
}
