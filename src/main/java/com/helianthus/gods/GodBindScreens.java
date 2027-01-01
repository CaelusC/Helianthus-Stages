package com.helianthus.gods;

import com.helianthus.gods.config.God;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

// Asks an operator which god the altar at pos belongs to
@FunctionalInterface
public interface GodBindScreens
{
    void choose(ServerPlayer player, BlockPos pos, List<God> gods);
}
