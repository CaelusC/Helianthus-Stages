package com.helianthus.stages.state;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public record StageData(boolean unlocked, long unlockedAtEpochMs, List<ParticipantRecord> participants,
                        Map<String, HouseReadinessState> readiness)
{
    public StageData
    {
        participants = List.copyOf(participants);
        readiness = Map.copyOf(readiness);
    }

    // Houses marked ready by command; these count as ready without attending
    public Set<String> pledgedHouses()
    {
        return readiness.entrySet().stream().filter(entry -> entry.getValue().pledged())
                .map(Map.Entry::getKey).collect(Collectors.toUnmodifiableSet());
    }

    public static StageData locked()
    {
        return new StageData(false, 0L, List.of(), Map.of());
    }
}
