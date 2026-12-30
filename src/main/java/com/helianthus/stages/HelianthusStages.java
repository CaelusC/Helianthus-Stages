package com.helianthus.stages;

import com.helianthus.core.time.Clock;
import com.helianthus.gods.GodsModule;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.integration.TeamsBridge;
import com.helianthus.stages.network.HelianthusNetwork;
import com.helianthus.stages.registry.HelianthusRegistry;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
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

        // Register the altar block, its item and block entity type
        HelianthusRegistry.register(modEventBus);
        // Register the server -> client sync channel and its packets
        HelianthusNetwork.register();

        // Load the JSON configs from config/helianthus_stages/, generating defaults on first run
        ConfigManager.load(FMLPaths.CONFIGDIR.get().resolve(ConfigManager.DIRECTORY));

        // The gods have their own house list, so they only need the raw team names from the bridge
        GodsModule.register(TeamsBridge.create(List::of), Clock.SYSTEM);
    }

    private void addToCreativeTab(BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS)
            event.accept(HelianthusRegistry.ALTAR_ITEM);
    }
}
