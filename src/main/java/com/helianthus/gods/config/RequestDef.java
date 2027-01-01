package com.helianthus.gods.config;

import java.util.List;

/**
 * Something a god demands from the whole server. The penalty hits every player when the tribute is not complete in time;
 * with penaltySeconds above 0 its max health part is undone after that long.
 */
public record RequestDef(String id, String name, String text, String reason, int weight, String item, int amount,
                         List<Effect> penalty, int penaltySeconds)
{
    // At least half of the online players owe this god
    public static final String DEBT = "debt";
    // No stage was unlocked for a while
    public static final String STALLED = "stalled";
    public static final String IMPATIENCE = "impatience";

    public RequestDef
    {
        penalty = penalty == null ? List.of() : List.copyOf(penalty);
    }
}
