package com.helianthus.core.bridge;

import com.helianthus.core.bridge.TeamMatcher.Outcome;
import com.helianthus.core.bridge.TeamMatcher.Party;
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

    private static final Party REAL = new Party("1a2b3c4d-0000-4000-8000-000000000001", "vanity#1a2b3c4d");
    private static final Party SPOOF = new Party("deadbeef-0000-4000-8000-000000000002", "Vanity#deadbeef");

    // Pins the only candidate, "vanity", when pin is not null
    private static Outcome resolve(Party party, String pin, Party... all)
    {
        return TeamMatcher.resolve(List.of("vanity"), Function.identity(), team -> pin, party, List.of(all)).outcome();
    }

    @Test
    void pinnedCandidateIgnoresNames()
    {
        for (String pin : List.of(REAL.id(), REAL.id().toUpperCase(), "1a2b3c4d"))
        {
            assertEquals(Outcome.MATCHED, resolve(REAL, pin, REAL, SPOOF), pin);
            assertEquals(Outcome.MATCHED, resolve(new Party(REAL.id(), "renamed#1a2b3c4d"), pin), pin);
            assertEquals(Outcome.UNMAPPED, resolve(SPOOF, pin, REAL, SPOOF), pin);
        }
        // Same first 8 digits, but not the same party
        assertEquals(Outcome.UNMAPPED, resolve(new Party("1a2b3c4d-ffff-4000-8000-000000000003", "vanity#1a2b3c4d"), REAL.id()));
    }

    @Test
    void unpinnedCandidateRejectsPartiesSharingItsName()
    {
        assertEquals(Outcome.MATCHED, resolve(REAL, null, REAL));
        assertEquals(Outcome.NO_PARTY, resolve(null, null, REAL));
        var collision = TeamMatcher.resolve(List.of("vanity"), Function.identity(), team -> null, REAL, List.of(REAL, SPOOF));
        assertEquals(Outcome.AMBIGUOUS_COLLISION, collision.outcome());
        assertEquals(List.of(REAL, SPOOF), collision.sameName());
    }

    @Test
    void pinnedIdMatchesOnlyThatTeamAndWinsOverPlainName()
    {
        assertEquals(Optional.of("sun#1a2b3c4d"), find("sun#1a2b3c4d", "sun", "sun#1a2b3c4d"));
        assertEquals(Optional.empty(), find("sun#deadbeef", "sun#1a2b3c4d"));
    }
}
