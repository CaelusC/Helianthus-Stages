package com.helianthus.gods;

import com.helianthus.core.bridge.TeamBridge;
import com.helianthus.core.time.Clock;
import com.helianthus.gods.command.GodCommand;
import com.helianthus.gods.config.EventDef;
import com.helianthus.gods.config.GodsConfigLoader;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.List;
import java.util.Random;

// Entry point of the gods. The mod class passes in the team lookup, so nothing here depends on com.helianthus.stages.
public final class GodsModule
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int EXPIRY_CHECK_TICKS = 20;

    private final GodsService service;

    private GodsModule(GodsService service)
    {
        this.service = service;
    }

    public static GodsService register(TeamBridge<ServerPlayer> teams, Clock clock, GodScreens screens)
    {
        // RandomGenerator.getDefault() finds no implementation under Forge's module class loader
        GodsService service = new GodsService(new GodsConfigLoader(GodsModule::isKnownItem), teams, clock, new Random(), screens);
        MinecraftForge.EVENT_BUS.register(new GodsModule(service));
        return service;
    }

    public static Path configDirectory()
    {
        return FMLPaths.CONFIGDIR.get().resolve(GodsConfigLoader.DIRECTORY);
    }

    public static boolean isKnownItem(String id)
    {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key != null && ForgeRegistries.ITEMS.containsKey(key);
    }

    // Not in the mod constructor, because item ids can only be checked once every mod has registered its items
    @SubscribeEvent
    public void onServerAboutToStart(ServerAboutToStartEvent event)
    {
        service.forgetOffers();
        List<String> errors = service.reload(configDirectory());
        if (errors.isEmpty())
            LOGGER.info("Loaded {} god(s)", service.config().gods().size());
        else
            LOGGER.error("Gods config has {} error(s): {}", errors.size(), errors);
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event)
    {
        GodCommand.register(event.getDispatcher(), service, GodsModule::configDirectory);
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event)
    {
        if (!(event.getEntity() instanceof ServerPlayer player))
            return;
        service.syncHealth(player);
        service.expireDeals(player);
        service.trigger(player, EventDef.LOGIN);
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event)
    {
        if (event.getEntity() instanceof ServerPlayer player)
            service.forgetScreen(player);
    }

    // Fired after death and after leaving the End. Vanilla does not copy attribute modifiers to the new player.
    @SubscribeEvent
    public void onClone(PlayerEvent.Clone event)
    {
        if (!(event.getEntity() instanceof ServerPlayer player))
            return;
        service.syncHealth(player);
        // Vanilla set the health before the modifier was back, so it was capped at 20
        player.setHealth(event.isWasDeath() ? player.getMaxHealth() : event.getOriginal().getHealth());
    }

    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event)
    {
        if (!event.isEndConquered() && event.getEntity() instanceof ServerPlayer player)
            service.trigger(player, EventDef.RESPAWN);
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase == TickEvent.Phase.END && event.getServer().getTickCount() % EXPIRY_CHECK_TICKS == 0)
            event.getServer().getPlayerList().getPlayers().forEach(service::expireDeals);
    }
}
