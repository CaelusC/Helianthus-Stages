package com.helianthus.gods.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GodsConfigLoaderTest
{
    @TempDir
    Path dir;

    private final GodsConfigLoader loader = new GodsConfigLoader(item -> item.startsWith("minecraft:"), effect -> effect.startsWith("minecraft:"));

    @BeforeEach
    void loadDefaults()
    {
        assertEquals(List.of(), loader.reload(dir));
    }

    @Test
    void bundledSamplesAreCompleteAndValid()
    {
        GodsConfig config = loader.get();
        assertEquals(config.houses().size(), config.gods().size());
        for (God god : config.gods())
        {
            assertTrue(god.deals().size() >= 4 && god.deals().size() <= 5, god.id());
            assertTrue(god.deals().stream().anyMatch(DealDef::deceptive), god.id());
            assertTrue(god.deals().stream().anyMatch(deal -> !deal.deceptive()), god.id());
            assertFalse(god.events().isEmpty(), god.id());
            for (String trigger : List.of(LineDef.GREET, LineDef.NO_OFFER, LineDef.ACCEPT, LineDef.DECLINE))
                assertTrue(god.lines().stream().anyMatch(line -> line.on().equals(trigger) && line.when().equals(Condition.ALWAYS)), god.id() + " " + trigger);
        }
    }

    @Test
    void anyInvalidFileKeepsTheWholePreviousConfig() throws IOException
    {
        GodsConfig before = loader.get();
        Path folder = dir.resolve("gods").resolve(before.gods().get(0).id());
        Files.writeString(folder.resolve("god.json"), Files.readString(folder.resolve("god.json")).replace("[Decline]", "[No]"));
        Files.writeString(folder.resolve("deals/broken.json"), "{\"id\": \"broken\", \"name\": ");

        List<String> errors = loader.reload(dir);

        assertEquals(1, errors.size(), errors::toString);
        assertTrue(errors.get(0).startsWith("gods/" + folder.getFileName() + "/deals/broken.json: "), errors.get(0));
        assertSame(before, loader.get());

        Files.delete(folder.resolve("deals/broken.json"));
        assertEquals(List.of(), loader.reload(dir));
        assertEquals("[No]", loader.get().gods().get(0).def().declineLabel());
    }

    @Test
    void hiddenCostsAndTheDeceptiveFlagMustAgree() throws IOException
    {
        assertRejected(deal("false", "[{\"type\": \"debt\", \"amount\": 1}]", "levels"), "$.hiddenCost: only allowed when deceptive is true");
        assertRejected(deal("true", "[]", "levels"), "$.hiddenCost: is required when deceptive is true");
    }

    @Test
    void unknownEffectsAndItemsAreRejected() throws IOException
    {
        assertRejected(deal("false", "[]", "luck"), "$.gain[0].type: must be one of [debt, effect, food, item, levels, max_health]");
        assertRejected(deal("false", "[]", "item\", \"item\": \"other:thing"), "$.gain[0].item: unknown item 'other:thing'");
        assertRejected(deal("false", "[]", "effect\", \"seconds\": 5, \"effect\": \"other:curse"), "$.gain[0].effect: unknown status effect 'other:curse'");
        assertRejected(deal("false", "[]", "effect\", \"effect\": \"minecraft:luck"), "$.gain[0].seconds: must be above 0 for status effects and is not allowed for others");
    }

    @Test
    void deletedSampleGodIsNotWrittenAgain() throws IOException
    {
        int before = loader.get().gods().size();
        Path folder = dir.resolve("gods").resolve(loader.get().gods().get(0).id());
        try (Stream<Path> files = Files.walk(folder))
        {
            for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList())
                Files.delete(file);
        }

        assertEquals(List.of(), loader.reload(dir));
        assertEquals(before - 1, loader.get().gods().size());
    }

    @Test
    void stageConditionsAreValidated() throws IOException
    {
        String deal = deal("false", "[]", "levels");
        String open = deal.substring(0, deal.length() - 1) + ", \"when\": ";
        assertRejected(open + "{\"stage\": \" \"}}", "$.when.stage: is required");
        assertRejected(open + "{\"stage\": \"a\", \"notStage\": \"a\"}}", "$.when.notStage: must differ from stage");
    }

    @Test
    void altarIsRequiredUnlessTurnedOff() throws IOException
    {
        assertTrue(loader.get().settings().requireAltarForGods());
        Files.writeString(dir.resolve("settings.json"), "{}");
        assertEquals(List.of(), loader.reload(dir));
        assertTrue(loader.get().settings().requireAltarForGods());
        Files.writeString(dir.resolve("settings.json"), "{\"require_altar_for_gods\": false}");
        assertEquals(List.of(), loader.reload(dir));
        assertFalse(loader.get().settings().requireAltarForGods());
        // An instance from before this file gets it on the next load
        Files.delete(dir.resolve("settings.json"));
        assertEquals(List.of(), loader.reload(dir));
        assertTrue(loader.get().settings().requireAltarForGods());
    }

    @Test
    void settingsAndRequestsAreValidated() throws IOException
    {
        assertEquals(GodsSettings.DEFAULT, loader.get().settings());
        for (String bad : List.of("\"rotation_hours\": 1", "\"deals_per_day\": 0", "\"global_request_cooldown_days\": 6", "\"global_request_boss_bar_hours\": 13"))
        {
            Files.writeString(dir.resolve("settings.json"), "{" + bad + "}");
            assertEquals(1, loader.reload(dir).size(), bad);
        }
        Files.writeString(dir.resolve("settings.json"), "{}");

        Path file = dir.resolve("gods/" + loader.get().gods().get(0).id() + "/requests/tax.json");
        Files.createDirectories(file.getParent());
        String json = "{\"id\": \"tax\", \"name\": \"Tax\", \"text\": \"Pay\", \"reason\": \"impatience\", \"weight\": 1, \"item\": \"minecraft:bread\", \"amount\": 1,"
                + " \"penalty\": [{\"type\": \"debt\", \"amount\": 1}]}";
        Files.writeString(file, json);
        assertEquals(List.of(), loader.reload(dir));
        assertEquals(1, loader.get().gods().get(0).requests().size());
        Files.writeString(file, json.replace("impatience", "boredom"));
        assertTrue(loader.reload(dir).get(0).contains("$.reason: must be one of"));
        Files.writeString(file, json.replace("{\"type\": \"debt\", \"amount\": 1}", ""));
        assertTrue(loader.reload(dir).get(0).contains("$.penalty: at least one effect is required"));
    }

    private void assertRejected(String json, String error) throws IOException
    {
        String god = loader.get().gods().get(0).id();
        Files.writeString(dir.resolve("gods/" + god + "/deals/test.json"), json);
        assertEquals(List.of("gods/" + god + "/deals/test.json: " + error), loader.reload(dir));
    }

    private static String deal(String deceptive, String hiddenCost, String gainType)
    {
        return "{\"id\": \"test\", \"name\": \"Test\", \"pitch\": \"Test\", \"weight\": 1, \"deceptive\": " + deceptive
                + ", \"gain\": [{\"amount\": 1, \"type\": \"" + gainType + "\"}], \"hiddenCost\": " + hiddenCost + "}";
    }
}
