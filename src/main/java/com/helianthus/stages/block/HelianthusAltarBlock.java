package com.helianthus.stages.block;

import com.helianthus.gods.GodShrines;
import com.helianthus.stages.block.entity.HelianthusAltarBlockEntity;
import com.helianthus.stages.registry.HelianthusRegistry;
import com.helianthus.stages.state.HelianthusSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import javax.annotation.Nullable;

/**
 * Physical altar. Hosts a {@link HelianthusAltarBlockEntity} and ticks it on the server only.
 */
public class HelianthusAltarBlock extends BaseEntityBlock
{
    public static final EnumProperty<AltarState> STATE = EnumProperty.create("state", AltarState.class);

    // Same boxes as the block model
    private static final VoxelShape SHAPE = Shapes.or(box(0, 0, 0, 16, 4, 16), box(2, 4, 2, 14, 12, 14), box(0, 12, 0, 16, 16, 16));

    public HelianthusAltarBlock(Properties properties)
    {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(STATE, AltarState.IDLE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(STATE);
    }

    @Override
    @SuppressWarnings("deprecation") // overriding is the supported way to shape a block
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state)
    {
        return new HelianthusAltarBlockEntity(HelianthusRegistry.ALTAR_BLOCK_ENTITY.get(), pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type)
    {
        return serverTicker(level.isClientSide, type, HelianthusRegistry.ALTAR_BLOCK_ENTITY.get());
    }

    @Nullable
    static <T extends BlockEntity> BlockEntityTicker<T> serverTicker(boolean clientSide, BlockEntityType<T> type,
            BlockEntityType<HelianthusAltarBlockEntity> expected)
    {
        return clientSide ? null : createTickerHelper(type, expected, HelianthusAltarBlockEntity::serverTick);
    }

    // A new altar placed here later must not inherit the old one's binding
    @Override
    @SuppressWarnings("deprecation") // overriding is the supported way to react to removal
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston)
    {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel)
        {
            if (level.getBlockEntity(pos) instanceof HelianthusAltarBlockEntity altar)
                altar.close(serverLevel);
            HelianthusSavedData.get(serverLevel).bind(HelianthusSavedData.altarKey(level.dimension().location(), pos), null);
            GodShrines.unbind(serverLevel, pos, "removal");
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    // GodsModule opens the god on the server. This keeps the client from also using the item in hand
    @Override
    @SuppressWarnings("deprecation") // overriding is the supported way to react to a click
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // BaseEntityBlock defaults to INVISIBLE
    @Override
    public RenderShape getRenderShape(BlockState state)
    {
        return RenderShape.MODEL;
    }
}
