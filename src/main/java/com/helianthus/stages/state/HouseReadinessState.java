package com.helianthus.stages.state;

/**
 * Readiness flag for a single house. {@code via} is {@link #VIA_ALTAR} when derived from players
 * standing at an altar, or {@link #VIA_COMMAND} when set by a command (including a quest's command reward).
 */
public record HouseReadinessState(boolean ready, long atEpochMs, String via)
{
    public static final String VIA_ALTAR = "altar";
    public static final String VIA_COMMAND = "command";

    // Set on purpose rather than by attendance, so it holds until it is revoked
    public boolean pledged()
    {
        return ready && !VIA_ALTAR.equals(via);
    }
}
