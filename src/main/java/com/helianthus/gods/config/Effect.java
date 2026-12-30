package com.helianthus.gods.config;

// item is only set for the item type. max_health is in half hearts.
public record Effect(String type, int amount, String item)
{
    public static final String LEVELS = "levels";
    public static final String ITEM = "item";
    public static final String MAX_HEALTH = "max_health";
    public static final String DEBT = "debt";

    public Effect withAmount(int newAmount)
    {
        return new Effect(type, newAmount, item);
    }
}
