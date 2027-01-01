package com.helianthus.gods.config;

// item is only set for the item type, effect (a status effect id) and seconds only for the effect type, where amount is
// the level. max_health is in half hearts, food in half drumsticks.
public record Effect(String type, int amount, String item, String effect, int seconds)
{
    public static final String LEVELS = "levels";
    public static final String ITEM = "item";
    public static final String MAX_HEALTH = "max_health";
    public static final String DEBT = "debt";
    public static final String FOOD = "food";
    public static final String EFFECT = "effect";

    public Effect(String type, int amount, String item)
    {
        this(type, amount, item, null, 0);
    }

    // A status effect lasts longer or shorter instead of changing its level
    public Effect scale(double factor)
    {
        return type.equals(EFFECT) ? new Effect(type, amount, item, effect, scale(seconds, factor)) : new Effect(type, scale(amount, factor), item);
    }

    private static int scale(int value, double factor)
    {
        return (int) Math.max(1, Math.round(value * factor));
    }
}
