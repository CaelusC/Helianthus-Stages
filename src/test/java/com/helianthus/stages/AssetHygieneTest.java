package com.helianthus.stages;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.helianthus.stages.registry.HelianthusRegistry;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class AssetHygieneTest
{
    private static final String ASSETS = "/assets/" + HelianthusStages.MODID + "/";

    @Test
    void altarHasBlockstateModelsAndName() throws IOException
    {
        String id = HelianthusRegistry.ALTAR_ID;
        assertNotNull(resource("blockstates/" + id + ".json"), "missing blockstate");
        assertNotNull(resource("models/block/" + id + ".json"), "missing block model");
        assertNotNull(resource("models/item/" + id + ".json"), "missing item model");
        assertNotNull(resource("textures/block/" + id + ".png"), "missing texture");
        assertTrue(lang().has("block." + HelianthusStages.MODID + "." + id), "missing lang name");
    }

    @Test
    void altarDropsItselfWhenMinedWithAPickaxe() throws IOException
    {
        String id = HelianthusStages.MODID + ":" + HelianthusRegistry.ALTAR_ID;
        for (String path : new String[] {"/data/" + HelianthusStages.MODID + "/loot_tables/blocks/" + HelianthusRegistry.ALTAR_ID + ".json",
                "/data/minecraft/tags/blocks/mineable/pickaxe.json"})
        {
            try (InputStream in = AssetHygieneTest.class.getResourceAsStream(path))
            {
                assertNotNull(in, "missing " + path);
                assertTrue(new String(in.readAllBytes(), StandardCharsets.UTF_8).contains("\"" + id + "\""), path);
            }
        }
    }

    @Test
    void noTemplateExampleEntriesRemain() throws IOException
    {
        assertTrue(lang().keySet().stream().noneMatch(key -> key.contains("example")), "stale template lang keys");
        assertNull(resource("blockstates/example_block.json"));
        assertNull(resource("models/item/example_item.json"));
    }

    private static InputStream resource(String path)
    {
        return AssetHygieneTest.class.getResourceAsStream(ASSETS + path);
    }

    private static JsonObject lang() throws IOException
    {
        try (InputStream in = resource("lang/en_us.json"))
        {
            assertNotNull(in, "missing en_us.json");
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
