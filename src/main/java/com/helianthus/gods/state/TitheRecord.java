package com.helianthus.gods.state;

// The tithes of a player to one god: the surcharge step after the last one, when that was, and how many were paid on its day
public record TitheRecord(int step, long lastEpochMs, long dayEpochMs, int paid)
{
}
