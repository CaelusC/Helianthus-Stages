package com.helianthus.gods.config;

// homeHouse applies to players of the god's own house, offHouse to everyone else including players without a house
public record GodDef(String id, String name, String color, String house, Weighting homeHouse, Weighting offHouse,
                     int offerCooldownSeconds, int offerExpirySeconds, String acceptLabel, String declineLabel)
{
}
