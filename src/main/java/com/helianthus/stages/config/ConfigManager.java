package com.helianthus.stages.config;

import com.google.gson.reflect.TypeToken;
import com.helianthus.core.config.InvalidConfigException;
import com.helianthus.core.config.JsonConfigFile;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.helianthus.core.config.InvalidConfigException.require;
import static com.helianthus.core.config.InvalidConfigException.requireText;

// Loads houses.json, gate.json and stages.json. A file that fails to parse or validate is reported
// with its file name and field path, and the previously active config for that file stays in place.
public final class ConfigManager
{
    public static final String DIRECTORY = "helianthus_stages";
    public static final String HOUSES_FILE = "houses.json";
    public static final String GATE_FILE = "gate.json";
    public static final String STAGES_FILE = "stages.json";

    private static final String BUNDLED_DEFAULTS = "/defaults/" + DIRECTORY + "/";
    private static final TypeToken<List<HouseConfig>> HOUSES_TYPE = new TypeToken<>() {};
    private static final TypeToken<List<StageConfig>> STAGES_TYPE = new TypeToken<>() {};

    private static final JsonConfigFile<List<HouseConfig>> HOUSES =
            new JsonConfigFile<>(HOUSES_FILE, HOUSES_TYPE, defaultHouses(), ConfigManager::validateHouses);
    private static final JsonConfigFile<GateConfig> GATE =
            new JsonConfigFile<>(GATE_FILE, TypeToken.get(GateConfig.class), GateConfig.defaultConfig(), ConfigManager::validateGate);
    private static final JsonConfigFile<List<StageConfig>> STAGES =
            new JsonConfigFile<>(STAGES_FILE, STAGES_TYPE, defaultStages(), ConfigManager::validateStages);

    private static volatile List<String> lastErrors = List.of();
    private static volatile int revision;

    private ConfigManager()
    {
    }

    public static List<HouseConfig> getHouses()
    {
        return HOUSES.get();
    }

    public static GateConfig getGate()
    {
        return GATE.get();
    }

    public static List<StageConfig> getStages()
    {
        return STAGES.get();
    }

    // Errors from the most recent load, each formatted as "<file>: <path>: <message>".
    public static List<String> getLastErrors()
    {
        return lastErrors;
    }

    // True while the active houses are a fallback for a houses.json that was rejected
    public static boolean isHousesFileBroken()
    {
        return lastErrors.stream().anyMatch(error -> error.startsWith(HOUSES_FILE + ":"));
    }

    public static synchronized void load(Path directory)
    {
        List<String> errors = new ArrayList<>();
        HOUSES.reload(directory, errors);
        GATE.reload(directory, errors);
        STAGES.reload(directory, errors);
        lastErrors = List.copyOf(errors);
        revision++;
    }

    // Changes with every load, so a running session can tell that its rules were replaced
    public static int getRevision()
    {
        return revision;
    }

    static List<HouseConfig> defaultHouses()
    {
        return List.copyOf(JsonConfigFile.readBundled(ConfigManager.class, BUNDLED_DEFAULTS + HOUSES_FILE, HOUSES_TYPE));
    }

    static List<StageConfig> defaultStages()
    {
        return List.copyOf(JsonConfigFile.readBundled(ConfigManager.class, BUNDLED_DEFAULTS + STAGES_FILE, STAGES_TYPE));
    }

    private static List<HouseConfig> validateHouses(List<HouseConfig> list) throws InvalidConfigException
    {
        require(!list.isEmpty(), "$", "at least one house is required");
        Set<String> teams = new HashSet<>();
        for (int i = 0; i < list.size(); i++)
        {
            HouseConfig house = list.get(i);
            String path = "$[" + i + "]";
            require(house != null, path, "house must be an object");
            requireText(house.name(), path + ".name");
            requireText(house.team(), path + ".team");
            requireText(house.color(), path + ".color");
            require(house.quorumOr(0) >= 0, path + ".quorum", "must not be negative");
            require(teams.add(house.team().toLowerCase(Locale.ROOT)), path + ".team", "duplicate team '" + house.team() + "'");
        }
        return List.copyOf(list);
    }

    private static GateConfig validateGate(GateConfig config) throws InvalidConfigException
    {
        require(config.radius() > 0, "$.radius", "must be greater than 0");
        require(config.quorumPerHouse() >= 0, "$.quorumPerHouse", "must not be negative");
        require(config.commitTimeoutSeconds() > 0, "$.commitTimeoutSeconds", "must be greater than 0");
        require(config.ceremonySeconds() > 0, "$.ceremonySeconds", "must be greater than 0");
        require(config.abortCooldownSeconds() >= 0, "$.abortCooldownSeconds", "must not be negative");
        require(config.tickIntervalTicks() >= 1, "$.tickIntervalTicks", "must be at least 1");
        require(config.allowedGameModes() != null && !config.allowedGameModes().isEmpty(), "$.allowedGameModes", "at least one game mode is required");
        for (int i = 0; i < config.allowedGameModes().size(); i++)
            requireText(config.allowedGameModes().get(i), "$.allowedGameModes[" + i + "]");
        return config;
    }

    private static List<StageConfig> validateStages(List<StageConfig> list) throws InvalidConfigException
    {
        require(!list.isEmpty(), "$", "at least one stage is required");
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < list.size(); i++)
        {
            StageConfig stage = list.get(i);
            String path = "$[" + i + "]";
            require(stage != null, path, "stage must be an object");
            requireText(stage.id(), path + ".id");
            require(ids.add(stage.id()), path + ".id", "duplicate stage id '" + stage.id() + "'");
            require(stage.order() >= 0, path + ".order", "must not be negative");
            requireText(stage.displayName(), path + ".displayName");
            requireText(stage.astagesStage(), path + ".astagesStage");
            require(stage.messages() != null, path + ".messages", "is required");
        }
        return List.copyOf(list);
    }
}
