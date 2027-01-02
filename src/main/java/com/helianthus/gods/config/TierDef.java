package com.helianthus.gods.config;

import java.util.List;

/**
 * What a player bears whose debt to all gods together is at least minDebt: one random upside and downside a day, and everything in fixed.
 * A forsaken tier also ends all deals and charges interest at each daily reset.
 */
public record TierDef(String name, int minDebt, List<Affix> upsides, List<Affix> downsides, List<Affix> fixed, boolean forsaken, int interestPercent)
{
    public TierDef
    {
        upsides = upsides == null ? List.of() : List.copyOf(upsides);
        downsides = downsides == null ? List.of() : List.copyOf(downsides);
        fixed = fixed == null ? List.of() : List.copyOf(fixed);
    }
}
