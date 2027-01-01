package com.helianthus;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.helianthus.stages.ceremony.StageGate;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.HouseConfig;
import com.helianthus.stages.config.StageConfig;
import dev.ftb.mods.ftblibrary.snbt.SNBT;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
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
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The live Season 1 tiers. The GameTest resolves the vanilla items, tags and recipes
class SeasonAllowlistTest
{
    private static final Path CONFIGS = Path.of(System.getProperty("helianthus.projectDir"), "modpack_configs");
    private static final Path SEASON = CONFIGS.resolve("season_1/config");
    private static final List<String> TIERS = List.of("exempt", "novice_tier", "apprentice_tier", "master_tier", "grandmaster_tier");
    private static final Path CHAPTERS = SEASON.resolve("ftbquests/quests/chapters");
    // Tags need a running game to resolve, so quest items that the allowlist only opens through a tag are named here
    private static final Map<String, String> ITEM_TAGS = Map.of(
            "minecraft:chest", "forge:chests/wooden",
            "minecraft:wheat", "forge:crops/wheat",
            "minecraft:carrot", "forge:crops/carrot",
            "minecraft:string", "forge:string",
            "minecraft:mossy_cobblestone", "forge:cobblestone/mossy",
            "minecraft:diamond", "forge:gems/diamond",
            "minecraft:emerald", "forge:gems/emerald",
            "minecraft:blaze_rod", "forge:rods/blaze");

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

    // A quest without a tier tag is Tier 0
    @Test
    void sharedQuestsOnlyNeedWhatIsOpen() throws IOException
    {
        Map<String, CompoundTag> quests = sharedQuests();
        quests.forEach((id, quest) -> {
            String title = quest.getString("title");
            int tier = tier(quest);
            for (Tag entry : quest.getList("dependencies", Tag.TAG_STRING))
            {
                assertTrue(quests.containsKey(entry.getAsString()), title + " depends on a quest outside the shared chapters");
                assertTrue(tier(quests.get(entry.getAsString())) <= tier, title + " depends on a later tier");
            }
            assertTrue(!quest.getList("tasks", Tag.TAG_COMPOUND).isEmpty(), title);
            for (String list : List.of("tasks", "rewards"))
                for (Tag entry : quest.getList(list, Tag.TAG_COMPOUND))
                {
                    CompoundTag part = (CompoundTag) entry;
                    assertTrue(Set.of("item", "checkmark", "dimension", "xp").contains(part.getString("type")), title + ": " + part);
                    if (part.contains("item"))
                        assertTrue(opensWith(part.getString("item")) <= tier, title + ": " + part);
                    if (part.contains("dimension"))
                        assertEquals(TIERS.get(tier), allowlist.getAsJsonObject("dimensions").get(part.getString("dimension")).getAsString(), title);
                }
        });
        // Every quest is reachable from one without dependencies
        Set<String> done = new HashSet<>();
        while (quests.entrySet().stream().filter(quest -> quest.getValue().getList("dependencies", Tag.TAG_STRING).stream()
                .allMatch(id -> done.contains(id.getAsString()))).map(quest -> done.add(quest.getKey())).toList().contains(true));
        assertEquals(quests.keySet(), done);
    }

    @Test
    void sharedQuestsExplainThemselvesAndLeaveHousesAlone() throws IOException
    {
        for (CompoundTag quest : sharedQuests().values())
            for (String part : List.of("What to do:", "Why it matters:", "Co-op tip:"))
                assertTrue(quest.getList("description", Tag.TAG_STRING).stream().anyMatch(line -> line.getAsString().contains(part)), quest.getString("title") + ": " + part);
        for (Path file : chapters())
        {
            String text = Files.readString(file);
            assertTrue(!text.matches("(?s).*(house_\\w+_member|gate ready|\"command\").*"), file.toString());
        }
    }

    private static List<Path> chapters() throws IOException
    {
        try (Stream<Path> files = Files.list(CHAPTERS))
        {
            return files.filter(file -> file.getFileName().toString().startsWith("shared_")).sorted().toList();
        }
    }

    private static Map<String, CompoundTag> sharedQuests() throws IOException
    {
        assertEquals(List.of("shared_commons.snbt", "shared_foundations.snbt", "shared_frontier.snbt"),
                chapters().stream().map(file -> file.getFileName().toString()).toList());
        Map<String, CompoundTag> quests = new LinkedHashMap<>();
        Set<String> ids = new HashSet<>();
        for (Path file : chapters())
        {
            CompoundTag chapter = SNBT.read(file);
            assertNotNull(chapter, file.toString());
            assertTrue(ids.add(chapter.getString("id")), file.toString());
            for (Tag entry : chapter.getList("quests", Tag.TAG_COMPOUND))
            {
                CompoundTag quest = (CompoundTag) entry;
                quests.put(quest.getString("id"), quest);
                assertTrue(ids.add(quest.getString("id")), quest.getString("id"));
                for (String list : List.of("tasks", "rewards"))
                    quest.getList(list, Tag.TAG_COMPOUND).forEach(part -> assertTrue(ids.add(((CompoundTag) part).getString("id")), part.toString()));
            }
        }
        return quests;
    }

    private static int tier(CompoundTag quest)
    {
        return quest.contains("tags") ? TIERS.indexOf(quest.getList("tags", Tag.TAG_STRING).getString(0)) : 0;
    }

    // Single items win over their mod, as in helianthus_gating.js
    private int opensWith(String item)
    {
        for (String tier : TIERS)
            if (strings(tiers.get(tier), "items").contains(item) || strings(tiers.get(tier), "tags").contains(ITEM_TAGS.getOrDefault(item, "")))
                return TIERS.indexOf(tier);
        for (String tier : TIERS)
            if (strings(tiers.get(tier), "mods").contains(item.split(":")[0]))
                return TIERS.indexOf(tier);
        throw new AssertionError("No tier opens " + item);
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
