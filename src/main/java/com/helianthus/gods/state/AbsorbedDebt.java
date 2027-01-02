package com.helianthus.gods.state;

// Debt taken over from another player, which cannot be passed on before the given time
public record AbsorbedDebt(String god, int amount, long lockedUntilEpochMs)
{
}
