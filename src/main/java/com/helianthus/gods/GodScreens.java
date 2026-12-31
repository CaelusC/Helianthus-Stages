package com.helianthus.gods;

import com.helianthus.gods.rule.GodView;
import net.minecraft.server.level.ServerPlayer;

// Shows a god on the player's client. With open false only a screen that is already open is updated.
@FunctionalInterface
public interface GodScreens
{
    void show(ServerPlayer player, GodView view, boolean open);
}
