package com.helianthus.stages.block.entity;

import com.helianthus.gods.GodAltar;
import com.helianthus.stages.registry.HelianthusRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

public class GodlyAltarBlockEntity extends BlockEntity implements GodAltar
{
    private static final String GOD = "god";

    @Nullable
    private String god;

    public GodlyAltarBlockEntity(BlockPos pos, BlockState state)
    {
        super(HelianthusRegistry.GODLY_ALTAR_BLOCK_ENTITY.get(), pos, state);
    }

    @Nullable
    @Override
    public String god()
    {
        return god;
    }

    @Override
    public void setGod(@Nullable String god)
    {
        this.god = god;
        setChanged();
    }

    @Override
    public void load(CompoundTag tag)
    {
        super.load(tag);
        god = tag.getString(GOD).isEmpty() ? null : tag.getString(GOD);
    }

    @Override
    protected void saveAdditional(CompoundTag tag)
    {
        super.saveAdditional(tag);
        if (god != null)
            tag.putString(GOD, god);
    }

    // Otherwise a player in creative mode could place an altar that is bound already
    @Override
    public boolean onlyOpCanSetNbt()
    {
        return true;
    }
}
