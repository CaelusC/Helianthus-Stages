package com.helianthus.gods.state;

import com.helianthus.gods.config.RequestDef;

// The running request with its own copy of the config, so a reload cannot change it halfway
public record GlobalRequest(String god, RequestDef def, int given, long startedAtEpochMs, long barUntilEpochMs, long deadlineEpochMs)
{
    public int missing()
    {
        return def.amount() - given;
    }

    public GlobalRequest give(int amount)
    {
        return new GlobalRequest(god, def, given + amount, startedAtEpochMs, barUntilEpochMs, deadlineEpochMs);
    }
}
