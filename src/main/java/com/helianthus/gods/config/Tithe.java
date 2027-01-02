package com.helianthus.gods.config;

/**
 * What a player can hand in at the altar of a god to owe that much less debt, perDay times between two daily resets.
 * Each tithe makes the next one surchargePercent more expensive, up to maxSurchargePercent. One such step wears off every decayDays.
 */
public record Tithe(String item, int amount, int debt, Integer surchargePercent, Integer maxSurchargePercent, Integer decayDays, Integer perDay)
{
    public Tithe
    {
        surchargePercent = surchargePercent == null ? 25 : surchargePercent;
        maxSurchargePercent = maxSurchargePercent == null ? 150 : maxSurchargePercent;
        decayDays = decayDays == null ? 3 : decayDays;
        perDay = perDay == null ? 1 : perDay;
    }

    public Tithe(String item, int amount, int debt)
    {
        this(item, amount, debt, null, null, null, null);
    }
}
