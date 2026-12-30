package com.helianthus.gods.rule;

import com.helianthus.gods.config.DealDef;
import com.helianthus.gods.config.Effect;

import java.util.List;

// A deal with its amounts fixed for one player, so what is charged is what was shown
public record Quote(String god, DealDef deal, List<Effect> gain, List<Effect> cost, List<Effect> hiddenCost)
{
}
