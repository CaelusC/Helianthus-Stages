package com.helianthus.core.time;

// Wall-clock time, injected so logic can be tested without waiting on the real clock
@FunctionalInterface
public interface Clock
{
    Clock SYSTEM = java.time.Clock.systemUTC()::millis;

    long nowEpochMs();
}
