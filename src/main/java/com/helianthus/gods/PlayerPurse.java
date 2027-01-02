package com.helianthus.gods;

import com.helianthus.gods.rule.Purse;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;

record PlayerPurse(ServerPlayer player) implements Purse
{
    @Override
    public int levels()
    {
        return player.experienceLevel;
    }

    @Override
    public void addLevels(int amount)
    {
        player.giveExperienceLevels(amount);
    }

    @Override
    public void removeLevels(int amount)
    {
        player.giveExperienceLevels(-Math.min(amount, player.experienceLevel));
    }

    @Override
    public int count(String item)
    {
        return player.getInventory().countItem(item(item));
    }

    @Override
    public void give(String item, int amount)
    {
        Item type = item(item);
        for (int left = amount; left > 0; )
        {
            ItemStack stack = new ItemStack(type);
            stack.setCount(Math.min(left, stack.getMaxStackSize()));
            left -= stack.getCount();
            // Drops what does not fit
            player.getInventory().placeItemBackInInventory(stack);
        }
    }

    @Override
    public void take(String item, int amount)
    {
        Item type = item(item);
        player.getInventory().clearOrCountMatchingItems(stack -> stack.is(type), amount, player.inventoryMenu.getCraftSlots());
        player.containerMenu.broadcastChanges();
    }

    // Saturation goes along, otherwise a full player would not feel the loss
    @Override
    public void addFood(int amount)
    {
        FoodData food = player.getFoodData();
        food.setFoodLevel(Math.max(0, Math.min(20, food.getFoodLevel() + amount)));
        food.setSaturation(Math.max(0, Math.min(food.getFoodLevel(), food.getSaturationLevel() + amount)));
    }

    // Milk does not cure what a god gave
    @Override
    public void addEffect(String effect, int level, int seconds)
    {
        MobEffectInstance instance = new MobEffectInstance(ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation(effect)), seconds * 20, level - 1);
        instance.setCurativeItems(new ArrayList<>());
        player.addEffect(instance);
    }

    // Puts back an effect that the player has to bear but lost, such as by dying
    void keepEffect(String effect, int level, int seconds)
    {
        MobEffect type = ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation(effect));
        if (type == null)
            return;
        MobEffectInstance current = player.getEffect(type);
        // The effect counts ticks and the saved time is real time, so they may be a little apart
        if (current == null || current.getAmplifier() < level - 1
                || current.getAmplifier() == level - 1 && !current.isInfiniteDuration() && current.getDuration() < (seconds - 5) * 20)
            addEffect(effect, level, seconds);
    }

    private static Item item(String id)
    {
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
    }
}
