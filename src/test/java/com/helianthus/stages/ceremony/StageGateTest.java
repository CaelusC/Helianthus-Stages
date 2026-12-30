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
    void sealLastsUntilTheQuestIsFulfilled()
    {
        assertEquals("trial", StageGate.sealedQuest(STAGES, "second", id -> false));
        assertEquals("", StageGate.sealedQuest(STAGES, "second", "trial"::equals));
        assertEquals("", StageGate.sealedQuest(STAGES, "first", id -> false));
        assertEquals("", StageGate.sealedQuest(STAGES, null, id -> false));
    }
}
