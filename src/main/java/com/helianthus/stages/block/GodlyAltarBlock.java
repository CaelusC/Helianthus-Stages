package com.helianthus.stages.block;

import com.helianthus.gods.GodShrines;
import com.helianthus.stages.block.entity.GodlyAltarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The altar of one god. GodsModule handles placing and clicking it, so this block only has its looks and its block entity.
 */
public class GodlyAltarBlock extends BaseEntityBlock
{
    // Same boxes as the block model
    private static final VoxelShape SHAPE = Shapes.or(box(1, 0, 1, 15, 3, 15), box(5, 3, 5, 11, 11, 11), box(2, 11, 2, 14, 15, 14));

    public GodlyAltarBlock(Properties properties)
    {
        super(properties);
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
        return new GodlyAltarBlockEntity(pos, state);
    }

    // A new altar placed here later must not inherit the old one's god
    @Override
    @SuppressWarnings("deprecation") // overriding is the supported way to react to removal
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston)
    {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel)
            GodShrines.unbind(serverLevel, pos, "removal");
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    // Keeps the client from also using the item in hand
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
