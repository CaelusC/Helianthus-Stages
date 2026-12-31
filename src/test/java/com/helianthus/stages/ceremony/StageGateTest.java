package com.helianthus.stages.ceremony;

import com.helianthus.stages.config.StageConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class StageGateTest
{
    private static final List<StageConfig> STAGES = List.of(
            new StageConfig("second", 1, "Second", "second", "first", "trial", null, null, null),
            new StageConfig("first", 0, "First", "first", null, null, null, null));

    @Test
    void nextStageFollowsOrderAndPrerequisites()
    {
        assertEquals("first", StageGate.nextStage(STAGES, id -> false, null));
        assertEquals("second", StageGate.nextStage(STAGES, "first"::equals, null));
        assertNull(StageGate.nextStage(STAGES, id -> true, null));
    }

    @Test
    void boundAltarOnlyAttemptsItsOwnStage()
    {
        assertNull(StageGate.nextStage(STAGES, id -> false, "second"));
        assertEquals("second", StageGate.nextStage(STAGES, "first"::equals, "second"));
        assertNull(StageGate.nextStage(STAGES, Set.of("first", "second")::contains, "first"));
    }

    @Test
    void stagesSharingAnOrderFormOneTier()
    {
        List<StageConfig> stages = List.of(
                new StageConfig("sun_1", 0, "One", "sun_1", null, null, null, null),
                new StageConfig("sun_2", 1, "Two", "sun_2", "sun_1", null, null, null, null),
                new StageConfig("moon_1", 0, "One", "moon_1", null, null, null, null),
                new StageConfig("moon_2", 1, "Two", "moon_2", "moon_1", "trial", null, null, null));
        assertEquals(List.of("sun_1", "moon_1"), StageGate.nextTier(stages, id -> false, null));
        assertEquals(List.of("moon_1"), StageGate.nextTier(stages, "sun_1"::equals, null));
        List<String> second = StageGate.nextTier(stages, id -> id.endsWith("_1"), null);
        assertEquals(List.of("sun_2", "moon_2"), second);
        assertEquals("moon_2", StageGate.sealedStage(stages, second, id -> false).orElseThrow());
        assertEquals(List.of("moon_1"), StageGate.nextTier(stages, id -> false, "moon_1"));
        assertEquals(List.of(), StageGate.nextTier(stages, id -> true, null));
    }

    @Test
    void lockedStageIsReportedOnlyWhileItsPrerequisiteIsMissing()
    {
        assertEquals("second", StageGate.lockedStage(STAGES, id -> false, "second").orElseThrow().id());
        assertEquals(true, StageGate.lockedStage(STAGES, "first"::equals, "second").isEmpty());
        assertEquals(true, StageGate.lockedStage(STAGES, id -> true, null).isEmpty());
    }

    @Test
    void sealLastsUntilTheQuestIsFulfilled()
    {
        assertEquals("trial", StageGate.sealedQuest(STAGES, "second", id -> false));
        assertEquals("", StageGate.sealedQuest(STAGES, "second", "trial"::equals));
        assertEquals("", StageGate.sealedQuest(STAGES, "first", id -> false));
        assertEquals("", StageGate.sealedQuest(STAGES, null, id -> false));
    }
}
