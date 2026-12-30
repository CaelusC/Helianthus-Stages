package com.helianthus.core.config;

import com.google.gson.reflect.TypeToken;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonConfigFileTest
{
    private record Sample(String id)
    {
    }

    @TempDir
    Path tempDir;

    private final List<String> errors = new ArrayList<>();
    private final JsonConfigFile<Sample> file = new JsonConfigFile<>("sample.json", TypeToken.get(Sample.class),
            new Sample("default"), sample -> {
                InvalidConfigException.requireText(sample.id(), "$.id");
                return sample;
            });

    @Test
    void servesAnyConfigDirectory() throws IOException
    {
        for (String directory : List.of("helianthus_stages", "helianthus_gods"))
        {
            Path dir = tempDir.resolve(directory);
            file.reload(dir, errors);
            assertTrue(Files.isRegularFile(dir.resolve("sample.json")));
            assertEquals(new Sample("default"), file.get());

            Files.writeString(dir.resolve("sample.json"), "{\"id\": \"" + directory + "\"}");
            file.reload(dir, errors);
            assertEquals(new Sample(directory), file.get());
        }
        assertEquals(List.of(), errors);
    }

    @Test
    void invalidOrEmptyFileKeepsPreviousValue() throws IOException
    {
        Path path = tempDir.resolve("sample.json");
        Files.writeString(path, "{\"id\": \"first\"}");
        file.reload(tempDir, errors);

        Files.writeString(path, "{}");
        file.reload(tempDir, errors);
        Files.writeString(path, "null");
        file.reload(tempDir, errors);

        assertEquals(new Sample("first"), file.get());
        assertEquals(List.of("sample.json: $.id: is required", "sample.json: $: file is empty"), errors);
    }

    @Test
    void missingBundledResourceThrows()
    {
        assertThrows(IllegalStateException.class,
                () -> JsonConfigFile.readBundled(getClass(), "/defaults/absent.json", TypeToken.get(Sample.class)));
    }
}
