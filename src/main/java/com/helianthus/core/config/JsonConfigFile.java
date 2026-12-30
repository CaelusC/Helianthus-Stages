package com.helianthus.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * One reloadable JSON config file. The directory is passed per reload, so any config folder can use it.
 * A file that fails to parse or validate is reported and the previously active value stays in place.
 */
public final class JsonConfigFile<T>
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final String name;
    private final TypeToken<T> type;
    private final T defaults;
    private final Validator<T> validator;
    private volatile T value;

    public JsonConfigFile(String name, TypeToken<T> type, T defaults, Validator<T> validator)
    {
        this.name = name;
        this.type = type;
        this.defaults = defaults;
        this.validator = validator;
        this.value = defaults;
    }

    public T get()
    {
        return value;
    }

    // Writes the defaults if the file is missing, then loads it. Errors are added as "<file>: <path>: <message>".
    public synchronized void reload(Path directory, List<String> errors)
    {
        writeDefaultsIfMissing(directory, errors);
        JsonReader json = null;
        try (Reader reader = Files.newBufferedReader(directory.resolve(name), StandardCharsets.UTF_8))
        {
            json = new JsonReader(reader);
            T loaded = GSON.getAdapter(type).read(json);
            InvalidConfigException.require(loaded != null, "$", "file is empty");
            value = validator.validate(loaded);
        }
        catch (InvalidConfigException e)
        {
            report(errors, e.path(), e.getMessage());
        }
        catch (IOException | RuntimeException e)
        {
            // The reader's path points at the element that failed to parse
            report(errors, json == null ? "$" : json.getPath(), e.getMessage());
        }
    }

    // Reads defaults bundled in the mod jar; a missing or broken one is a packaging bug, so it throws
    public static <T> T readBundled(Class<?> owner, String resource, TypeToken<T> type)
    {
        try (InputStream in = owner.getResourceAsStream(resource))
        {
            if (in == null)
                throw new IllegalStateException("Missing bundled config " + resource);
            return GSON.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), type.getType());
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    private void writeDefaultsIfMissing(Path directory, List<String> errors)
    {
        Path path = directory.resolve(name);
        if (Files.exists(path))
            return;
        try
        {
            Files.createDirectories(directory);
            Files.writeString(path, GSON.toJson(defaults), StandardCharsets.UTF_8);
            LOGGER.info("Created default config {}", path);
        }
        catch (IOException e)
        {
            report(errors, "$", "could not write default file: " + e.getMessage());
        }
    }

    private void report(List<String> errors, String path, String message)
    {
        String error = name + ": " + path + ": " + message;
        errors.add(error);
        LOGGER.error("Invalid config {}, keeping previous values", error);
    }

    // Returns the value to activate, which lets a validator also make it immutable
    @FunctionalInterface
    public interface Validator<T>
    {
        T validate(T value) throws InvalidConfigException;
    }
}
