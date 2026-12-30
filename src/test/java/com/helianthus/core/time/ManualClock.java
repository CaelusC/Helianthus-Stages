package com.helianthus.core.time;

// Test clock that only moves when told to
public final class ManualClock implements Clock
{
    private long nowEpochMs;

    public ManualClock(long nowEpochMs)
    {
        this.nowEpochMs = nowEpochMs;
    }

    @Override
    public long nowEpochMs()
    {
        return nowEpochMs;
    }

    public void advance(long millis)
    {
        nowEpochMs += millis;
    }
}
