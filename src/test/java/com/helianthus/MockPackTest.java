package com.helianthus;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.helianthus.gods.config.GodsConfigLoader;
import com.helianthus.gods.config.HouseDef;
import com.helianthus.stages.ceremony.StageGate;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.HouseConfig;
import com.helianthus.stages.config.StageConfig;
import dev.ftb.mods.ftblibrary.snbt.SNBT;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Checks the assembled mock pack, so the layout of the zip is covered too
class MockPackTest
{
    private static final Path PROJECT = Path.of(System.getProperty("helianthus.projectDir"));
    private static final Path PACK = PROJECT.resolve("build/mock-pack/minecraft");
    private static final Path QUESTS = PACK.resolve("config/ftbquests/quests");
    private static final Path PRESETS = PACK.resolve("mock/presets");
    static final Pattern READY = Pattern.compile("/helianthus gate ready (\"[^\"]*\"|\\S+) (\\S+)");
    private static final Pattern GATE = Pattern.compile("/helianthus gate (ready|unready|unlock) .*");
    private static final Pattern HOUSE_TITLE = Pattern.compile("(?:\\[TEST] )?([^:]+): .*");
    private static final Pattern SEAL = Pattern.compile("/astages server add (\\S+)");
    private static final Pattern UNLOCK = Pattern.compile("/helianthus gate unlock (\\S+)");
    // Tags need a running game to resolve, so quest items that the allowlist only opens through a tag are named here
    private static final Map<String, String> ITEM_TAGS = Map.of(
            "minecraft:oak_log", "minecraft:logs",
            "minecraft:white_wool", "minecraft:wool",
            "minecraft:iron_ingot", "forge:ingots/iron",
            "minecraft:gold_ingot", "forge:ingots/gold",
            "minecraft:diamond", "forge:gems/diamond");
    private static final Pattern ID = Pattern.compile("[0-9A-F]{16}");

    @Test
    void questsOnlyBreakTheRulesInLabelledTests(@TempDir Path temp) throws IOException
    {
        load(temp, null);
        List<String> problems = check(QUESTS);
        assertEquals(List.of(
                "[TEST] Greed: Cross-House Trap: readies 'vanity' from a quest of 'greed'",
                "[TEST] Greed: Unready: house quest without gate ready: /helianthus gate unready \"greed\" endgame_tier",
                "[TEST] Gluttony: Item Reward: house quest with a raw item reward",
                "[TEST] Vanity: Raw Seal: house quest without gate ready: /astages server add quest_test_seal"), problems);
    }

    @Test
    void checkCatchesBrokenQuests(@TempDir Path temp) throws IOException
    {
        load(temp.resolve("config"), null);
        Path greed = temp.resolve("quests/chapters/greed.snbt");
        Files.createDirectories(greed.getParent());
        String good = Files.readString(QUESTS.resolve("chapters/greed.snbt"));

        Files.writeString(greed, good.replace("ready \\\"greed\\\" starter", "ready \\\"greeed\\\" starter"));
        assertEquals(List.of("Greed: Starter Offering: unknown house 'greeed'"), check(temp.resolve("quests")));
        Files.writeString(greed, good.replace("ready \\\"greed\\\" starter", "ready \\\"Greed\\\" starter"));
        assertEquals(List.of("Greed: Starter Offering: unknown house 'Greed'"), check(temp.resolve("quests")));
        Files.writeString(greed, good.replace("\"greed\\\" starter", "\"greed\\\" strater"));
        assertEquals(List.of("Greed: Starter Offering: unknown stage 'strater'"), check(temp.resolve("quests")));
        Files.writeString(greed, good.replace("elevate_perms: true", "elevate_perms: false"));
        assertEquals(5, check(temp.resolve("quests")).size());
        Files.writeString(greed, good.substring(0, good.length() / 2));
        assertEquals(List.of("greed.snbt: invalid SNBT"), check(temp.resolve("quests")));
    }

