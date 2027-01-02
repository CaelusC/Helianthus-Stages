package com.helianthus;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.helianthus.gods.config.DealDef;
import com.helianthus.gods.config.Effect;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodsConfigLoader;
import com.helianthus.gods.config.RequestDef;
import com.helianthus.stages.ceremony.StageGate;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.HouseConfig;
import com.helianthus.stages.config.StageConfig;
import dev.ftb.mods.ftblibrary.snbt.SNBT;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    private static final Map<String, String> ITEM_TAGS = Map.ofEntries(
            Map.entry("minecraft:chest", "forge:chests/wooden"),
            Map.entry("minecraft:wheat", "forge:crops/wheat"),
            Map.entry("minecraft:carrot", "forge:crops/carrot"),
            Map.entry("minecraft:potato", "forge:crops/potato"),
            Map.entry("minecraft:beetroot", "forge:crops/beetroot"),
            Map.entry("minecraft:white_bed", "minecraft:beds"),
            Map.entry("minecraft:poppy", "minecraft:flowers"),
            Map.entry("minecraft:chiseled_sandstone", "forge:sandstone"),
            Map.entry("minecraft:coal", "minecraft:coals"),
            Map.entry("minecraft:leather", "forge:leather"),
            Map.entry("minecraft:redstone", "forge:dusts/redstone"),
            Map.entry("minecraft:copper_ingot", "forge:ingots/copper"),
            Map.entry("minecraft:iron_block", "forge:storage_blocks/iron"),
            Map.entry("minecraft:lapis_lazuli", "forge:gems/lapis"),
            Map.entry("minecraft:amethyst_shard", "forge:gems/amethyst"),
            Map.entry("minecraft:string", "forge:string"),
            Map.entry("minecraft:mossy_cobblestone", "forge:cobblestone/mossy"),
            Map.entry("minecraft:diamond", "forge:gems/diamond"),
            Map.entry("minecraft:emerald", "forge:gems/emerald"),
            Map.entry("minecraft:blaze_rod", "forge:rods/blaze"),
            Map.entry("minecraft:gold_block", "forge:storage_blocks/gold"),
            Map.entry("minecraft:iron_ingot", "forge:ingots/iron"),
            Map.entry("minecraft:gold_ingot", "forge:ingots/gold"),
            Map.entry("minecraft:netherite_ingot", "forge:ingots/netherite"));

    // Mods in the pack that the allowlist does not name, so their items are never locked
    private static final Set<String> UNLISTED_MODS = Set.of("wares", "sophisticatedbackpacks", "chipped", "mcwfurnitures", "supplementaries");
    // The hand-ins that ready a house for the next tier. Players have claimed them, so the ids must stay
    private static final Map<String, List<String>> HAND_INS = Map.of(
            "greed", List.of("4E18010400002001", "4E18010A00002001", "4E18011000002001", "4E18011500002001"),
            "gluttony", List.of("4E18020400002001", "4E18020A00002001", "4E18021000002001", "4E18021500002001"),
            "vanity", List.of("4E18030400002001", "4E18030A00002001", "4E18030F00002001", "4E18031400002001"));
    // Mods that a text can describe without naming them
    private static final String NAME_DROPS = "Incendium|YUNG|Moog|Mowzie|Cataclysm|SOL: Valheim|'s Delight|Ravage|Quark|Chipped|Macaw|Supplementaries"
            + "|Hardcore Revival|Apothic|Better Combat|Valkyrien|Eureka|Vintage Improvements|Vinery|Easy NPC|Bosses of Mass Destruction|End Remastered";

    // The groups of the quest book from top to bottom, with their chapters in order. The first one holds the houses
    private static final Map<String, List<String>> GROUPS = new LinkedHashMap<>();

    static
    {
        GROUPS.put("Your House", List.of("greed", "gluttony", "vanity"));
        GROUPS.put("Main Progression", List.of("shared_foundations", "shared_frontier"));
        GROUPS.put("World \\& Utility", List.of("world_utility", "towns_and_kin", "the_hunt", "hearth_and_craft"));
    }

    private static final Set<String> TASKS = Set.of("item", "checkmark", "dimension", "kill");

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

    // Mods and items the live pack does not have
    @Test
    void nothingRefersToWhatThePackLacks() throws IOException
    {
        for (String file : List.of("helianthus_allowlist.json", "ftbquests/quests/data.snbt", "ftbquests/quests/chapter_groups.snbt"))
            assertFalse(Files.readString(SEASON.resolve(file)).matches("(?s).*(vintageimprovements|soul_devourer|stellar_catalyst|infused_endshelf).*"), file);
        assertTrue(strings(tiers.get("master_tier"), "mods").contains("vintage"));
        try (Stream<Path> files = Files.list(CHAPTERS))
        {
            for (Path file : files.toList())
                assertFalse(Files.readString(file).matches("(?s).*(vintageimprovements|soul_devourer|stellar_catalyst|infused_endshelf|Serene Seasons|Easy Magic).*"), file.toString());
        }
        assertEquals("Helianthus Season 1", SNBT.read(SEASON.resolve("ftbquests/quests/data.snbt")).getString("title"));
    }

    @Test
    void quarkCannotSkipNoTreePunching() throws IOException
    {
        String script = Files.readString(CONFIGS.resolve("season_1/kubejs/server_scripts/helianthus_recipes.js"));
        for (String part : List.of("'quark:tweaks/crafting/utility/tools/'", "'minecraft:'", "'stone_sword'", "'stone_pickaxe'", "'stone_axe'", "'stone_shovel'", "'stone_hoe'"))
            assertTrue(script.contains(part), part);
    }

    // A deal without a stage is open from the first day, so it may neither give nor ask for anything of a later tier
    @Test
    void godDealsWaitForTheStageOfTheirItems()
    {
        GodsConfigLoader loader = new GodsConfigLoader(item -> true, effect -> true);
        assertEquals(List.of(), loader.reload(CONFIGS.resolve("examples/season_1/helianthus_gods")));
        assertTrue(loader.get().settings().requireAltarForGods());
        for (God god : loader.get().gods())
            for (DealDef deal : god.deals())
            {
                int tier = deal.when().stage() == null ? 0 : TIERS.indexOf(deal.when().stage());
                assertTrue(tier >= 0, deal.id() + " names an unknown stage");
                Stream.of(deal.gain(), deal.cost(), deal.hiddenCost()).flatMap(List::stream).filter(effect -> effect.item() != null)
                        .forEach(effect -> assertTrue(opensWith(effect.item()) <= tier, god.id() + "/" + deal.id() + ": " + effect.item()));
                // Paying with items or levels is only a purchase. Every deal also has to hurt
                assertTrue(Stream.concat(deal.cost().stream(), deal.hiddenCost().stream()).anyMatch(effect ->
                        !effect.type().equals(Effect.ITEM) && !effect.type().equals(Effect.LEVELS)), god.id() + "/" + deal.id() + " has no drawback");
            }
        for (God god : loader.get().gods())
        {
            // Otherwise an early debt could not be paid back
            assertEquals(0, opensWith(god.def().tithe().item()), god.id() + " asks for a tithe of a later tier");
            assertTrue(god.def().debtLimit().cap() > 0, god.id());
            assertTrue(god.deals().size() >= 10, god.id() + " runs out of deals too soon");
            assertEquals(3, god.requests().stream().map(RequestDef::reason).distinct().count(), god.id());
            // A request can come on the first day
            god.requests().forEach(request -> assertEquals(0, opensWith(request.item()), request.id()));
        }
    }

    @Test
    void chaptersSitInTheirGroupsInOrder() throws IOException
    {
        CompoundTag file = SNBT.read(SEASON.resolve("ftbquests/quests/chapter_groups.snbt"));
        assertNotNull(file);
        List<CompoundTag> groups = file.getList("chapter_groups", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
        assertEquals(List.copyOf(GROUPS.keySet()), groups.stream().map(group -> group.getString("title")).toList());
        assertEquals(groups.size(), groups.stream().map(group -> group.getString("id")).distinct().count());
        Set<String> expected = new HashSet<>();
        for (CompoundTag group : groups)
        {
            List<String> names = GROUPS.get(group.getString("title"));
            expected.addAll(names);
            for (int i = 0; i < names.size(); i++)
            {
                CompoundTag chapter = SNBT.read(CHAPTERS.resolve(names.get(i) + ".snbt"));
                assertNotNull(chapter, names.get(i));
                assertEquals(group.getString("id"), chapter.getString("group"), names.get(i));
                assertEquals(i, chapter.getInt("order_index"), names.get(i));
            }
        }
        try (Stream<Path> files = Files.list(CHAPTERS))
        {
            assertEquals(expected, Set.copyOf(files.map(path -> path.getFileName().toString().replace(".snbt", "")).toList()));
        }
    }

    // FTB Quests shows an error instead of the text when an & is neither escaped nor a color code
    @Test
    void everyQuestTellsItsOwnStory() throws IOException
    {
        Set<String> titles = new HashSet<>();
        for (List<String> names : GROUPS.values())
            for (String name : names)
            {
                CompoundTag chapter = SNBT.read(CHAPTERS.resolve(name + ".snbt"));
                assertNotNull(chapter, name);
                for (CompoundTag quest : quests(chapter))
                {
                    String title = quest.getString("title");
                    assertTrue(!title.isBlank() && titles.add(title), name + ": '" + title + "' is missing or used twice");
                    List<String> lines = quest.getList("description", Tag.TAG_STRING).stream().map(Tag::getAsString).toList();
                    assertTrue(lines.stream().filter(line -> !line.isBlank()).count() >= 2, title + " needs at least two paragraphs");
                    String text = title + " " + String.join(" ", lines);
                    assertFalse(text.matches(".*(What to do:|Why it matters:|Co-op tip:|/god speak|/tag ).*"), title);
                    assertFalse(text.matches(".*(" + NAME_DROPS + ").*"), title + " drops a mod name");
                    assertFalse(text.replace("\\&", "").contains("&"), title + " has an unescaped &");
                }
            }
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
                    assertTrue((list.equals("tasks") ? TASKS : Set.of("item", "xp")).contains(part.getString("type")), title + ": " + part);
                    if (part.contains("item"))
                        assertTrue(opensWith(part.getString("item")) <= tier, title + ": " + part);
                    if (part.contains("dimension"))
                        assertEquals(TIERS.get(tier), allowlist.getAsJsonObject("dimensions").get(part.getString("dimension")).getAsString(), title);
                    if (part.contains("entity"))
                        assertTrue(killableFrom(part.getString("entity")) <= tier, title + ": " + part);
                }
        });
        // Every quest is reachable from one without dependencies
        Set<String> done = new HashSet<>();
        while (quests.entrySet().stream().filter(quest -> quest.getValue().getList("dependencies", Tag.TAG_STRING).stream()
                .allMatch(id -> done.contains(id.getAsString()))).map(quest -> done.add(quest.getKey())).toList().contains(true));
        assertEquals(quests.keySet(), done);
    }

    @Test
    void sharedQuestsLeaveHousesAlone() throws IOException
    {
        for (Path file : chapters())
        {
            String text = Files.readString(file);
            assertTrue(!text.matches("(?s).*(house_\\w+_member|gate ready|\"command\").*"), file.toString());
        }
    }

    @Test
    void houseChaptersAreGatedTrees() throws IOException
    {
        Map<String, CompoundTag> chapters = new LinkedHashMap<>();
        Set<String> ids = new HashSet<>();
        try (Stream<Path> files = Files.list(CHAPTERS))
        {
            for (Path file : files.sorted().toList())
            {
                CompoundTag chapter = SNBT.read(file);
                assertNotNull(chapter, file.toString());
                String name = file.getFileName().toString().replace(".snbt", "");
                assertEquals(name, chapter.getString("filename"));
                chapters.put(name, chapter);
                assertTrue(ids.add(chapter.getString("id")), name);
                for (CompoundTag quest : quests(chapter))
                {
                    assertTrue(ids.add(quest.getString("id")), quest.getString("title"));
                    for (String list : List.of("tasks", "rewards"))
                        quest.getList(list, Tag.TAG_COMPOUND).forEach(part -> assertTrue(ids.add(((CompoundTag) part).getString("id")), part.toString()));
                }
            }
        }
        assertTrue(chapters.keySet().containsAll(houses()), chapters.keySet().toString());
        List<String> problems = new ArrayList<>();
        MockPackTest.checkChains(chapters, houses(), true, problems);
        assertEquals(List.of(), problems);
    }

    // Each tier forks into branches after the previous hand-in and comes together again in its own
    @Test
    void houseQuestsReadyEachTierWithWhatIsOpen() throws IOException
    {
        JsonObject monopolies = read(CONFIGS.resolve("mock/season_1/kubejs/config/helianthus_monopolies.json"));
        for (String house : houses())
        {
            Map<String, CompoundTag> quests = new LinkedHashMap<>();
            quests(SNBT.read(CHAPTERS.resolve(house + ".snbt"))).forEach(quest -> quests.put(quest.getString("id"), quest));
            Set<String> foreign = new HashSet<>();
            monopolies.entrySet().stream().filter(entry -> !entry.getKey().equals(house))
                    .forEach(entry -> foreign.addAll(strings(entry.getValue().getAsJsonObject(), "items")));
            Map<Integer, CompoundTag> handIns = new HashMap<>();
            String root = quests.keySet().iterator().next();
            quests.forEach((id, quest) -> {
                if (id.equals(root))
                    return;
                String title = house + ": " + quest.getString("title");
                int tier = tier(quest);
                checkTasks(quest, title, tier, foreign);
                List<CompoundTag> rewards = quest.getList("rewards", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
                if (rewards.stream().noneMatch(reward -> reward.getString("type").equals("command")))
                {
                    rewards.forEach(reward -> checkSmall(reward, title, tier));
                    return;
                }
                assertEquals(1, rewards.size(), title);
                CompoundTag reward = rewards.get(0);
                assertNull(handIns.put(tier, quest), title + " is the second hand-in of its tier");
                assertEquals(HAND_INS.get(house).get(tier), reward.getString("id"), title);
                assertEquals(List.of(), MockPackTest.checkReward(reward, house, houses(), Set.copyOf(TIERS.subList(1, 5))), title);
                Matcher ready = MockPackTest.READY.matcher(reward.getString("command"));
                assertTrue(ready.matches() && ready.group(1).equals("\"" + house + "\"") && reward.getBoolean("team_reward"), title);
                assertEquals(TIERS.get(tier + 1), ready.group(2), title);
            });
            assertEquals(Set.of(0, 1, 2, 3), handIns.keySet(), house);
            for (int tier = 0; tier < TIERS.size(); tier++)
            {
                String start = tier == 0 ? root : handIns.get(tier - 1).getString("id");
                CompoundTag end = handIns.get(tier);
                Set<String> before = end == null ? null : ancestors(end, quests);
                int branches = 0;
                for (CompoundTag quest : quests.values())
                {
                    if (tier(quest) != tier || quest.getString("id").equals(root))
                        continue;
                    String title = house + ": " + quest.getString("title");
                    List<String> needed = dependencies(quest);
                    assertTrue(needed.stream().allMatch(id -> id.equals(start) || tier(quests.get(id)) == tier(quest) && !id.equals(root)), title + " skips a hand-in");
                    if (needed.contains(start))
                        branches++;
                    assertTrue(end == null || quest == end || before.contains(quest.getString("id")), title + " is not needed for the hand-in");
                }
                assertTrue(branches >= (end == null ? 2 : 4), house + " has " + branches + " branches in " + TIERS.get(tier));
            }
        }
    }

    // A checkmark next to other tasks is fine, but a house quest is never only a click
    private void checkTasks(CompoundTag quest, String title, int tier, Set<String> foreign)
    {
        List<CompoundTag> tasks = quest.getList("tasks", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
        assertTrue(tasks.stream().anyMatch(task -> !task.getString("type").equals("checkmark")), title + " has no real task");
        for (CompoundTag task : tasks)
        {
            assertTrue(TASKS.contains(task.getString("type")), title + ": " + task);
            if (task.contains("item"))
            {
                assertTrue(opensWith(task.getString("item")) <= tier, title + ": " + task);
                assertFalse(foreign.contains(task.getString("item")), title + " needs the monopoly of another house: " + task);
            }
            if (task.contains("entity"))
                assertTrue(killableFrom(task.getString("entity")) <= tier, title + ": " + task);
            if (task.contains("dimension"))
                assertTrue(TIERS.indexOf(allowlist.getAsJsonObject("dimensions").get(task.getString("dimension")).getAsString()) <= tier, title + ": " + task);
        }
    }

    private void checkSmall(CompoundTag reward, String title, int tier)
    {
        if (reward.getString("type").equals("xp"))
        {
            assertTrue(reward.getInt("xp") <= 200, title + ": " + reward);
            return;
        }
        assertEquals("item", reward.getString("type"), title);
        String item = reward.getString("item");
        assertTrue(reward.getInt("count") <= 16 && opensWith(item) <= tier, title + ": " + reward);
        assertFalse(item.matches(".*(emerald|diamond|netherite|_sword|_pickaxe|_axe|_helmet|_chestplate|_leggings|_boots).*"), title + ": " + reward);
    }

    private static Set<String> ancestors(CompoundTag quest, Map<String, CompoundTag> quests)
    {
        Set<String> found = new HashSet<>();
        List<String> open = new ArrayList<>(dependencies(quest));
        while (!open.isEmpty())
        {
            String id = open.remove(open.size() - 1);
            if (found.add(id))
                open.addAll(dependencies(quests.get(id)));
        }
        return found;
    }

    private static List<String> dependencies(CompoundTag quest)
    {
        return quest.getList("dependencies", Tag.TAG_STRING).stream().map(Tag::getAsString).toList();
    }

    private static Set<String> houses()
    {
        return Set.copyOf(ConfigManager.getHouses().stream().map(HouseConfig::team).toList());
    }

    private static List<CompoundTag> quests(CompoundTag chapter)
    {
        return chapter.getList("quests", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
    }

    // Every chapter that is open to players without a house
    private static List<Path> chapters()
    {
        return GROUPS.values().stream().skip(1).flatMap(List::stream).map(name -> CHAPTERS.resolve(name + ".snbt")).toList();
    }

    private static Map<String, CompoundTag> sharedQuests() throws IOException
    {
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
        if (UNLISTED_MODS.contains(item.split(":")[0]))
            return 0;
        throw new AssertionError("No tier opens " + item);
    }

    // Mobs are not in the allowlist. They count for the tier of their mod, or of the dimension they live in
    private int killableFrom(String entity)
    {
        if (Set.of("minecraft:piglin_brute", "minecraft:blaze", "minecraft:wither_skeleton", "mowziesmobs:ferrous_wroughtnaut",
                "mowziesmobs:frostmaw", "mowziesmobs:umvuthi").contains(entity))
            return TIERS.indexOf("apprentice_tier");
        if (entity.equals("minecraft:ender_dragon"))
            return TIERS.indexOf("grandmaster_tier");
        String mod = entity.split(":")[0];
        if (mod.equals("minecraft") || mod.equals("savage_and_ravage"))
            return 0;
        for (String tier : TIERS)
            if (strings(tiers.get(tier), "mods").contains(mod))
                return TIERS.indexOf(tier);
        throw new AssertionError("No tier for " + entity);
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
