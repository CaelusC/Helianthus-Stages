package com.helianthus.gods.config;

import java.util.List;
import java.util.Optional;

public record GodsConfig(List<HouseDef> houses, List<God> gods)
{
    public static final GodsConfig EMPTY = new GodsConfig(List.of(), List.of());

    public Optional<God> god(String id)
    {
        return gods.stream().filter(god -> god.id().equals(id)).findFirst();
    }
}
