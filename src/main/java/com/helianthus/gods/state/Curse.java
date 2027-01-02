package com.helianthus.gods.state;

import com.helianthus.gods.config.Affix;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

// The debt tier of a player, with the affixes that are active right now. Stored whole, so it works before the config is looked at. 0 is no tier
public record Curse(int tier, String name, boolean forsaken, List<Affix> upsides, List<Affix> downsides)
{
    public static final Curse NONE = new Curse(0, "", false, List.of(), List.of());

    public int amount(String type)
    {
        return Stream.concat(upsides.stream(), downsides.stream()).filter(affix -> affix.type().equals(type)).mapToInt(Affix::amount).sum();
    }

    public boolean has(String type)
    {
        return Stream.concat(upsides.stream(), downsides.stream()).anyMatch(affix -> affix.type().equals(type));
    }

    public static String text(List<Affix> affixes)
    {
        return affixes.stream().map(Affix::text).collect(Collectors.joining(", "));
    }
}
