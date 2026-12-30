package com.helianthus.core.time;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClockTest
{
    @Test
    void systemClockFollowsWallTime()
    {
        long before = System.currentTimeMillis();
        long now = Clock.SYSTEM.nowEpochMs();
        long after = System.currentTimeMillis();

        assertTrue(before <= now && now <= after);
    }

    @Test
    void manualClockMovesOnlyWhenAdvanced()
    {
        ManualClock clock = new ManualClock(1000);

        assertEquals(1000, clock.nowEpochMs());
        assertEquals(1000, clock.nowEpochMs());
        clock.advance(250);
        assertEquals(1250, clock.nowEpochMs());
    }
}
