package com.helianthus.stages.network;

import com.helianthus.core.time.Clock;
import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * Altar states a client may display. The server repeats every shown state (see {@link HelianthusNetwork#HEARTBEAT_TICKS}),
 * so one that goes quiet has lost its altar and expires even if the clearing packet never arrived.
 */
public final class CeremonyCache
{
    public static final long STALE_AFTER_MS = 10_000L;

    private record Entry(SyncCeremonyPacket packet, long receivedAtMs)
    {
    }

    private final Clock clock;
    private final Map<BlockPos, Entry> entries = new HashMap<>();

    public CeremonyCache(Clock clock)
    {
        this.clock = clock;
    }

    public void put(SyncCeremonyPacket packet)
    {
        if (packet.isIdle())
            entries.remove(packet.altarPos());
        else
            entries.put(packet.altarPos(), new Entry(packet, clock.nowEpochMs()));
    }

    public Map<BlockPos, SyncCeremonyPacket> live()
    {
        long now = clock.nowEpochMs();
        entries.values().removeIf(entry -> now - entry.receivedAtMs() >= STALE_AFTER_MS);
        Map<BlockPos, SyncCeremonyPacket> live = new HashMap<>();
        entries.forEach((pos, entry) -> live.put(pos, entry.packet()));
        return live;
    }

    public void clear()
    {
        entries.clear();
    }
}
