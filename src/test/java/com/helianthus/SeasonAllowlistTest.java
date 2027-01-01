package com.helianthus;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.helianthus.stages.ceremony.StageGate;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.HouseConfig;
import com.helianthus.stages.config.StageConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The live Season 1 tiers. The GameTest resolves the vanilla items, tags and recipes
class SeasonAllowlistTest
{
    private static final Path CONFIGS = Path.of(System.getProperty("helianthus.projectDir"), "modpack_configs");
    private static final Path SEASON = CONFIGS.resolve("season_1/config");
    private static final List<String> TIERS = List.of("exempt", "novice_tier", "apprentice_tier", "master_tier", "grandmaster_tier");

    private JsonObject allowlist;
    private final Map<String, JsonObject> tiers = new LinkedHashMap<>();

    @BeforeEach
    void load(@TempDir Path temp) throws IOException
    {
        Files.copy(CONFIGS.resolve("helianthus_stages/gate.json"), temp.resolve(ConfigManager.GATE_FILE));
        Files.copy(SEASON.resolve("helianthus_stages/stages.json"), temp.resolve(ConfigManager.STAGES_FILE));
        Files.copy(CONFIGS.resolve("examples/season_1/helianthus_stages/houses.json"), temp.resolve(ConfigManager.HOUSES_FILE));
        ConfigManager.load(temp);
        assertEquals(List.of(), ConfigManager.getLastErrors());
        allowlist = read(SEASON.resolve("helianthus_allowlist.json"));
        tiers.put("exempt", allowlist.getAsJsonObject("exempt"));
        allowlist.getAsJsonObject("stages").entrySet().forEach(stage -> tiers.put(stage.getKey(), stage.getValue().getAsJsonObject()));
    }

    @Test
    void stagesFormOneChainForAllThreeHouses()
    {
        assertEquals(TIERS, List.copyOf(tiers.keySet()));
        assertEquals(3, ConfigManager.getHouses().size());
        Set<String> unlocked = new HashSet<>();
        for (StageConfig stage : ConfigManager.getStages())
        {
            assertEquals(List.of(stage.id()), StageGate.nextTier(ConfigManager.getStages(), unlocked::contains, null));
            unlocked.add(stage.id());
        }
        assertEquals(TIERS.subList(1, 5), ConfigManager.getStages().stream().map(StageConfig::astagesStage).toList());
    }

    @Test
    void dimensionsOpenInOrder()
    {
        Map<String, String> dimensions = new HashMap<>();
        allowlist.getAsJsonObject("dimensions").entrySet().forEach(entry -> dimensions.put(entry.getKey(), entry.getValue().getAsString()));
        assertEquals(Map.of("minecraft:the_nether", "apprentice_tier", "twilightforest:twilight_forest", "master_tier",
                "minecraft:the_end", "grandmaster_tier"), dimensions);
    }

    @Test
    void everythingIsListedOnceAndHeldItemsWaitForTheirMod()
    {
        Map<String, String> seen = new HashMap<>();
        Map<String, Integer> mods = new HashMap<>(Map.of("minecraft", 0));
        tiers.forEach((tier, lists) -> strings(lists, "mods").forEach(mod -> assertNull(mods.put(mod, TIERS.indexOf(tier)), mod)));
        tiers.forEach((tier, lists) -> {
            for (String kind : List.of("tags", "items"))
                strings(lists, kind).forEach(id -> assertNull(seen.put(kind + id, tier), id + " is listed twice"));
            // An item of a mod that no tier opens would never be locked
            strings(lists, "items").forEach(id -> assertTrue(mods.containsKey(id.split(":")[0]), id));
        });
    }

    @Test
    void freshPlayersCanSurviveAndReachNovice()
    {
        assertTrue(strings(tiers.get("exempt"), "mods").containsAll(Set.of("notreepunching", "rightclickharvest", "map_atlases", "comfortable_campfires")));
        assertTrue(strings(tiers.get("exempt"), "items").containsAll(Set.of("minecraft:flint", "minecraft:crafting_table", "minecraft:furnace",
                "minecraft:campfire", "minecraft:torch", "minecraft:bread", "minecraft:stone_pickaxe", "minecraft:iron_pickaxe", "minecraft:shield", "minecraft:bucket")));
        assertTrue(strings(tiers.get("exempt"), "tags").containsAll(Set.of("minecraft:logs", "minecraft:planks", "minecraft:beds", "minecraft:coals",
                "forge:ores/iron", "forge:raw_materials", "forge:ingots/iron", "forge:rods/wooden", "forge:chests/wooden")));
    }

    @Test
    void masterCutterAndWorkersWaitForNovice()
    {
        tiers.forEach((tier, lists) -> {
            assertEquals(tier.equals("novice_tier"), strings(lists, "recipes").contains("master_cutter"), tier);
            assertEquals(tier.equals("novice_tier"), strings(lists, "items").contains("minecraft:stonecutter"), tier);
            assertEquals(tier.equals("novice_tier"), strings(lists, "mods").contains("workers"), tier);
        });
    }

    @Test
    void houseMonopoliesAreNotInTierZero() throws IOException
    {
        JsonObject monopolies = read(CONFIGS.resolve("mock/season_1/kubejs/config/helianthus_monopolies.json"));
        assertEquals(Set.copyOf(ConfigManager.getHouses().stream().map(HouseConfig::team).toList()), monopolies.keySet());
        Set<String> open = strings(tiers.get("exempt"), "items");
        monopolies.entrySet().forEach(house -> strings(house.getValue().getAsJsonObject(), "items")
                .forEach(item -> assertTrue(!open.contains(item), item)));
        // Gold blocks only open through this tag
        assertTrue(strings(tiers.get("novice_tier"), "tags").contains("forge:storage_blocks/gold"));
    }

    private static Set<String> strings(JsonObject tier, String key)
    {
        Set<String> values = new HashSet<>();
        if (tier.has(key))
            for (JsonElement value : tier.getAsJsonArray(key))
                assertTrue(values.add(value.getAsString()), value + " is listed twice");
        return values;
    }

    private static JsonObject read(Path file) throws IOException
    {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }
}
