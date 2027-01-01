package com.helianthus;

import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodsConfigLoader;
import com.helianthus.gods.config.HouseDef;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.HouseConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

// Every season folder must load as shipped, and none of its ids may appear in the mod's Java code
class ModpackExamplesTest
{
    private static final Path PROJECT = Path.of(System.getProperty("helianthus.projectDir"));
    private static final Path EXAMPLES = PROJECT.resolve("modpack_configs/examples");

    @Test
    void seasonsLoadAndStayOutOfJava(@TempDir Path temp) throws IOException
    {
        List<Path> seasons = list(EXAMPLES);
        assertFalse(seasons.isEmpty());
        String sources = sources();
        for (Path season : seasons)
        {
            Path stages = copy(season.resolve(ConfigManager.DIRECTORY), temp.resolve(season.getFileName()).resolve(ConfigManager.DIRECTORY));
            Path gods = copy(season.resolve(GodsConfigLoader.DIRECTORY), temp.resolve(season.getFileName()).resolve(GodsConfigLoader.DIRECTORY));

            ConfigManager.load(stages);
            assertEquals(List.of(), ConfigManager.getLastErrors());
            GodsConfigLoader loader = new GodsConfigLoader(item -> item.startsWith("minecraft:"), effect -> effect.startsWith("minecraft:"));
            assertEquals(List.of(), loader.reload(gods));

            // Both modules must map the same FTB teams
            assertEquals(ConfigManager.getHouses().stream().map(HouseConfig::team).toList(),
                    loader.get().houses().stream().map(HouseDef::team).toList());
            Set<String> ids = new TreeSet<>();
            loader.get().houses().forEach(house -> ids.add(house.id()));
            loader.get().gods().stream().map(God::id).forEach(ids::add);
            ids.forEach(id -> assertFalse(sources.contains("\"" + id + "\""), id + " is hardcoded"));
        }
    }

    private static String sources() throws IOException
    {
        StringBuilder text = new StringBuilder();
        try (Stream<Path> files = Files.walk(PROJECT.resolve("src/main/java")))
        {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList())
                text.append(Files.readString(file));
        }
        return text.toString();
    }

    private static Path copy(Path from, Path to) throws IOException
    {
        try (Stream<Path> files = Files.walk(from))
        {
            for (Path file : files.filter(Files::isRegularFile).toList())
            {
                Path target = to.resolve(from.relativize(file).toString());
                Files.createDirectories(target.getParent());
                Files.copy(file, target);
            }
        }
        return to;
    }

    private static List<Path> list(Path folder) throws IOException
    {
        try (Stream<Path> paths = Files.list(folder))
        {
            return paths.filter(Files::isDirectory).sorted().toList();
        }
    }
}
