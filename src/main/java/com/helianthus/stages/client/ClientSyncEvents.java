package com.helianthus.stages.client;

import com.helianthus.stages.HelianthusStages;
import com.helianthus.stages.network.ClientSyncCache;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Drops synced state the server can no longer clear itself, after a disconnect or a dimension change, and uses the synced mining speed.
 */
@Mod.EventBusSubscriber(modid = HelianthusStages.MODID, value = Dist.CLIENT)
public final class ClientSyncEvents
{
    private ClientSyncEvents() {}

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event)
    {
        ClientSyncCache.clear();
    }

    // The server allows the faster mining of a debt tier, but the client decides when a block is done
    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event)
    {
        if (event.getEntity().level().isClientSide())
            ClientSyncCache.getGodHud().curse().ifPresent(curse -> event.setNewSpeed(event.getNewSpeed() * (1 + curse.miningSpeed() / 100F)));
    }

    // Also fired by the integrated server for its own levels, which is not our concern
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event)
    {
        if (event.getLevel().isClientSide())
            ClientSyncCache.clearCeremonies();
    }
}
