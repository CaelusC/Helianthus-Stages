package com.helianthus.gods.config;

// One part of a debt tier. text is what players read. amount is in percent, for max_health in half hearts, and unused for particles and no_regen.
public record Affix(String type, int amount, String text)
{
    // Upsides
    public static final String XP = "xp";
    public static final String LUCK = "luck";
    public static final String SPEED = "speed";
    public static final String DEAL_PAYOUT = "deal_payout";
    public static final String MINING_SPEED = "mining_speed";
    public static final String DAMAGE = "damage";
    public static final String RARE_DEALS = "rare_deals";
    public static final String CRIT_AND_BOSS_LOOT = "crit_and_boss_loot";

    // Downsides. hunger is in percent of the vanilla Hunger effect
    public static final String HUNGER = "hunger";
    public static final String PARTICLES = "particles";
    public static final String SLOW_REGEN = "slow_regen";
    public static final String MAX_HEALTH = "max_health";
    public static final String FALL_AND_FIRE = "fall_and_fire";
    public static final String LESS_SATURATION = "less_saturation";
    public static final String DAMAGE_TAKEN = "damage_taken";
    public static final String NO_REGEN = "no_regen";
}
