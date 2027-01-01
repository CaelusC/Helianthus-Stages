package com.helianthus.gods.config;

import java.util.List;

/**
 * A deal is deceptive when it has hidden costs, and has to say so in the config. A duration above 0 keeps the deal
 * active for that long and undoes its max health changes afterwards; everything else is permanent. A player gets each deal once.
 */
public record DealDef(String id, String name, String pitch, int weight, boolean deceptive, List<Effect> gain, List<Effect> cost,
                      List<Effect> hiddenCost, int durationSeconds, String setFlag, Condition when)
{
    public DealDef
    {
        gain = gain == null ? List.of() : List.copyOf(gain);
        cost = cost == null ? List.of() : List.copyOf(cost);
        hiddenCost = hiddenCost == null ? List.of() : List.copyOf(hiddenCost);
        when = when == null ? Condition.ALWAYS : when;
    }
}
