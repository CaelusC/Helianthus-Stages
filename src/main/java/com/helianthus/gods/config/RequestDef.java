package com.helianthus.gods.config;

import java.util.List;

/**
 * Something a god demands from the whole server. The penalty hits every player when the tribute is not complete in time;
 * with penaltySeconds above 0 its max health part is undone after that long. With amountPerPlayer the amount is set when the
 * request starts, from the number of active players and between minAmount and maxAmount.
 */
public record RequestDef(String id, String name, String text, String reason, int weight, String item, int amount,
                         List<Effect> penalty, int penaltySeconds, Integer amountPerPlayer, Integer minAmount, Integer maxAmount)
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

    public RequestDef(String id, String name, String text, String reason, int weight, String item, int amount, List<Effect> penalty, int penaltySeconds)
    {
        this(id, name, text, reason, weight, item, amount, penalty, penaltySeconds, null, null, null);
    }

    // The request with the amount that this many players have to bring together
    public RequestDef forPlayers(int players)
    {
        if (amountPerPlayer == null)
            return this;
        int scaled = (int) Math.max(minAmount, Math.min(maxAmount, (long) amountPerPlayer * players));
        return new RequestDef(id, name, text, reason, weight, item, scaled, penalty, penaltySeconds);
    }
}
