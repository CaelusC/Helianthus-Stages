package com.helianthus.gods.state;

// A status effect that a player has to bear until the given time, also after death and a restart
public record TimedEffect(String effect, int level, long expiresAtEpochMs)
{
}
