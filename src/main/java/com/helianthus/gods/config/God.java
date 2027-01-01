package com.helianthus.gods.config;

import java.util.List;

// A god with everything found in its folder
public record God(GodDef def, List<LineDef> lines, List<DealDef> deals, List<EventDef> events, List<RequestDef> requests)
{
    public String id()
    {
        return def.id();
    }
}
