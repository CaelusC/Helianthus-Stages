package com.helianthus.gods.rule;

// What a player owns outside the gods' own state. take and removeLevels remove as much as there is.
public interface Purse
{
    int levels();

    void addLevels(int amount);

    void removeLevels(int amount);

    int count(String item);

    void give(String item, int amount);

    void take(String item, int amount);

    // Negative amounts make the player hungrier
    void addFood(int amount);

    void addEffect(String effect, int level, int seconds);
}
