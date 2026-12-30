package com.helianthus.stages.ceremony;

import com.helianthus.stages.config.StageConfig;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

// Decides which stage can be attempted and what still holds it shut. Free of Minecraft types.
public final class StageGate
{
    private StageGate()
    {
    }

    public static Optional<StageConfig> find(List<StageConfig> stages, String stageId)
    {
        return stages.stream().filter(stage -> stage.id().equals(stageId)).findFirst();
    }

    // First locked stage, by order, whose prerequisite is unlocked; only the bound stage qualifies when one is given
    public static String nextStage(List<StageConfig> stages, Predicate<String> unlocked, String boundStage)
    {
        return stages.stream()
                .sorted(Comparator.comparingInt(StageConfig::order))
                .filter(stage -> boundStage == null || stage.id().equals(boundStage))
                .filter(stage -> !unlocked.test(stage.id()))
                .filter(stage -> stage.requiresStage() == null || unlocked.test(stage.requiresStage()))
                .map(StageConfig::id)
                .findFirst()
                .orElse(null);
    }

    // The stage's required shared quest while it is unfulfilled, else empty
    public static String sealedQuest(List<StageConfig> stages, String stageId, Predicate<String> fulfilled)
    {
        String quest = find(stages, stageId).map(StageConfig::requiresQuest).orElse(null);
        return quest == null || quest.isEmpty() || fulfilled.test(quest) ? "" : quest;
    }
}
