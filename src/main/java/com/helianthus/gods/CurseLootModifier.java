package com.helianthus.gods;

import com.helianthus.gods.config.Affix;
import com.helianthus.gods.state.Curse;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.Tags;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;

// Gives players with the right affix a chance to get each drop of an ore or a mob twice. Loot tables do not contain what a mob picked up
public final class CurseLootModifier extends LootModifier
{
    public static final Codec<CurseLootModifier> CODEC = RecordCodecBuilder.create(instance -> codecStart(instance).apply(instance, CurseLootModifier::new));

    public CurseLootModifier(LootItemCondition[] conditions)
    {
        super(conditions);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context)
    {
        BlockState block = context.getParamOrNull(LootContextParams.BLOCK_STATE);
        Entity entity = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        int chance = 0;
        if (block != null)
        {
            if (entity instanceof Player player && block.is(Tags.Blocks.ORES))
                chance = CurseEffects.curse(player).amount(Affix.LUCK);
        }
        else if (entity instanceof LivingEntity && !(entity instanceof Player) && context.getParamOrNull(LootContextParams.KILLER_ENTITY) instanceof Player killer)
        {
            Curse curse = CurseEffects.curse(killer);
            chance = curse.amount(Affix.LUCK) + (entity.getType().is(Tags.EntityTypes.BOSSES) ? curse.amount(Affix.CRIT_AND_BOSS_LOOT) : 0);
        }
        if (chance == 0)
            return loot;
        for (ItemStack stack : loot.toArray(new ItemStack[0]))
            // An ore that drops itself could be placed and mined again and again
            if ((block == null || !stack.is(block.getBlock().asItem())) && context.getRandom().nextInt(100) < chance)
                loot.add(stack.copy());
        return loot;
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec()
    {
        return CODEC;
    }
}
