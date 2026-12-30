package com.helianthus.gods;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class GodsSourceRulesTest
{
    private static final Path PROJECT = Path.of(System.getProperty("helianthus.projectDir"));
    private static final Path SOURCES = PROJECT.resolve("src/main/java/com/helianthus/gods");
    private static final Path DEFAULTS = PROJECT.resolve("src/main/resources/defaults/helianthus_gods");

    @Test
    void sourcesHaveNoSampleIdsWallClockOrStagesImports() throws IOException
    {
        Set<String> ids = new TreeSet<>();
        for (JsonElement house : JsonParser.parseString(Files.readString(DEFAULTS.resolve("houses.json"))).getAsJsonArray())
            ids.add("\"" + house.getAsJsonObject().get("id").getAsString() + "\"");
        try (Stream<Path> gods = Files.list(DEFAULTS.resolve("gods")))
        {
            gods.forEach(god -> ids.add(god.getFileName().toString()));
        }
        assertFalse(ids.isEmpty());

        for (Path file : files(SOURCES))
        {
            String source = Files.readString(file);
            // The validator lists the vanilla chat color names, some of which equal a sample house id
            if (!file.endsWith("GodsConfigValidator.java"))
                ids.forEach(id -> assertFalse(source.contains(id), file + " contains " + id));
            assertFalse(source.contains("currentTimeMillis"), file + " reads the system time");
            // GameTests need the mod id
            if (!file.toString().contains("gametest"))
                assertFalse(source.contains("import com.helianthus.stages"), file + " depends on stages");
        }
    }

    @Test
    void configRulesAndPlayerStateAreFreeOfMinecraft() throws IOException
    {
        for (Path file : files(SOURCES))
        {
            String path = SOURCES.relativize(file).toString().replace('\\', '/');
            if (path.startsWith("config/") || path.startsWith("rule/") || path.equals("state/PlayerGodState.java") || path.equals("state/ActiveDeal.java"))
                assertFalse(Files.readString(file).contains("net.minecraft"), path);
        }
    }

    @Test
    void indexListsEveryBundledFile() throws IOException
    {
        JsonArray index = JsonParser.parseString(Files.readString(DEFAULTS.resolve("index.json"))).getAsJsonArray();
        Set<String> listed = index.asList().stream().map(JsonElement::getAsString).collect(Collectors.toCollection(TreeSet::new));
        Set<String> present = files(DEFAULTS).stream().map(file -> DEFAULTS.relativize(file).toString().replace('\\', '/'))
                .filter(file -> !file.equals("index.json")).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(present, listed);
    }

    private static List<Path> files(Path root) throws IOException
    {
        try (Stream<Path> files = Files.walk(root))
        {
            return files.filter(Files::isRegularFile).filter(file -> !file.endsWith(".DS_Store")).toList();
        }
    }
}
