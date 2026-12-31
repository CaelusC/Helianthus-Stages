package com.helianthus.stages;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.helianthus.gods.rule.GodView;
import com.helianthus.stages.block.AltarState;
import com.helianthus.stages.registry.HelianthusRegistry;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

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
    void everyAltarStateHasItsOwnModelAndTextures() throws IOException
    {
        JsonObject variants = json("blockstates/" + HelianthusRegistry.ALTAR_ID + ".json").getAsJsonObject("variants");
        assertEquals(AltarState.values().length, variants.size());
        Set<String> tops = new HashSet<>();
        for (AltarState state : AltarState.values())
        {
            String model = variants.getAsJsonObject("state=" + state.getSerializedName()).get("model").getAsString();
            JsonObject textures = json("models/" + path(model) + ".json").getAsJsonObject("textures");
            for (String key : textures.keySet())
                assertNotNull(resource("textures/" + path(textures.get(key).getAsString()) + ".png"), model + " " + key);
            tops.add(textures.get("top").getAsString());
        }
        assertEquals(AltarState.values().length, tops.size(), "states share a texture");
    }

    @Test
    void everyAltarSoundHasASubtitleAndAnExistingSource() throws IOException
    {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        JsonObject sounds = json("sounds.json");
        assertEquals(HelianthusRegistry.SOUNDS.getEntries().stream().map(sound -> sound.getId().getPath()).collect(Collectors.toSet()),
                sounds.keySet());
        for (String name : sounds.keySet())
        {
            JsonObject sound = sounds.getAsJsonObject(name);
            assertTrue(lang().has(sound.get("subtitle").getAsString()), name);
            for (JsonElement source : sound.getAsJsonArray("sounds"))
            {
                assertEquals("event", source.getAsJsonObject().get("type").getAsString(), name);
                assertTrue(BuiltInRegistries.SOUND_EVENT.containsKey(new ResourceLocation(source.getAsJsonObject().get("name").getAsString())), name);
            }
        }
    }

    // Bedrock is in both tags; without them the dragon and the wither ignore its hardness
    @Test
    void altarIsImmuneToBossesAndKeepsItsLootTable() throws IOException
    {
        String id = HelianthusStages.MODID + ":" + HelianthusRegistry.ALTAR_ID;
        for (String path : new String[] {"/data/" + HelianthusStages.MODID + "/loot_tables/blocks/" + HelianthusRegistry.ALTAR_ID + ".json",
                "/data/minecraft/tags/blocks/dragon_immune.json", "/data/minecraft/tags/blocks/wither_immune.json"})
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

    @Test
    void godScreenNoticesHaveText() throws IOException
    {
        for (GodView.Notice notice : GodView.Notice.values())
            if (notice != GodView.Notice.NONE && notice != GodView.Notice.OFFERED)
                assertTrue(lang().has("gui." + HelianthusStages.MODID + ".god.notice." + notice.name().toLowerCase(Locale.ROOT)), notice.name());
    }

    private static InputStream resource(String path)
    {
        return AssetHygieneTest.class.getResourceAsStream(ASSETS + path);
    }

    private static String path(String id)
    {
        return id.substring((HelianthusStages.MODID + ":").length());
    }

    private static JsonObject lang() throws IOException
    {
        return json("lang/en_us.json");
    }

    private static JsonObject json(String path) throws IOException
    {
        try (InputStream in = resource(path))
        {
            assertNotNull(in, "missing " + path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
