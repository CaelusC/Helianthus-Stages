package com.helianthus.gods;

import com.helianthus.gods.rule.GodHud;
import com.helianthus.gods.rule.GodView;
import com.helianthus.gods.rule.Ledger;
import net.minecraft.server.level.ServerPlayer;

// Shows a god on the player's client. With open false only a screen that is already open is updated.
@FunctionalInterface
public interface GodScreens
{
    void show(ServerPlayer player, GodView view, boolean open);

    // The line in the corner of the screen, with durations instead of times. Sent when it changes
    default void showHud(ServerPlayer player, GodHud hud)
    {
    }

    // The debts of the whole server, for the Ledger Plaque
    default void showLedger(ServerPlayer player, Ledger ledger)
    {
    }
}
