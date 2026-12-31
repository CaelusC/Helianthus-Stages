package com.helianthus.stages.ceremony;

import com.helianthus.stages.config.StageConfig;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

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
        return nextTier(stages, unlocked, boundStage).stream().findFirst().orElse(null);
    }

    // Every available stage sharing the next stage's order. One ceremony unlocks them together, so no house is left behind
    public static List<String> nextTier(List<StageConfig> stages, Predicate<String> unlocked, String boundStage)
    {
        List<StageConfig> available = locked(stages, unlocked, boundStage)
                .filter(stage -> prerequisiteMet(stage, unlocked))
                .toList();
        return available.stream()
                .filter(stage -> stage.order() == available.get(0).order())
                .map(StageConfig::id)
                .toList();
    }

    // The first locked stage when its prerequisite holds it back, for telling players why an altar has nothing to offer
    public static Optional<StageConfig> lockedStage(List<StageConfig> stages, Predicate<String> unlocked, String boundStage)
    {
        return locked(stages, unlocked, boundStage).findFirst().filter(stage -> !prerequisiteMet(stage, unlocked));
    }

    private static Stream<StageConfig> locked(List<StageConfig> stages, Predicate<String> unlocked, String boundStage)
    {
        return stages.stream()
                .sorted(Comparator.comparingInt(StageConfig::order))
                .filter(stage -> boundStage == null || stage.id().equals(boundStage))
                .filter(stage -> !unlocked.test(stage.id()));
    }

    public static boolean prerequisiteMet(StageConfig stage, Predicate<String> unlocked)
    {
        return stage.requiresStage() == null || unlocked.test(stage.requiresStage());
    }

    // The first of the stages that is still sealed by its quest; one seal holds the whole tier
    public static Optional<String> sealedStage(List<StageConfig> stages, List<String> tier, Predicate<String> fulfilled)
    {
        return tier.stream().filter(id -> !sealedQuest(stages, id, fulfilled).isEmpty()).findFirst();
    }

    // The stage's required shared quest while it is unfulfilled, else empty
    public static String sealedQuest(List<StageConfig> stages, String stageId, Predicate<String> fulfilled)
    {
        String quest = find(stages, stageId).map(StageConfig::requiresQuest).orElse(null);
        return quest == null || quest.isEmpty() || fulfilled.test(quest) ? "" : quest;
    }
}
