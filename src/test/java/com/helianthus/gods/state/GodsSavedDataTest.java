package com.helianthus.gods.state;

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

        GodsSavedData loaded = GodsSavedData.load(data.save(new CompoundTag()));

        PlayerGodState copy = loaded.player(id);
        assertEquals(Map.of("g", 12), copy.debts());
        assertEquals(Set.of("tricked"), copy.flags());
        assertEquals(Map.of("deal:g/deal", 61_000L), copy.cooldowns());
        assertEquals(List.of(active), copy.activeDeals());
        assertEquals(2, copy.healthDelta());
        assertTrue(loaded.player(UUID.randomUUID()).debts().isEmpty());
    }
}
