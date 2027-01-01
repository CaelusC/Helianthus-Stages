package com.helianthus;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.helianthus.gods.config.DealDef;
import com.helianthus.gods.config.Effect;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodsConfigLoader;
import com.helianthus.gods.rule.DealRules;
import com.helianthus.gods.rule.DealText;
import com.helianthus.gods.rule.Quote;
import com.helianthus.stages.ceremony.StageGate;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.StageConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The mock stage tree, allowlist, quests and gods have to fit together, not only parse
class ModpackProgressionTest
{
    private static final Path CONFIGS = Path.of(System.getProperty("helianthus.projectDir"), "modpack_configs");
    private static final Path SEASON = CONFIGS.resolve("examples/season_1");
    private static final Path QUESTS = CONFIGS.resolve("ftbquests/quests");
    private static final Pattern COMMAND_REWARD = Pattern.compile("type: \"command\", command: \"((?:\\\\.|[^\"\\\\])*)\"(.*)");
    private static final Pattern READY = Pattern.compile("/helianthus gate ready \"\\{team_id}\" (\\S+)");
    private static final Pattern SEAL = Pattern.compile("/astages server add (\\S+)");
    private static final Pattern ITEM_TASK = Pattern.compile("type: \"item\", item: \"([a-z0-9_:]+)\", count: \\d+L");

    // GodScreen: 244 px of text width and 124 px between the tabs and the buttons
    private static final int CHARS_PER_LINE = 244 / 6;
    private static final int TEXT_HEIGHT = 124;

    private List<StageConfig> stages;

    @BeforeEach
    void load(@TempDir Path temp) throws IOException
    {
        for (String file : List.of(ConfigManager.GATE_FILE, ConfigManager.STAGES_FILE))
            Files.copy(CONFIGS.resolve(ConfigManager.DIRECTORY).resolve(file), temp.resolve(file));
        Files.copy(SEASON.resolve(ConfigManager.DIRECTORY).resolve(ConfigManager.HOUSES_FILE), temp.resolve(ConfigManager.HOUSES_FILE));
        ConfigManager.load(temp);
        assertEquals(List.of(), ConfigManager.getLastErrors());
        stages = ConfigManager.getStages();
    }

    @Test
    void everyJsonFileParses() throws IOException
    {
        for (Path file : files(CONFIGS, ".json"))
            assertFalse(JsonParser.parseString(Files.readString(file)).isJsonNull(), file.toString());
    }

    @Test
    void stagesFormOneChainAndNeverShareATier()
    {
        Set<Integer> orders = new HashSet<>();
        Set<String> unlocked = new HashSet<>();
        String previous = null;
        for (StageConfig stage : stages)
        {
            assertTrue(orders.add(stage.order()), stage.id() + " shares its order");
            assertEquals(previous, stage.requiresStage(), stage.id());
            // Each ceremony has to offer exactly this stage
            assertEquals(List.of(stage.id()), StageGate.nextTier(stages, unlocked::contains, null));
            unlocked.add(stage.id());
            previous = stage.id();
        }
        assertEquals(5, stages.size());
    }

    @Test
    void housesNeedPlayers()
    {
        ConfigManager.getHouses().forEach(house -> assertTrue(house.quorumOr(0) > 0, house.name()));
    }

    @Test
    void allowlistFollowsTheStageTree() throws IOException
    {
        JsonObject allowlist = allowlist();
        List<String> names = stages.stream().map(StageConfig::astagesStage).toList();
        assertEquals(names, List.copyOf(allowlist.getAsJsonObject("stages").keySet()));
        assertFalse(names.contains(allowlist.get("unlistedStage").getAsString()));
        allowlist.getAsJsonObject("dimensions").entrySet().forEach(entry -> assertTrue(names.contains(entry.getValue().getAsString()), entry.getKey()));
        assertTrue(openedBefore(allowlist, stages.get(0).id()).containsAll(Set.of("minecraft:bread", "minecraft:crafting_table", "minecraft:torch")));
    }

    // The GameTest does the same with tags resolved
    @Test
    void highRiskItemsAreNotListedEarly() throws IOException
    {
        JsonObject highRisk = JsonParser.parseString(Files.readString(CONFIGS.resolve("kubejs/config/helianthus_high_risk.json"))).getAsJsonObject();
        Set<String> early = openedBefore(allowlist(), stages.get(1).id());
        Set<String> all = openedBefore(allowlist(), null);
        for (JsonElement id : highRisk.getAsJsonArray("never"))
            assertFalse(all.contains(id.getAsString()), id + " is listed");
        for (JsonElement id : highRisk.getAsJsonArray("notEarly"))
            assertFalse(early.contains(id.getAsString()), id + " is listed too early");
    }

