package com.helianthus.stages.config;

// quorum is optional and overrides gate.json's quorumPerHouse for this house; 0 means nobody has to attend
public record HouseConfig(String name, String team, String color, Integer quorum)
{
    public HouseConfig(String name, String team, String color)
    {
        this(name, team, color, null);
    }

    public int quorumOr(int fallback)
    {
        return quorum == null ? fallback : quorum;
    }
}