    @Test
    void checkCatchesBrokenHouseChains(@TempDir Path temp) throws IOException
    {
        load(temp.resolve("config"), null);
        Path quests = temp.resolve("quests");
        copy(QUESTS, quests);
        String gate = "4E13040700000000";
        String starter = "4E13040100000000";
        String novice = "4E13040200000000";

        assertBroken(quests, "greed", "house_greed_member", "house_vanity_member", "greed: root 'House Greed' does not check house_greed_member");
        assertBroken(quests, "greed", "dependencies: [\"" + gate + "\"]", "", "greed: needs one root, has [House Greed, Greed: Starter Offering]");
        assertBroken(quests, "greed", "dependencies: [\"" + novice + "\"]", "dependencies: [\"" + starter + "\"]", "Greed: Mid Offering: forks the chain");
        assertBroken(quests, "greed", "dependencies: [\"" + novice + "\"]", "dependencies: [\"" + starter + "\", \"" + novice + "\"]", "Greed: Mid Offering: needs one dependency, has 2");
        assertBroken(quests, "greed", "dependencies: [\"" + gate + "\"]", "dependencies: [\"4E13040500000000\"]", "Greed: Starter Offering: not reachable from the root");
        assertBroken(quests, "greed", "dependencies: [\"" + gate + "\"]", "dependencies: [\"4E13060700000000\"]", "Greed: Starter Offering: depends on a quest of 'vanity'");
        assertBroken(quests, "shared_progression", "dependencies: [\"4E13010100000000\"]", "dependencies: [\"" + starter + "\"]", "Novice Trial: depends on a quest of 'greed'");
        // The pack default is flexible, which fills tasks before the dependencies are done
        assertBroken(quests, "greed", "progression_mode: \"linear\"", "", "greed: needs progression_mode linear");
        assertBroken(quests, "greed", "dependencies: [\"" + gate + "\"]", "dependencies: [\"" + gate + "\"]\ndependency_requirement: \"one_started\"", "Greed: Starter Offering: weakens its dependency");
    }

    @Test
    void checkCatchesItemsThatOpenTooLate(@TempDir Path temp) throws IOException
    {
        load(temp.resolve("config"), null);
        Path quests = temp.resolve("quests");
        copy(QUESTS, quests);

        assertBroken(quests, "greed", "minecraft:cobblestone", "minecraft:iron_ingot", "Greed: Starter Offering: needs minecraft:iron_ingot, which opens with starter, before starter");
        assertBroken(quests, "shared_progression", "minecraft:shield", "minecraft:hopper", "Novice Trial: needs minecraft:hopper, which opens with mid_tier, before novice_tier");
        // Settle In opens nothing itself, but the Novice Trial waits for it
        assertBroken(quests, "shared_progression", "minecraft:oak_log", "minecraft:blaze_powder", "Settle In: needs minecraft:blaze_powder, which opens with novice_tier, before novice_tier");
        assertBroken(quests, "greed", "minecraft:cobblestone", "minecraft:bedrock", "Greed: Starter Offering: needs minecraft:bedrock, which no stage opens");
        assertBroken(quests, "greed", "item: \"minecraft:cobblestone\"", "item: { id: \"itemfilters:tag\", Count: 1b, tag: { value: \"forge:ingots/iron\" } }",
                "Greed: Starter Offering: needs #forge:ingots/iron, which opens with starter, before starter");
    }

    // Membership comes from an operator only, never from gods, shared quests or scripts
    @Test
    void onlyHouseGatesMentionMembership() throws IOException
    {
        List<Path> all = new ArrayList<>(files(PACK.resolve("config")));
        all.addAll(files(PACK.resolve("kubejs")));
        Set<String> found = new HashSet<>();
        for (Path file : all)
            if (Files.readString(file).matches("(?s).*house_\\w+_member.*"))
                found.add(file.getFileName().toString());
        assertEquals(Set.of("greed.snbt", "gluttony.snbt", "vanity.snbt"), found);
    }

    @Test
    void layoutHasNoNestedOrMissingQuests() throws IOException
    {
        for (String file : List.of("data.snbt", "chapter_groups.snbt"))
            assertTrue(Files.exists(QUESTS.resolve(file)), file);
        assertFalse(Files.exists(QUESTS.resolve("quests")));
        assertEquals(Set.of("shared_progression.snbt", "shared_mods.snbt", "shared_gates.snbt", "greed.snbt", "gluttony.snbt", "vanity.snbt", "test_drills.snbt"),
                Set.copyOf(files(QUESTS.resolve("chapters")).stream().map(path -> path.getFileName().toString()).toList()));
        for (Path file : files(PACK))
            if (file.toString().endsWith(".json"))
                JsonParser.parseString(Files.readString(file));
    }

