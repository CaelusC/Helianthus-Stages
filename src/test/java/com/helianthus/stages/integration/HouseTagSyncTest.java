package com.helianthus.stages.integration;

import com.helianthus.core.bridge.TeamMatcher;
import com.helianthus.core.bridge.TeamMatcher.Party;
import com.helianthus.stages.config.HouseConfig;
import com.helianthus.stages.integration.HouseTagSync.Change;
import com.helianthus.stages.integration.HouseTagSync.Reason;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HouseTagSyncTest
{
    private static final Party SUN = new Party("sun#11111111");
    private static final Party IMPOSTOR = new Party("Sun#22222222");
    private static final List<HouseConfig> BY_NAME = List.of(new HouseConfig("Sun", "sun", "gold"), new HouseConfig("Moon", "moon", "aqua"));
    private static final List<HouseConfig> PINNED = List.of(new HouseConfig("Sun", "sun#11111111", "gold"));

    @Test
    void grantsTheTagOfTheHouseAndDropsTheOthers()
    {
        assertEquals(List.of(new Change(Reason.ADDED, "house_sun_member")), plan(Set.of("other"), BY_NAME, SUN, SUN));
        assertEquals(List.of(new Change(Reason.UNCHANGED, "house_sun_member")), plan(Set.of("house_sun_member"), BY_NAME, SUN, SUN));
        assertEquals(List.of(new Change(Reason.REMOVED, "house_moon_member"), new Change(Reason.ADDED, "house_sun_member")),
                plan(Set.of("house_moon_member"), BY_NAME, SUN, SUN));
    }

    @Test
    void leavingRemovesEveryHouseTag()
    {
        // Also of a house that is no longer configured
        assertEquals(List.of(new Change(Reason.REMOVED, "house_old_member"), new Change(Reason.REMOVED, "house_sun_member"), new Change(Reason.UNMAPPED_TEAM, null)),
                plan(Set.of("house_sun_member", "house_old_member", "house_sun"), BY_NAME, null));
        assertEquals(List.of(new Change(Reason.UNMAPPED_TEAM, null)), plan(Set.of(), BY_NAME, new Party("friends#44444444")));
    }

    @Test
    void collisionGrantsNothingButKeepsMembers()
    {
        assertEquals(List.of(new Change(Reason.COLLISION_SKIPPED, "house_Sun_member")), plan(Set.of(), BY_NAME, IMPOSTOR, SUN, IMPOSTOR));
        assertEquals(List.of(new Change(Reason.COLLISION_SKIPPED, "house_sun_member")), plan(Set.of("house_sun_member"), BY_NAME, SUN, SUN, IMPOSTOR));
        assertEquals(List.of(new Change(Reason.REMOVED, "house_moon_member"), new Change(Reason.COLLISION_SKIPPED, "house_Sun_member")),
                plan(Set.of("house_moon_member"), BY_NAME, IMPOSTOR, SUN, IMPOSTOR));
    }

    @Test
    void pinnedHouseKnowsItsParty()
    {
        assertEquals(List.of(new Change(Reason.ADDED, "house_sun_member")), plan(Set.of(), PINNED, SUN, SUN, IMPOSTOR));
        assertEquals(List.of(new Change(Reason.REMOVED, "house_sun_member"), new Change(Reason.UNMAPPED_TEAM, null)),
                plan(Set.of("house_sun_member"), PINNED, IMPOSTOR, SUN, IMPOSTOR));
    }

    private static List<Change> plan(Set<String> tags, List<HouseConfig> houses, Party party, Party... all)
    {
        return HouseTagSync.plan(tags, TeamMatcher.resolve(houses, HouseConfig::team, HouseConfig::pin, party, List.of(all)));
    }
}
