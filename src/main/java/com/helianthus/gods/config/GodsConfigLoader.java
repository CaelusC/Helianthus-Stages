package com.helianthus.gods.config;

import com.google.gson.reflect.TypeToken;
import com.helianthus.core.config.JsonConfigFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Loads houses.json, settings.json, debt_tiers.json and gods/&lt;id&gt;/ (god.json, lines/*.json, deals/*.json, events/*.json, requests/*.json). The files refer to each
 * other, so a load is all or nothing: any error keeps the complete previous config.
 */
public final class GodsConfigLoader
{
    public static final String DIRECTORY = "helianthus_gods";

    private static final String HOUSES_FILE = "houses.json";
    private static final String SETTINGS_FILE = "settings.json";
    private static final String TIERS_FILE = "debt_tiers.json";
    private static final String GODS_FOLDER = "gods";
    private static final String BUNDLED = "/defaults/" + DIRECTORY + "/";

    private final GodsConfigValidator validator;
    private volatile GodsConfig config = GodsConfig.EMPTY;

    public GodsConfigLoader(Predicate<String> knownItem, Predicate<String> knownEffect)
    {
        this.validator = new GodsConfigValidator(knownItem, knownEffect);
    }

    public GodsConfig get()
    {
        return config;
    }

    // Returns the errors, each formatted as "<file>: <path>: <message>"; empty means the new config is active
    public synchronized List<String> reload(Path root)
    {
        List<String> errors = new ArrayList<>();
        try
        {
            writeDefaults(root);
            GodsConfig loaded = load(root, errors);
            if (errors.isEmpty())
                config = loaded;
        }
        catch (IOException e)
        {
            errors.add(DIRECTORY + ": $: " + e);
        }
        return List.copyOf(errors);
    }

    // The sample gods are only written while there is no gods folder, so deleted ones stay deleted
    private static void writeDefaults(Path root) throws IOException
    {
        boolean firstRun = !Files.exists(root.resolve(GODS_FOLDER));
        for (String file : JsonConfigFile.readBundled(GodsConfigLoader.class, BUNDLED + "index.json", new TypeToken<List<String>>() {}))
        {
            Path target = root.resolve(file);
            if (Files.exists(target) || !(firstRun || file.equals(HOUSES_FILE) || file.equals(SETTINGS_FILE) || file.equals(TIERS_FILE)))
                continue;
            Files.createDirectories(target.getParent());
            try (InputStream in = GodsConfigLoader.class.getResourceAsStream(BUNDLED + file))
            {
                if (in == null)
                    throw new IllegalStateException("Missing bundled config " + file);
                Files.copy(in, target);
            }
        }
    }

    private GodsConfig load(Path root, List<String> errors) throws IOException
    {
        List<HouseDef> houses = read(root, HOUSES_FILE, new TypeToken<>() {}, validator::houses, errors);
        GodsSettings settings = read(root, SETTINGS_FILE, TypeToken.get(GodsSettings.class), validator::settings, errors);
        List<TierDef> tiers = read(root, TIERS_FILE, new TypeToken<>() {}, validator::tiers, errors);
        List<God> gods = new ArrayList<>();
        for (Path folder : list(root.resolve(GODS_FOLDER), Files::isDirectory))
        {
            String id = folder.getFileName().toString();
            String base = GODS_FOLDER + "/" + id + "/";
            if (!Files.exists(folder.resolve("god.json")))
            {
                errors.add(base + "god.json: $: file is missing");
                continue;
            }
            GodDef def = read(root, base + "god.json", TypeToken.get(GodDef.class), god -> validator.god(god, id, houses), errors);
            List<LineDef> lines = readAll(root, base + "lines", new TypeToken<List<LineDef>>() {}, validator::lines, errors)
                    .stream().flatMap(List::stream).toList();
            List<DealDef> deals = readAll(root, base + "deals", TypeToken.get(DealDef.class), validator::deal, errors);
            List<EventDef> events = readAll(root, base + "events", TypeToken.get(EventDef.class), validator::event, errors);
            List<RequestDef> requests = readAll(root, base + "requests", TypeToken.get(RequestDef.class), validator::request, errors);
            requireUnique(deals, DealDef::id, base + "deals", errors);
            requireUnique(events, EventDef::id, base + "events", errors);
            requireUnique(requests, RequestDef::id, base + "requests", errors);
            gods.add(new God(def, lines, deals, events, requests));
        }
        return new GodsConfig(houses, List.copyOf(gods), settings, tiers);
    }

    private static <T> List<T> readAll(Path root, String folder, TypeToken<T> type, JsonConfigFile.Validator<T> validator,
                                       List<String> errors) throws IOException
    {
        List<T> values = new ArrayList<>();
        for (Path file : list(root.resolve(folder), path -> path.toString().endsWith(".json")))
        {
            T value = read(root, folder + "/" + file.getFileName(), type, validator, errors);
            if (value != null)
                values.add(value);
        }
        return List.copyOf(values);
    }

    // Null when the file was rejected, in which case an error was added
    private static <T> T read(Path root, String file, TypeToken<T> type, JsonConfigFile.Validator<T> validator, List<String> errors)
    {
        JsonConfigFile<T> json = new JsonConfigFile<>(file, type, null, validator);
        json.reload(root, errors);
        return json.get();
    }

    private static List<Path> list(Path folder, Predicate<Path> filter) throws IOException
    {
        if (!Files.isDirectory(folder))
            return List.of();
        try (Stream<Path> paths = Files.list(folder))
        {
            return paths.filter(filter).sorted().toList();
        }
    }

    private static <T> void requireUnique(List<T> values, Function<T, String> id, String folder, List<String> errors)
    {
        Set<String> seen = new HashSet<>();
        for (T value : values)
            if (!seen.add(id.apply(value)))
                errors.add(folder + ": $.id: duplicate id '" + id.apply(value) + "'");
    }
}