    @Test
    void zipHasQuestsOnlyInConfig() throws IOException
    {
        try (ZipFile zip = new ZipFile(PROJECT.resolve("build/mock-pack/helianthus-season-1-mock.zip").toFile()))
        {
            Set<String> quests = new HashSet<>(zip.stream().filter(entry -> !entry.isDirectory()).map(ZipEntry::getName)
                    .filter(name -> name.contains("ftbquests/")).toList());
            assertEquals(Set.copyOf(files(QUESTS).stream()
                    .map(file -> "minecraft/config/ftbquests/quests/" + QUESTS.relativize(file).toString().replace('\\', '/')).toList()), quests);
        }
    }

    @Test
    void everyPresetLoadsOrFailsOnPurpose(@TempDir Path temp) throws IOException
    {
        List<Path> presets;
        try (Stream<Path> paths = Files.list(PRESETS))
        {
            presets = paths.sorted().toList();
        }
        assertEquals(List.of("atomic-tiers", "broken-case", "broken-json", "party", "pinned-short", "pinned-uuid", "season"),
                presets.stream().map(path -> path.getFileName().toString()).toList());
        for (Path preset : presets)
        {
            Path config = temp.resolve(preset.getFileName());
            List<HouseConfig> before = load(config, null);
            copy(preset, config);
            ConfigManager.load(config.resolve(ConfigManager.DIRECTORY));
            if (preset.getFileName().toString().startsWith("broken-"))
            {
                assertTrue(ConfigManager.isHousesFileBroken(), preset.toString());
                assertEquals(before, ConfigManager.getHouses());
                continue;
            }
            assertEquals(List.of(), ConfigManager.getLastErrors(), preset.toString());

            GodsConfigLoader gods = new GodsConfigLoader(item -> item.startsWith("minecraft:"), effect -> effect.startsWith("minecraft:"));
            assertEquals(List.of(), gods.reload(config.resolve(GodsConfigLoader.DIRECTORY)), preset.toString());
            // A pin has no field of its own in the gods file, it goes into the team name
            assertEquals(ConfigManager.getHouses().stream().map(house -> house.team() + (house.pin() == null ? "" : "#" + house.pin().substring(0, 8))).toList(),
                    gods.get().houses().stream().map(HouseDef::team).toList(), preset.toString());
        }
    }

    @Test
    void atomicTiersUnlockTogetherBehindOneSeal(@TempDir Path temp) throws IOException
    {
        load(temp, PRESETS.resolve("atomic-tiers"));
        List<StageConfig> stages = ConfigManager.getStages();
        assertEquals(Set.of(0, 1, 2, 3, 4), new HashSet<>(stages.stream().map(StageConfig::order).toList()));
        Set<String> unlocked = new HashSet<>(Set.of("starter"));
        assertEquals(List.of("novice_tier", "novice_rites"), StageGate.nextTier(stages, unlocked::contains, null));
        unlocked.addAll(Set.of("novice_tier", "novice_rites", "mid_tier"));
        assertEquals(List.of("late_tier", "late_rites"), StageGate.nextTier(stages, unlocked::contains, null));
    }

    @Test
    void monopoliesCoverEveryHouseWithoutBlockingQuests(@TempDir Path temp) throws IOException
    {
        load(temp, null);
        JsonObject monopolies = JsonParser.parseString(Files.readString(PACK.resolve("kubejs/config/helianthus_monopolies.json"))).getAsJsonObject();
        assertEquals(Set.copyOf(ConfigManager.getHouses().stream().map(HouseConfig::team).toList()), monopolies.keySet());
        StringBuilder used = new StringBuilder();
        for (Path file : files(QUESTS.resolve("chapters")))
            used.append(Files.readString(file));
        for (Path file : files(PACK.resolve("config/helianthus_gods")))
            used.append(Files.readString(file));
        monopolies.entrySet().forEach(house -> house.getValue().getAsJsonObject().getAsJsonArray("items")
                .forEach(item -> assertFalse(used.toString().contains(item.toString()), item + " is needed elsewhere")));
    }

