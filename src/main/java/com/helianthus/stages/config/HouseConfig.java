package com.helianthus.stages.config;

import com.helianthus.core.bridge.TeamMatcher;

// quorum is optional and overrides gate.json's quorumPerHouse for this house; 0 means nobody has to attend.
// partyId is optional and ties the house to one FTB party: its UUID, or the first 8 digits of it
public record HouseConfig(String name, String team, String color, Integer quorum, String partyId)
{
    public HouseConfig(String name, String team, String color)
    {
        this(name, team, color, null, null);
    }

    // The party id this house is tied to, also when written as "team": "sun#1a2b3c4d". Null when it matches by name
    public String pin()
    {
        return partyId == null ? TeamMatcher.idSuffix(team) : partyId;
    }

    public int quorumOr(int fallback)
    {
        return quorum == null ? fallback : quorum;
    }
}
