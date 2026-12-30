package com.helianthus.core.text;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlaceholdersTest
{
    @Test
    void fillsEverySupportedKey()
    {
        Map<String, Object> values = Map.of(
                Placeholders.PLAYER, "Ada",
                Placeholders.HOUSE, "Sun",
                Placeholders.GOD, "Dawn",
                Placeholders.DEBT_TOTAL, 42,
                Placeholders.DEAL, "tithe");

        assertEquals("Ada of Sun owes Dawn 42 for tithe, Ada",
                Placeholders.format("{player} of {house} owes {god} {debt_total} for {deal}, {player}", values));
    }

    @Test
    void missingKeyStaysAsWrittenOrUsesFallback()
    {
        assertEquals("Ada {god}", Placeholders.format("{player} {god}", Map.of("player", "Ada")));
        assertEquals("Ada ?", Placeholders.format("{player} {god}", Map.of("player", "Ada"), "?"));
    }

    @Test
    void valuesAreInsertedLiterally()
    {
        assertEquals("$1 \\ {god}", Placeholders.format("{player}", Map.of("player", "$1 \\ {god}", "god", "Dawn")));
    }

    @Test
    void nullTemplateIsEmptyAndPlainBracesAreKept()
    {
        assertEquals("", Placeholders.format(null, Map.of()));
        assertEquals("{} {Not A Key} {", Placeholders.format("{} {Not A Key} {", Map.of(), "?"));
    }
}
