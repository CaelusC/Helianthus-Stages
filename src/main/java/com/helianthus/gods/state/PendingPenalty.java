package com.helianthus.gods.state;

import com.helianthus.gods.config.RequestDef;

// A missed request that still has to be paid for by a player
public record PendingPenalty(String god, RequestDef def)
{
}
