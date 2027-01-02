package com.helianthus.gods.config;

// debtLimit and tithe are optional, but a god with a limit needs a tithe.
// homeHouse applies to players of the god's own house, offHouse to everyone else including players without a house
public record GodDef(String id, String name, String color, String house, Weighting homeHouse, Weighting offHouse,
                     String acceptLabel, String declineLabel, DebtLimit debtLimit, Tithe tithe)
{
    public GodDef(String id, String name, String color, String house, Weighting homeHouse, Weighting offHouse, String acceptLabel, String declineLabel)
    {
        this(id, name, color, house, homeHouse, offHouse, acceptLabel, declineLabel, null, null);
    }
}
