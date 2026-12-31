package com.helianthus.stages.network;

import com.helianthus.core.time.ManualClock;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CeremonyCacheTest
{
    private static final BlockPos POS = new BlockPos(1, 64, 1);
    private static final SyncCeremonyPacket RUNNING = new SyncCeremonyPacket(POS, "novice", 50, Map.of("sun", true));

    @Test
    void idlePacketClearsTheAltar()
    {
        CeremonyCache cache = new CeremonyCache(new ManualClock(0));
        cache.put(RUNNING);
        assertEquals(Map.of(POS, RUNNING), cache.live());
        cache.put(SyncCeremonyPacket.idle(POS));
        assertTrue(cache.live().isEmpty());
    }

    @Test
    void stateExpiresWithoutHeartbeat()
    {
        ManualClock clock = new ManualClock(0);
        CeremonyCache cache = new CeremonyCache(clock);
        cache.put(RUNNING);
        clock.advance(CeremonyCache.STALE_AFTER_MS - 1);
        cache.put(RUNNING);
        clock.advance(CeremonyCache.STALE_AFTER_MS - 1);
        assertEquals(1, cache.live().size());
        clock.advance(1);
        assertTrue(cache.live().isEmpty());
    }

    @Test
    void dimensionChangeDropsAltarsAndDisconnectDropsEverything()
    {
        ClientSyncCache.setUnlockedStages(List.of("novice"));
        ClientSyncCache.putCeremony(RUNNING);
        ClientSyncCache.clearCeremonies();
        assertTrue(ClientSyncCache.getCeremonies().isEmpty());
        assertEquals(1, ClientSyncCache.getUnlockedStages().size());

        ClientSyncCache.putCeremony(RUNNING);
        ClientSyncCache.clear();
        assertTrue(ClientSyncCache.getCeremonies().isEmpty());
        assertTrue(ClientSyncCache.getUnlockedStages().isEmpty());
    }
}
