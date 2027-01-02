package com.helianthus.gods.state;

import com.helianthus.gods.config.Affix;

import java.util.List;

// What a player drew for one tier on the day that began at dayEpochMs. Kept for the whole day, so leaving the tier cannot draw again
public record AffixRoll(long dayEpochMs, List<Affix> upsides, List<Affix> downsides)
{
}
