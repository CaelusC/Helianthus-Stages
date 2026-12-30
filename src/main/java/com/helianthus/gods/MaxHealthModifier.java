package com.helianthus.gods;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.UUID;

/**
 * The single max health modifier the gods own. The saved data decides its amount and this only mirrors it, because a
 * respawned player is a new entity without the old modifiers.
 */
final class MaxHealthModifier
{
    private static final UUID ID = UUID.fromString("6f0c2a52-6d0b-4c52-9a57-1f4f3c1f7a10");

    private MaxHealthModifier()
    {
    }

    static void apply(ServerPlayer player, int halfHearts)
    {
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        AttributeModifier current = maxHealth.getModifier(ID);
        if ((current == null ? 0 : current.getAmount()) == halfHearts)
            return;
        maxHealth.removeModifier(ID);
        // Permanent, so the player file keeps it and health above 20 is not cut off while logging in
        if (halfHearts != 0)
            maxHealth.addPermanentModifier(new AttributeModifier(ID, "Helianthus gods", halfHearts, AttributeModifier.Operation.ADDITION));
        if (player.getHealth() > player.getMaxHealth())
            player.setHealth(player.getMaxHealth());
    }
}
