package com.helianthus.stages.network;

import com.helianthus.core.time.Clock;
import com.helianthus.gods.rule.GodHud;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Latest state received from the server, for client HUD and UI code to read.
 */
public final class ClientSyncCache
{
    private static final Set<String> unlockedStages = new TreeSet<>();
    private static final CeremonyCache ceremonies = new CeremonyCache(Clock.SYSTEM);

    private static GodHud godHud = GodHud.EMPTY;
    private static long godHudAtEpochMs;

    private ClientSyncCache() {}

    public static void setGodHud(GodHud hud)
    {
        godHud = hud;
        godHudAtEpochMs = Clock.SYSTEM.nowEpochMs();
    }

    public static GodHud getGodHud()
    {
        return godHud;
    }

    // What is left now of a duration in the god HUD
    public static long godHudMillisLeft(long millisLeft)
    {
        return Math.max(0, millisLeft - (Clock.SYSTEM.nowEpochMs() - godHudAtEpochMs));
    }

    public static void setUnlockedStages(List<String> stages)
    {
        unlockedStages.clear();
        unlockedStages.addAll(stages);
    }

    public static Set<String> getUnlockedStages()
    {
        return Set.copyOf(unlockedStages);
    }

    public static void putCeremony(SyncCeremonyPacket ceremony)
    {
        ceremonies.put(ceremony);
    }

    public static SyncCeremonyPacket getCeremony(BlockPos altarPos)
    {
        return ceremonies.live().get(altarPos);
    }

    public static Map<BlockPos, SyncCeremonyPacket> getCeremonies()
    {
        return ceremonies.live();
    }

    // Altars are keyed by position only, so nothing may carry over into another dimension
    public static void clearCeremonies()
    {
        ceremonies.clear();
    }

    public static void clear()
    {
        unlockedStages.clear();
        ceremonies.clear();
        godHud = GodHud.EMPTY;
    }
}
