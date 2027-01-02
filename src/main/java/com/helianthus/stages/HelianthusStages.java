package com.helianthus.stages;

import com.helianthus.core.time.Clock;
import com.helianthus.gods.GodsModule;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.integration.AStagesBridge;
import com.helianthus.stages.integration.FtbTeamsEvents;
import com.helianthus.stages.integration.HouseTagSync;
import com.helianthus.stages.integration.TeamsBridge;
import com.helianthus.stages.network.HelianthusNetwork;
import com.helianthus.stages.registry.HelianthusRegistry;
import com.helianthus.stages.state.HelianthusSavedData;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;

import java.util.List;

// The value here should match an entry in the META-INF/mods.toml file
@Mod(HelianthusStages.MODID)
public class HelianthusStages
{
    // Define mod id in a common place for everything to reference
    public static final String MODID = "helianthus_stages";

    public HelianthusStages()
    {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        modEventBus.addListener(this::addToCreativeTab);
        modEventBus.addListener(this::setup);

        // Register the altar blocks, their items and block entity types
        HelianthusRegistry.register(modEventBus);
        // Load the JSON configs from config/helianthus_stages/, generating defaults on first run
        ConfigManager.load(FMLPaths.CONFIGDIR.get().resolve(ConfigManager.DIRECTORY));

        AStagesBridge astages = AStagesBridge.create();
        // The gods have their own house list, so they only need the raw team names from the bridge
        GodsModule gods = GodsModule.register(TeamsBridge.create(List::of),
                (player, stage) -> HelianthusSavedData.get(player.serverLevel()).getStage(stage).unlocked() || astages.serverHasStage(stage),
                server -> (int) HelianthusSavedData.get(server.overworld()).getStages().values().stream().filter(stage -> stage.unlocked()).count(),
                Clock.SYSTEM, HelianthusNetwork.godScreens(), HelianthusNetwork::chooseGod);

        // Register the network channel and its packets; answers to god offers and altar bindings go to the gods
        HelianthusNetwork.register(gods);
    }

    // FTB Teams has loaded by now
    private void setup(FMLCommonSetupEvent event)
    {
        if (ModList.get().isLoaded(TeamsBridge.MOD_ID))
            event.enqueueWork(() -> FtbTeamsEvents.register(HouseTagSync.shared()));
    }

    private void addToCreativeTab(BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS)
        {
            event.accept(HelianthusRegistry.ALTAR_ITEM);
            event.accept(HelianthusRegistry.GODLY_ALTAR_ITEM);
            event.accept(HelianthusRegistry.LEDGER_PLAQUE_ITEM);
        }
    }
}
