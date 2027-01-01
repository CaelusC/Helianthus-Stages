package com.helianthus.core.bridge;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TeamMatcherTest
{
    private static Optional<String> find(String shortName, String... configured)
    {
        return TeamMatcher.find(List.of(configured), Function.identity(), shortName);
    }

    @Test
    void matchesExactAndSuffixedNames()
    {
        assertEquals(Optional.of("sun"), find("sun", "moon", "sun"));
        assertEquals(Optional.of("sun"), find("sun#1a2b3c4d", "moon", "sun"));
    }

    @Test
    void ignoresCaseUnlessThatIsAmbiguous()
    {
        assertEquals(Optional.of("sun"), find("Sun#1a2b3c4d", "moon", "sun"));
        assertEquals(Optional.of("sun#1a2b3c4d"), find("SUN#1A2B3C4D", "sun", "sun#1a2b3c4d"));
        assertEquals(Optional.of("Sun"), find("Sun#1a2b3c4d", "sun", "Sun"));
        assertEquals(Optional.empty(), find("SUN#1a2b3c4d", "sun", "Sun"));
    }

    @Test
    void doesNotMatchOtherTeams()
    {
        for (String other : List.of("stars#1a2b3c4d", "sunny#1a2b3c4d", "sun_2#1a2b3c4d", "su", "", "#1a2b3c4d"))
            assertEquals(Optional.empty(), find(other, "moon", "sun"), other);
        assertEquals(Optional.empty(), find(null, "sun"));
    }

    @Test
    void onlyAnEightDigitHexSuffixIsStripped()
    {
        for (String malformed : List.of("sun#", "sun#1a2b", "sun#1a2b3c4d5", "sun#nothexxx", "sun#1a2b3c4d#x"))
            assertEquals(Optional.empty(), find(malformed, "sun"), malformed);
    }

    @Test
    void pinnedIdMatchesOnlyThatTeamAndWinsOverPlainName()
    {
        assertEquals(Optional.of("sun#1a2b3c4d"), find("sun#1a2b3c4d", "sun", "sun#1a2b3c4d"));
        assertEquals(Optional.empty(), find("sun#deadbeef", "sun#1a2b3c4d"));
    }
}
