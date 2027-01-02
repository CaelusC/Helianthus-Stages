package com.helianthus.gods.config;

// What a player can always hand in at the altar of a god, as often as they like, to owe that much less debt
public record Tithe(String item, int amount, int debt)
{
}
