package com.helianthus.stages.block.entity;

import com.helianthus.gods.LedgerPlaque;
import com.helianthus.gods.state.GodsSavedData;
import com.helianthus.stages.block.LedgerPlaqueBlock;
import com.helianthus.stages.registry.HelianthusRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// Stores nothing, it only keeps the trim up to date
public class LedgerPlaqueBlockEntity extends BlockEntity implements LedgerPlaque
{
    private static final int CHECK_TICKS = 20;

    public LedgerPlaqueBlockEntity(BlockPos pos, BlockState state)
    {
        super(HelianthusRegistry.LEDGER_PLAQUE_BLOCK_ENTITY.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, LedgerPlaqueBlockEntity plaque)
    {
        if (level.getGameTime() % CHECK_TICKS != 0)
            return;
        boolean lit = GodsSavedData.get(level.getServer()).hasForsaken();
        if (state.getValue(LedgerPlaqueBlock.LIT) != lit)
            level.setBlockAndUpdate(pos, state.setValue(LedgerPlaqueBlock.LIT, lit));
    }
}
