package com.helianthus.gods;

import com.helianthus.gods.config.Affix;
import com.helianthus.gods.state.Curse;
import com.helianthus.gods.state.GodsSavedData;
import com.helianthus.gods.state.PlayerGodState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerXpEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.UUID;

/**
 * Makes the affixes of the debt tiers work. All of them are read from the saved data each time, so there is nothing that death or milk
 * could remove. Max health is part of MaxHealthModifier, drops are in CurseLootModifier and deals in GodsService.
 */
public final class CurseEffects
{
    private static final UUID SPEED_ID = UUID.fromString("b0d6f0f5-5a3b-4b0e-8a43-0f5c0d6a7e21");
    private static final StackWalker STACK = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    // What vanilla Hunger adds per second
    private static final float HUNGER_PER_SECOND = 0.1F;

    static Curse curse(Player player)
    {
        return player instanceof ServerPlayer online
                ? GodsSavedData.get(online.server).find(online.getUUID()).map(PlayerGodState::curse).orElse(Curse.NONE) : Curse.NONE;
    }

    static void applySpeed(ServerPlayer player)
    {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        double amount = curse(player).amount(Affix.SPEED) / 100.0;
        AttributeModifier current = speed.getModifier(SPEED_ID);
        if ((current == null ? 0 : current.getAmount()) == amount)
            return;
        speed.removeModifier(SPEED_ID);
        if (amount != 0)
            speed.addTransientModifier(new AttributeModifier(SPEED_ID, "Helianthus debt", amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    // Once a second
    static void tick(ServerPlayer player)
    {
        Curse curse = curse(player);
        int hunger = curse.amount(Affix.HUNGER);
        if (hunger > 0)
            player.causeFoodExhaustion(HUNGER_PER_SECOND * hunger / 100);
        if (curse.has(Affix.PARTICLES) && !player.isSpectator() && !player.isInvisible())
            player.serverLevel().sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + 1, player.getZ(), 3, 0.3, 0.5, 0.3, 0);
    }

    @SubscribeEvent
    public void onXp(PlayerXpEvent.XpChange event)
    {
        int bonus = curse(event.getEntity()).amount(Affix.XP);
        if (bonus > 0 && event.getAmount() > 0)
        {
            double extra = event.getAmount() * bonus / 100.0;
            // Most orbs are too small for a whole point
            int whole = (int) extra;
            event.setAmount(event.getAmount() + whole + (event.getEntity().getRandom().nextDouble() < extra - whole ? 1 : 0));
        }
    }

    // The client gets the same bonus from the HUD packet
    @SubscribeEvent
    public void onBreakSpeed(PlayerEvent.BreakSpeed event)
    {
        event.setNewSpeed(event.getNewSpeed() * (1 + curse(event.getEntity()).amount(Affix.MINING_SPEED) / 100F));
    }

    @SubscribeEvent
    public void onHurt(LivingHurtEvent event)
    {
        float factor = 1;
        if (event.getSource().getEntity() instanceof ServerPlayer attacker && attacker != event.getEntity())
            factor *= 1 + curse(attacker).amount(Affix.DAMAGE) / 100F;
        if (event.getEntity() instanceof ServerPlayer victim)
        {
            Curse curse = curse(victim);
            factor *= 1 + curse.amount(Affix.DAMAGE_TAKEN) / 100F;
            if (event.getSource().is(DamageTypeTags.IS_FALL) || event.getSource().is(DamageTypeTags.IS_FIRE))
                factor *= 1 + curse.amount(Affix.FALL_AND_FIRE) / 100F;
        }
        if (factor != 1)
            event.setAmount(event.getAmount() * factor);
    }

    @SubscribeEvent
    public void onCrit(CriticalHitEvent event)
    {
        int chance = curse(event.getEntity()).amount(Affix.CRIT_AND_BOSS_LOOT);
        if (chance > 0 && !event.isVanillaCritical() && event.getEntity().getRandom().nextInt(100) < chance)
        {
            event.setDamageModifier(1.5F);
            event.setResult(Event.Result.ALLOW);
        }
    }

    @SubscribeEvent
    public void onHeal(LivingHealEvent event)
    {
        if (!(event.getEntity() instanceof ServerPlayer player))
            return;
        Curse curse = curse(player);
        int slower = curse.amount(Affix.SLOW_REGEN);
        boolean blocked = curse.has(Affix.NO_REGEN) && player.getFoodData().getFoodLevel() > 10;
        if (slower == 0 && !blocked || !isNatural())
            return;
        if (blocked)
        {
            // Vanilla takes this much food right after healing, which would be wasted here
            player.getFoodData().addExhaustion(-6 * event.getAmount());
            event.setCanceled(true);
        }
        else
            event.setAmount(event.getAmount() * Math.max(0, 100 - slower) / 100);
    }

    // The event does not tell potions and food apart. Only asked for players with one of the two affixes
    private static boolean isNatural()
    {
        return STACK.walk(frames -> frames.anyMatch(frame -> frame.getDeclaringClass() == FoodData.class));
    }

    @SubscribeEvent
    public void onEaten(LivingEntityUseItemEvent.Finish event)
    {
        if (!(event.getEntity() instanceof ServerPlayer player))
            return;
        int less = curse(player).amount(Affix.LESS_SATURATION);
        FoodProperties food = less == 0 ? null : event.getItem().getFoodProperties(player);
        if (food == null)
            return;
        float gained = food.getNutrition() * food.getSaturationModifier() * 2;
        player.getFoodData().setSaturation(Math.max(0, player.getFoodData().getSaturationLevel() - gained * Math.min(less, 100) / 100));
    }
}
