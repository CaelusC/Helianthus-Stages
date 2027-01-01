package com.helianthus;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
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
    private static final Pattern READY = Pattern.compile("/helianthus gate ready (\"[^\"]*\"|\\S+) (\\S+)");
    private static final Pattern GATE = Pattern.compile("/helianthus gate (ready|unready|unlock) .*");
    private static final Pattern HOUSE_TITLE = Pattern.compile("(?:\\[TEST] )?([^:]+): .*");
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
        assertEquals(6, check(temp.resolve("quests")).size());
        Files.writeString(greed, good.substring(0, good.length() / 2));
        assertEquals(List.of("greed.snbt: invalid SNBT"), check(temp.resolve("quests")));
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

            GodsConfigLoader gods = new GodsConfigLoader(item -> item.startsWith("minecraft:"));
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

    // Everything wrong with the quests, as "<quest>: <problem>", against the loaded houses and stages
    private static List<String> check(Path quests) throws IOException
    {
        Set<String> houses = new HashSet<>(ConfigManager.getHouses().stream().map(HouseConfig::team).toList());
        Set<String> stages = new HashSet<>(ConfigManager.getStages().stream().map(StageConfig::id).toList());
        List<String> problems = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        Set<String> questIds = new HashSet<>();
        List<String> dependencies = new ArrayList<>();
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
        return problems;
    }

    // house is null for a shared quest
    private static List<String> checkReward(CompoundTag reward, String house, Set<String> houses, Set<String> stages)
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
