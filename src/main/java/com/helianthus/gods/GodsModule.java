package com.helianthus.gods;

import com.helianthus.core.bridge.TeamBridge;
import com.helianthus.core.time.Clock;
import com.helianthus.gods.command.GodCommand;
import com.helianthus.gods.config.EventDef;
import com.helianthus.gods.config.GodsConfigLoader;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.function.BiPredicate;
import java.util.function.ToIntFunction;

// Entry point of the gods. The mod class passes in the team and stage lookups and the screens, so nothing here depends on com.helianthus.stages.
public final class GodsModule
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int EXPIRY_CHECK_TICKS = 20;

    private final GodsService service;
    private final GodShrines shrines;
    private final GlobalRequests requests;
    private final DebtTransfers transfers;

    private GodsModule(GodsService service, GodShrines shrines, GlobalRequests requests, DebtTransfers transfers)
    {
        this.transfers = transfers;
        this.requests = requests;
        this.service = service;
        this.shrines = shrines;
    }

    // unlockedStages counts the stages of the server, to notice when progress stalls
    public static GodsModule register(TeamBridge<ServerPlayer> teams, BiPredicate<ServerPlayer, String> stages,
                                       ToIntFunction<MinecraftServer> unlockedStages, Clock clock, GodScreens screens, GodBindScreens bindScreens)
    {
        // RandomGenerator.getDefault() finds no implementation under Forge's module class loader
        GodsService service = new GodsService(new GodsConfigLoader(GodsModule::isKnownItem, GodsModule::isKnownEffect), teams, stages, clock,
                new Random(), screens);
        GodsModule module = new GodsModule(service, new GodShrines(service, bindScreens),
                new GlobalRequests(service, clock, new Random(), unlockedStages), new DebtTransfers(service, clock));
        MinecraftForge.EVENT_BUS.register(module);
        MinecraftForge.EVENT_BUS.register(new CurseEffects());
        return module;
    }

    public GodsService service()
    {
        return service;
    }

    public GodShrines shrines()
    {
        return shrines;
    }

    public GlobalRequests requests()
    {
        return requests;
    }

    public DebtTransfers transfers()
    {
        return transfers;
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

    public static boolean isKnownEffect(String id)
    {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key != null && ForgeRegistries.MOB_EFFECTS.containsKey(key);
    }

    // Not in the mod constructor, because item ids can only be checked once every mod has registered its items
    @SubscribeEvent
    public void onServerAboutToStart(ServerAboutToStartEvent event)
    {
        service.forgetOffers();
        requests.forgetBar();
        List<String> errors = service.reload(configDirectory());
        if (errors.isEmpty())
            LOGGER.info("Loaded {} god(s)", service.config().gods().size());
        else
            LOGGER.error("Gods config has {} error(s): {}", errors.size(), errors);
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event)
    {
        GodCommand.register(event.getDispatcher(), service, shrines, requests, transfers, GodsModule::configDirectory);
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event)
    {
        if (!(event.getEntity() instanceof ServerPlayer player))
            return;
        service.syncHealth(player);
        service.tick(player);
        requests.deliver(player);
        service.trigger(player, EventDef.LOGIN);
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event)
    {
        if (event.getEntity() instanceof ServerPlayer player)
            service.forgetPlayer(player);
    }

    // First, so the claim protection of other mods does not close an altar. Sneaking with an item still places blocks against it
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event)
    {
        if (!(event.getEntity() instanceof ServerPlayer player) || !GodShrines.isAltar(player.serverLevel(), event.getPos()) && !isPlaque(player, event.getPos()))
            return;
        if (player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()))
            return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getHand() != InteractionHand.MAIN_HAND)
            return;
        if (isPlaque(player, event.getPos()))
            service.showLedger(player);
        else
            shrines.open(player, event.getPos());
    }

    private static boolean isPlaque(ServerPlayer player, BlockPos pos)
    {
        return player.serverLevel().getBlockEntity(pos) instanceof LedgerPlaque;
    }

    // Last, so a placement that another mod cancels does not ask for a god
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPlace(BlockEvent.EntityPlaceEvent event)
    {
        if (event.getEntity() instanceof ServerPlayer player && GodShrines.isAltar(player.serverLevel(), event.getPos()))
            shrines.placed(player, event.getPos());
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
        if (event.isEndConquered() || !(event.getEntity() instanceof ServerPlayer player))
            return;
        service.syncEffects(player);
        service.trigger(player, EventDef.RESPAWN);
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % EXPIRY_CHECK_TICKS != 0)
            return;
        event.getServer().getPlayerList().getPlayers().forEach(service::tick);
        requests.tick(event.getServer());
        // Keeps the trim of the plaques up to date
        service.ledger(event.getServer());
    }
}