    // Breaks one chapter, expects the problem next to the labelled ones, and restores the chapter
    private static void assertBroken(Path quests, String chapter, String from, String to, String problem) throws IOException
    {
        Path file = quests.resolve("chapters/" + chapter + ".snbt");
        String good = Files.readString(file);
        assertTrue(good.contains(from), from);
        Files.writeString(file, good.replace(from, to));
        List<String> problems = check(quests);
        assertTrue(problems.contains(problem), problem + " is not in " + problems);
        Files.writeString(file, good);
    }

    // Everything wrong with the quests, as "<quest>: <problem>", against the loaded houses and stages
    private static List<String> check(Path quests) throws IOException
    {
        Set<String> houses = new HashSet<>(ConfigManager.getHouses().stream().map(HouseConfig::team).toList());
        Set<String> stages = new HashSet<>(ConfigManager.getStages().stream().map(StageConfig::id).toList());
        List<String> problems = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        Set<String> questIds = new HashSet<>();
        List<String> dependencies = new ArrayList<>();
        Map<String, CompoundTag> chapters = new HashMap<>();
        for (Path file : files(quests))
        {
            CompoundTag chapter = SNBT.read(file);
            if (chapter == null)
            {
                problems.add(file.getFileName() + ": invalid SNBT");
                continue;
            }
            collectIds(chapter, file, ids, problems);
            String name = file.getFileName().toString().replace(".snbt", "");
            chapters.put(name, chapter);
            for (Tag entry : chapter.getList("quests", Tag.TAG_COMPOUND))
            {
                CompoundTag quest = (CompoundTag) entry;
                questIds.add(quest.getString("id"));
                quest.getList("dependencies", Tag.TAG_STRING).forEach(id -> dependencies.add(id.getAsString()));
                String title = quest.getString("title");
                Matcher prefix = HOUSE_TITLE.matcher(title);
                String titleHouse = prefix.matches() ? prefix.group(1).toLowerCase(Locale.ROOT) : "";
                String house = houses.contains(name) ? name : houses.contains(titleHouse) ? titleHouse : null;
                for (Tag reward : quest.getList("rewards", Tag.TAG_COMPOUND))
                    checkReward((CompoundTag) reward, house, houses, stages).forEach(problem -> problems.add(title + ": " + problem));
            }
        }
        dependencies.stream().filter(id -> !questIds.contains(id)).forEach(id -> problems.add("unknown dependency " + id));
        checkChains(chapters, houses, false, problems);
        checkItems(chapters, problems);
        return problems;
    }

    // Each house chapter is one line that starts at its member gate, and nothing outside depends on it
    // Every house chapter starts at its member gate and reaches all its quests from there, which also rules out cycles.
    // Without branches it has to be a single line
    static void checkChains(Map<String, CompoundTag> chapters, Set<String> houses, boolean branches, List<String> problems)
    {
        Map<String, String> owners = new HashMap<>();
        chapters.forEach((name, chapter) -> quests(chapter).forEach(quest -> owners.put(quest.getString("id"), name)));
        chapters.forEach((name, chapter) -> quests(chapter).forEach(quest -> dependencies(quest).forEach(id -> {
            String owner = owners.getOrDefault(id, name);
            if (!owner.equals(name) && (houses.contains(name) || houses.contains(owner)))
                problems.add(quest.getString("title") + ": depends on a quest of '" + owner + "'");
        })));
        for (String house : houses)
        {
            if (!chapters.containsKey(house))
                continue;
            CompoundTag chapter = chapters.get(house);
            if (!chapter.getString("progression_mode").equals("linear"))
                problems.add(house + ": needs progression_mode linear");
            List<CompoundTag> roots = quests(chapter).stream().filter(quest -> dependencies(quest).isEmpty()).toList();
            if (roots.size() != 1)
                problems.add(house + ": needs one root, has " + roots.stream().map(quest -> quest.getString("title")).toList());
            Set<String> reached = new HashSet<>();
            for (CompoundTag root : roots)
            {
                reached.add(root.getString("id"));
                ListTag tasks = root.getList("tasks", Tag.TAG_COMPOUND);
                if (roots.size() == 1 && (tasks.size() != 1 || !tasks.getCompound(0).getString("type").equals("gamestage")
                        || !tasks.getCompound(0).getString("stage").equals("house_" + house + "_member") || tasks.getCompound(0).getBoolean("optional_task")))
                    problems.add(house + ": root '" + root.getString("title") + "' does not check house_" + house + "_member");
            }
            Set<String> parents = new HashSet<>();
            for (CompoundTag quest : quests(chapter))
            {
                String title = quest.getString("title");
                List<String> needed = dependencies(quest);
                if (!branches && needed.size() > 1)
                    problems.add(title + ": needs one dependency, has " + needed.size());
                if (!branches && needed.size() == 1 && !parents.add(needed.get(0)))
                    problems.add(title + ": forks the chain");
                if (!Set.of("", "default", "linear").contains(quest.getString("progression_mode"))
                        || !Set.of("", "all_completed").contains(quest.getString("dependency_requirement")))
                    problems.add(title + ": weakens its dependency");
            }
            boolean grown = true;
            while (grown)
            {
                grown = false;
                for (CompoundTag quest : quests(chapter))
                    if (reached.containsAll(dependencies(quest)))
                        grown |= reached.add(quest.getString("id"));
            }
            quests(chapter).stream().filter(quest -> !reached.contains(quest.getString("id")))
                    .forEach(quest -> problems.add(quest.getString("title") + ": not reachable from the root"));
        }
    }

