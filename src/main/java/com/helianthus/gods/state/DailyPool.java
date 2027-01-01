package com.helianthus.gods.state;

import java.util.List;

// The deals of one god for one rotation, in the order they are offered
public record DailyPool(long fromEpochMs, long untilEpochMs, List<String> deals)
{
    public boolean covers(long nowEpochMs)
    {
        return fromEpochMs <= nowEpochMs && nowEpochMs < untilEpochMs;
    }
}
