package com.helianthus.gods.config;

import java.util.List;
import java.util.Optional;

// tiers are sorted by their minDebt
public record GodsConfig(List<HouseDef> houses, List<God> gods, GodsSettings settings, List<TierDef> tiers)
{
    public static final GodsConfig EMPTY = new GodsConfig(List.of(), List.of(), GodsSettings.DEFAULT);

    public GodsConfig(List<HouseDef> houses, List<God> gods, GodsSettings settings)
    {
        this(houses, gods, settings, List.of());
    }

    public Optional<God> god(String id)
    {
        return gods.stream().filter(god -> god.id().equals(id)).findFirst();
    }
}