    @Test
    void questsReadyEveryStageAndOpenEverySeal() throws IOException
    {
        Set<String> ready = new HashSet<>();
        Set<String> seals = new HashSet<>();
        for (Path chapter : files(QUESTS.resolve("chapters"), ".snbt"))
            for (String line : Files.readAllLines(chapter))
            {
                Matcher reward = COMMAND_REWARD.matcher(line);
                if (!reward.find())
                {
                    assertFalse(line.contains("command:"), chapter + ": " + line);
                    continue;
                }
                assertTrue(reward.group(2).contains("elevate_perms: true"), chapter + ": " + line);
                String command = reward.group(1).replace("\\\"", "\"");
                Matcher readyCommand = READY.matcher(command);
                Matcher sealCommand = SEAL.matcher(command);
                assertTrue(readyCommand.matches() || sealCommand.matches(), command);
                (readyCommand.matches() ? ready : seals).add(readyCommand.matches() ? readyCommand.group(1) : sealCommand.group(1));
            }
        assertEquals(Set.copyOf(stages.stream().map(StageConfig::id).toList()), ready);
        assertEquals(Set.copyOf(stages.stream().map(StageConfig::requiresQuest).filter(quest -> quest != null).toList()), seals);
    }

    // A quest for a stage may only ask for what the stages before it open
    @Test
    void questTasksUseItemsThatAreAlreadyOpen() throws IOException
    {
        JsonObject allowlist = allowlist();
        Set<String> listed = openedBefore(allowlist, null);
        for (StageConfig stage : stages)
        {
            Set<String> open = openedBefore(allowlist, stage.id());
            Matcher task = ITEM_TASK.matcher(Files.readString(QUESTS.resolve("chapters/" + stage.id() + ".snbt")));
            while (task.find())
                // Items that only a tag opens cannot be placed here
                assertTrue(open.contains(task.group(1)) || !listed.contains(task.group(1)), stage.id() + " asks for " + task.group(1));
        }
    }

    @Test
    void godOffersFitTheScreenAndKeepTheirSecrets() throws IOException
    {
        GodsConfigLoader loader = new GodsConfigLoader(item -> item.startsWith("minecraft:"), effect -> effect.startsWith("minecraft:"));
        assertEquals(List.of(), loader.reload(SEASON.resolve(GodsConfigLoader.DIRECTORY)));
        for (God god : loader.get().gods())
        {
            assertTrue(god.deals().stream().anyMatch(DealDef::deceptive), god.id() + " has no deceptive deal");
            assertTrue(god.deals().stream().anyMatch(deal -> !deal.deceptive()), god.id() + " has no honest deal");
            for (DealDef deal : god.deals())
                for (String house : List.of(god.def().house(), "another house"))
                {
                    Quote quote = DealRules.quote(god, deal, house);
                    String cost = DealText.costLine(quote);
                    // Name, pitch, gain, cost, expiry, and one more line pair for a refusal
                    List<String> texts = List.of(deal.name(), deal.pitch(), DealText.gainLine(quote), cost, "Expires in 00:00", "x".repeat(2 * CHARS_PER_LINE));
                    int height = texts.stream().mapToInt(text -> lines(text) * 9 + 4).sum();
                    assertTrue(height <= TEXT_HEIGHT, god.id() + "/" + deal.id() + " needs " + height + " px");
                    assertTrue(lines(deal.pitch()) <= 2, deal.id() + " has a long pitch");

                    String shown = (deal.name() + deal.pitch() + cost).toLowerCase();
                    for (Effect hidden : quote.hiddenCost())
                        assertFalse(shown.contains(hidden.type().equals(Effect.ITEM) ? hidden.item() : hidden.type().replace('_', ' ')), deal.id() + " gives away " + hidden);
                }
        }
        // Only a deal that admits to being deceptive may carry the field, under its one correct name
        for (Path file : files(CONFIGS, ""))
        {
            String text = Files.readString(file);
            if (text.toLowerCase().contains("hidden") && !file.toString().endsWith(".js") && !file.toString().endsWith(".snbt"))
                assertTrue(file.getParent().endsWith("deals") && text.contains("\"hiddenCost\"") && text.contains("\"deceptive\": true"), file.toString());
        }
    }

    private static int lines(String text)
    {
        return (text.length() + CHARS_PER_LINE - 1) / CHARS_PER_LINE;
    }

    private static JsonObject allowlist() throws IOException
    {
        return JsonParser.parseString(Files.readString(CONFIGS.resolve("kubejs/config/helianthus_allowlist.json"))).getAsJsonObject();
    }

    // Item ids listed for the tiers before the given stage; null means all of them
    private static Set<String> openedBefore(JsonObject allowlist, String stage)
    {
        List<JsonObject> tiers = new ArrayList<>(List.of(allowlist.getAsJsonObject("exempt")));
        for (Map.Entry<String, JsonElement> entry : allowlist.getAsJsonObject("stages").entrySet())
        {
            if (entry.getKey().equals(stage))
                break;
            tiers.add(entry.getValue().getAsJsonObject());
        }
        Set<String> items = new HashSet<>();
        tiers.forEach(tier -> tier.getAsJsonArray("items").forEach(id -> items.add(id.getAsString())));
        return items;
    }

    private static List<Path> files(Path root, String extension) throws IOException
    {
        try (Stream<Path> files = Files.walk(root))
        {
            return files.filter(Files::isRegularFile).filter(file -> file.toString().endsWith(extension) && !file.endsWith(".DS_Store")).toList();
        }
    }
}
