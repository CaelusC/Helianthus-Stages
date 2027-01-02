package com.helianthus.stages.registry;

import com.helianthus.gods.CurseLootModifier;
import com.helianthus.stages.HelianthusStages;
import com.helianthus.stages.block.GodlyAltarBlock;
import com.helianthus.stages.block.HelianthusAltarBlock;
import com.helianthus.stages.block.LedgerPlaqueBlock;
import com.helianthus.stages.block.entity.GodlyAltarBlockEntity;
import com.helianthus.stages.block.entity.HelianthusAltarBlockEntity;
import com.helianthus.stages.block.entity.LedgerPlaqueBlockEntity;
import com.mojang.serialization.Codec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class HelianthusRegistry
{
    public static final String ALTAR_ID = "helianthus_altar";
    public static final String GODLY_ALTAR_ID = "godly_altar";
    public static final String LEDGER_PLAQUE_ID = "ledger_plaque";

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, HelianthusStages.MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, HelianthusStages.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, HelianthusStages.MODID);

    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, HelianthusStages.MODID);

    public static final DeferredRegister<Codec<? extends IGlobalLootModifier>> LOOT_MODIFIERS =
            DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, HelianthusStages.MODID);

    public static final RegistryObject<Codec<CurseLootModifier>> CURSE_LOOT = LOOT_MODIFIERS.register("debt_curse", () -> CurseLootModifier.CODEC);

    public static final RegistryObject<SoundEvent> ALTAR_START = sound("altar.start");
    public static final RegistryObject<SoundEvent> ALTAR_TICK = sound("altar.tick");
    public static final RegistryObject<SoundEvent> ALTAR_UNLOCK = sound("altar.unlock");
    public static final RegistryObject<SoundEvent> ALTAR_DENIED = sound("altar.denied");
    public static final RegistryObject<SoundEvent> ALTAR_ABORT = sound("altar.abort");
    public static final RegistryObject<SoundEvent> GOD_OPEN = sound("god.open");
    public static final RegistryObject<SoundEvent> GOD_ACCEPT = sound("god.accept");
    public static final RegistryObject<SoundEvent> GOD_DECLINE = sound("god.decline");
    public static final RegistryObject<SoundEvent> GOD_DENIED = sound("god.denied");

    // Bedrock's values. A blast resistance of -1 would be clamped to 0, which any explosion breaks
    public static final RegistryObject<HelianthusAltarBlock> ALTAR_BLOCK = BLOCKS.register(ALTAR_ID,
            () -> new HelianthusAltarBlock(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(-1.0F, 3600000.0F)
                    .noOcclusion().lightLevel(state -> state.getValue(HelianthusAltarBlock.STATE).light())));
    public static final RegistryObject<Item> ALTAR_ITEM = ITEMS.register(ALTAR_ID,
            () -> new BlockItem(ALTAR_BLOCK.get(), new Item.Properties()));
    @SuppressWarnings("DataFlowIssue") // null data fixer type is the standard for modded block entities
    public static final RegistryObject<BlockEntityType<HelianthusAltarBlockEntity>> ALTAR_BLOCK_ENTITY = BLOCK_ENTITIES.register(ALTAR_ID,
            () -> BlockEntityType.Builder.<HelianthusAltarBlockEntity>of(
                    (pos, state) -> new HelianthusAltarBlockEntity(HelianthusRegistry.ALTAR_BLOCK_ENTITY.get(), pos, state), ALTAR_BLOCK.get()).build(null));

    public static final RegistryObject<GodlyAltarBlock> GODLY_ALTAR_BLOCK = BLOCKS.register(GODLY_ALTAR_ID,
            () -> new GodlyAltarBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(-1.0F, 3600000.0F)
                    .noOcclusion().lightLevel(state -> 7)));
    public static final RegistryObject<Item> GODLY_ALTAR_ITEM = ITEMS.register(GODLY_ALTAR_ID,
            () -> new BlockItem(GODLY_ALTAR_BLOCK.get(), new Item.Properties()));
    @SuppressWarnings("DataFlowIssue") // see above
    public static final RegistryObject<BlockEntityType<GodlyAltarBlockEntity>> GODLY_ALTAR_BLOCK_ENTITY = BLOCK_ENTITIES.register(GODLY_ALTAR_ID,
            () -> BlockEntityType.Builder.of(GodlyAltarBlockEntity::new, GODLY_ALTAR_BLOCK.get()).build(null));

    public static final RegistryObject<LedgerPlaqueBlock> LEDGER_PLAQUE_BLOCK = BLOCKS.register(LEDGER_PLAQUE_ID,
            () -> new LedgerPlaqueBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(-1.0F, 3600000.0F)
                    .noOcclusion().lightLevel(state -> state.getValue(LedgerPlaqueBlock.LIT) ? 7 : 0)));
    public static final RegistryObject<Item> LEDGER_PLAQUE_ITEM = ITEMS.register(LEDGER_PLAQUE_ID,
            () -> new BlockItem(LEDGER_PLAQUE_BLOCK.get(), new Item.Properties()));
    @SuppressWarnings("DataFlowIssue") // see above
    public static final RegistryObject<BlockEntityType<LedgerPlaqueBlockEntity>> LEDGER_PLAQUE_BLOCK_ENTITY = BLOCK_ENTITIES.register(LEDGER_PLAQUE_ID,
            () -> BlockEntityType.Builder.of(LedgerPlaqueBlockEntity::new, LEDGER_PLAQUE_BLOCK.get()).build(null));

    private HelianthusRegistry() {}

    private static RegistryObject<SoundEvent> sound(String name)
    {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(HelianthusStages.MODID, name)));
    }

    public static void register(IEventBus modEventBus)
    {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        SOUNDS.register(modEventBus);
        LOOT_MODIFIERS.register(modEventBus);
    }
}
