package com.helianthus.gods.state;

import com.helianthus.gods.config.Affix;
import com.helianthus.gods.config.Effect;
import com.helianthus.gods.config.RequestDef;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GodsSavedDataTest
{
    @Test
    void roundTripsEverythingPerPlayer()
    {
        UUID id = UUID.randomUUID();
        ActiveDeal active = new ActiveDeal("g", "deal", 9000L, 4);
        GodsSavedData data = new GodsSavedData();
        PlayerGodState state = data.player(id);
        state.addDebt("g", 12);
        state.setFlag("tricked");
        state.startCooldown("deal:g/deal", 1000L, 60);
        state.addActive(active);
        state.addPermanentHealth(-2);
        state.claim("g", "deal");
        RequestDef def = new RequestDef("r", "R", "Pay", RequestDef.DEBT, 1, "minecraft:bread", 8, List.of(new Effect(Effect.FOOD, 2, null)), 60);
        PendingPenalty penalty = new PendingPenalty("g", def);
        state.addPenalty(penalty);
        state.addTimedEffect(new TimedEffect("minecraft:hunger", 2, 9000L));
        state.setDebtClock("g", new DebtClock(5, 2, 77));
        state.setHouse("h");
        state.setLastSeen(400);
        state.setLastSeen(500);
        state.setName("Ada");
        Curse curse = new Curse(4, "Forsaken", true, List.of(new Affix(Affix.XP, 10, "xp")), List.of());
        AffixRoll roll = new AffixRoll(300, curse.upsides(), List.of());
        state.setCurse(curse);
        state.setRoll(2, roll);
        state.setInterestDay(300);
        state.setTithe("g", new TitheRecord(3, 450, 300, 1));
        state.addAbsorbed(new AbsorbedDebt("g", 9, 9000L));
        data.addTribute("h", 3);
        data.addTribute("h", 4);
        DailyPool pool = new DailyPool(1, 2, List.of("b", "a"));
        data.setPool("g", pool);
        GlobalRequest request = new GlobalRequest("g", def, 3, 10, 20, 30);
        data.setRequest(request);
        data.setLastRequest(10);
        data.setNextRoll(40);
        data.stagesSince(2, 50);

        GodsSavedData loaded = GodsSavedData.load(data.save(new CompoundTag()));

        PlayerGodState copy = loaded.player(id);
        assertEquals(Map.of("g", 12), copy.debts());
        assertEquals(Set.of("tricked"), copy.flags());
        assertEquals(Map.of("deal:g/deal", 61_000L), copy.cooldowns());
        assertEquals(List.of(active), copy.activeDeals());
        assertEquals(2, copy.healthDelta());
        assertTrue(copy.hasClaimed("g", "deal") && !copy.hasClaimed("g", "other"));
        assertEquals(List.of(penalty), copy.penalties());
        assertEquals(List.of(new TimedEffect("minecraft:hunger", 2, 9000L)), copy.timedEffects());
        assertEquals(new DebtClock(5, 2, 77), copy.debtClock("g"));
        assertEquals("h", copy.house());
        assertEquals("Ada", copy.name());
        assertEquals(400, copy.firstSeenEpochMs());
        assertEquals(curse, copy.curse());
        assertEquals(Map.of(2, roll), copy.rolls());
        assertEquals(300, copy.interestDay());
        assertEquals(Map.of("g", new TitheRecord(3, 450, 300, 1)), copy.tithes());
        assertEquals(9, copy.lockedDebt("g", 8999L));
        assertEquals(0, copy.lockedDebt("g", 9000L));
        assertEquals(1, loaded.playersSince(500));
        assertEquals(0, loaded.playersSince(501));
        assertEquals(Map.of("h", 7L), loaded.tributes());
        assertEquals(pool, loaded.pool("g"));
        assertEquals(request, loaded.request());
        assertEquals(10, loaded.lastRequestEpochMs());
        assertEquals(40, loaded.nextRollEpochMs());
        assertEquals(50, loaded.stagesSince(2, 99));
        assertEquals(99, loaded.stagesSince(3, 99));
        assertTrue(loaded.player(UUID.randomUUID()).debts().isEmpty());
    }
}