    // A quest may only ask for what opens before the first stage that it, or a quest behind it, helps to unlock
    private static void checkItems(Map<String, CompoundTag> chapters, List<String> problems) throws IOException
    {
        JsonObject allowlist = JsonParser.parseString(Files.readString(PACK.resolve("kubejs/config/helianthus_allowlist.json"))).getAsJsonObject();
        List<CompoundTag> all = chapters.values().stream().flatMap(chapter -> quests(chapter).stream()).toList();
        Map<String, StageConfig> limits = new HashMap<>();
        for (CompoundTag quest : all)
            for (Tag reward : quest.getList("rewards", Tag.TAG_COMPOUND))
                for (StageConfig stage : ConfigManager.getStages())
                    if (unlocks(((CompoundTag) reward).getString("command"), stage))
                        limits.merge(quest.getString("id"), stage, MockPackTest::earlier);
        // Once per quest is enough for the longest chain
        for (int i = 0; i < all.size(); i++)
            for (CompoundTag quest : all)
                if (limits.containsKey(quest.getString("id")))
                    dependencies(quest).forEach(id -> limits.merge(id, limits.get(quest.getString("id")), MockPackTest::earlier));

        for (CompoundTag quest : all)
            for (Tag entry : quest.getList("tasks", Tag.TAG_COMPOUND))
            {
                CompoundTag task = (CompoundTag) entry;
                String needed = task.contains("dimension") ? task.getString("dimension") : item(task);
                if (needed.isEmpty() || !needed.startsWith("#") && allowlist.getAsJsonArray("denyMods").asList().stream().noneMatch(mod -> needed.startsWith(mod.getAsString() + ":")))
                    continue;
                String tier = task.contains("dimension")
                        ? allowlist.getAsJsonObject("dimensions").has(needed) ? allowlist.getAsJsonObject("dimensions").get(needed).getAsString() : "exempt"
                        : opensWith(allowlist, needed);
                StageConfig limit = limits.get(quest.getString("id"));
                if (tier == null)
                    problems.add(quest.getString("title") + ": needs " + needed + ", which no stage opens");
                else if (limit != null && ConfigManager.getStages().stream().anyMatch(stage -> stage.astagesStage().equals(tier) && stage.order() >= limit.order()))
                    problems.add(quest.getString("title") + ": needs " + needed + ", which opens with " + tier + ", before " + limit.id());
            }
    }

    private static boolean unlocks(String command, StageConfig stage)
    {
        Matcher ready = READY.matcher(command);
        Matcher seal = SEAL.matcher(command);
        Matcher unlock = UNLOCK.matcher(command);
        return ready.matches() && ready.group(2).equals(stage.id())
                || seal.matches() && seal.group(1).equals(stage.requiresQuest())
                || unlock.matches() && unlock.group(1).equals(stage.id());
    }

