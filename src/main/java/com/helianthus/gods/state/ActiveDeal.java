package com.helianthus.gods.state;

// A timed deal; healthDelta is undone when it expires
public record ActiveDeal(String god, String deal, long expiresAtEpochMs, int healthDelta)
{
}
