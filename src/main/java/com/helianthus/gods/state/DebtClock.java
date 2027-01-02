package com.helianthus.gods.state;

// How long a debt to one god has been open, and how often it was already punished. nextEpochMs is when that can happen again
public record DebtClock(long sinceEpochMs, int step, long nextEpochMs)
{
}