    private static StageConfig earlier(StageConfig first, StageConfig second)
    {
        return first.order() <= second.order() ? first : second;
    }

    // The item id of a task, "#tag" for a tag filter, or "" for a task without an item
    private static String item(CompoundTag task)
    {
        if (!task.contains("item", Tag.TAG_COMPOUND))
            return task.getString("item");
        CompoundTag item = task.getCompound("item");
        return item.getString("id").equals("itemfilters:tag") ? "#" + item.getCompound("tag").getString("value") : item.getString("id");
    }

    // The first tier that lists the item or its tag, null if none does
    private static String opensWith(JsonObject allowlist, String item)
    {
        String tag = item.startsWith("#") ? item.substring(1) : ITEM_TAGS.get(item);
        Map<String, JsonObject> tiers = new LinkedHashMap<>(Map.of("exempt", allowlist.getAsJsonObject("exempt")));
        allowlist.getAsJsonObject("stages").entrySet().forEach(stage -> tiers.put(stage.getKey(), stage.getValue().getAsJsonObject()));
        return tiers.entrySet().stream().filter(tier -> tier.getValue().getAsJsonArray("items").contains(new JsonPrimitive(item))
                || tag != null && tier.getValue().getAsJsonArray("tags").contains(new JsonPrimitive(tag))).map(Map.Entry::getKey).findFirst().orElse(null);
    }

    private static List<CompoundTag> quests(CompoundTag chapter)
    {
        return chapter.getList("quests", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
    }

    private static List<String> dependencies(CompoundTag quest)
    {
        return quest.getList("dependencies", Tag.TAG_STRING).stream().map(Tag::getAsString).toList();
    }

    // house is null for a shared quest
    static List<String> checkReward(CompoundTag reward, String house, Set<String> houses, Set<String> stages)
    {
        if (!reward.getString("type").equals("command"))
            return house == null ? List.of() : List.of("house quest with a raw " + reward.getString("type") + " reward");
        String command = reward.getString("command");
        List<String> problems = new ArrayList<>();
        if (!reward.getBoolean("elevate_perms"))
            problems.add("needs elevate_perms: " + command);
        Matcher ready = READY.matcher(command);
        if (ready.matches())
        {
            String target = ready.group(1).replace("\"", "");
            if (!stages.contains(ready.group(2)))
                problems.add("unknown stage '" + ready.group(2) + "'");
            if (target.equals("{team_id}"))
                return problems;
            if (!houses.contains(target))
                problems.add("unknown house '" + target + "'");
            else if (house != null && !house.equals(target))
                problems.add("readies '" + target + "' from a quest of '" + house + "'");
        }
        else if (house != null)
            problems.add("house quest without gate ready: " + command);
        else if (!GATE.matcher(command).matches() && !command.startsWith("/astages server add "))
            problems.add("unknown command: " + command);
        return problems;
    }

    private static void collectIds(CompoundTag tag, Path file, Set<String> ids, List<String> problems)
    {
        String id = tag.getString("id");
        if (!id.isEmpty() && (!ID.matcher(id).matches() || !ids.add(id)))
            problems.add(file.getFileName() + ": bad or duplicate id " + id);
        for (String key : tag.getAllKeys())
            if (tag.get(key) instanceof ListTag list)
                for (Tag child : list)
                    if (child instanceof CompoundTag compound)
                        collectIds(compound, file, ids, problems);
    }

    // Loads the config of the pack with a preset on top and returns the houses
    private static List<HouseConfig> load(Path config, Path preset) throws IOException
    {
        copy(PACK.resolve("config"), config);
        if (preset != null)
            copy(preset, config);
        ConfigManager.load(config.resolve(ConfigManager.DIRECTORY));
        assertEquals(List.of(), ConfigManager.getLastErrors());
        return ConfigManager.getHouses();
    }

    private static void copy(Path from, Path to) throws IOException
    {
        for (Path file : files(from))
        {
            Path target = to.resolve(from.relativize(file).toString().replace(".broken", ""));
            Files.createDirectories(target.getParent());
            Files.copy(file, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static List<Path> files(Path root) throws IOException
    {
        try (Stream<Path> files = Files.walk(root))
        {
            return files.filter(Files::isRegularFile).sorted().toList();
        }
    }
}
