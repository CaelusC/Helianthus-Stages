package com.helianthus.stages.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.helianthus.stages.HelianthusStages;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Resolves the sample allowlist against the real item registry and tags, which a unit test does not have
@GameTestHolder(HelianthusStages.MODID)
@PrefixGameTestTemplate(false)
public final class AllowlistGameTests
{
    private static final String EXEMPT = "exempt";

    private AllowlistGameTests()
    {
    }

    @GameTest(template = "gametest/empty", timeoutTicks = 40)
    public static void allowlistOpensItemsWithTheirOwnStage(GameTestHelper helper) throws IOException
    {
        JsonObject allowlist = read("helianthus_allowlist.json");
        Map<String, JsonObject> tiers = new LinkedHashMap<>();
        tiers.put(EXEMPT, allowlist.getAsJsonObject(EXEMPT));
        allowlist.getAsJsonObject("stages").entrySet().forEach(entry -> tiers.put(entry.getKey(), entry.getValue().getAsJsonObject()));

        // Same rule as the script: the first tier that lists an item opens it
        Map<Item, String> opensWith = new LinkedHashMap<>();
        tiers.forEach((tier, lists) -> {
            for (JsonElement id : lists.getAsJsonArray("tags"))
            {
                List<Item> items = ForgeRegistries.ITEMS.tags().getTag(TagKey.create(Registries.ITEM, new ResourceLocation(id.getAsString()))).stream().toList();
                helper.assertTrue(!items.isEmpty(), "tag " + id + " is empty or unknown");
                items.forEach(item -> opensWith.putIfAbsent(item, tier));
            }
            for (JsonElement id : lists.getAsJsonArray("items"))
                opensWith.putIfAbsent(item(helper, id), tier);
        });
        tiers.forEach((tier, lists) -> lists.getAsJsonArray("items").forEach(id ->
                helper.assertTrue(tier.equals(opensWith.get(item(helper, id))), id + " is listed for " + tier + " but opens with " + opensWith.get(item(helper, id)))));

        JsonObject highRisk = read("helianthus_high_risk.json");
        for (JsonElement id : highRisk.getAsJsonArray("never"))
            helper.assertTrue(!opensWith.containsKey(item(helper, id)), id + " must stay locked but opens with " + opensWith.get(item(helper, id)));
        for (JsonElement id : highRisk.getAsJsonArray("notEarly"))
        {
            String tier = opensWith.get(item(helper, id));
            helper.assertTrue(tier != null && !tier.equals(EXEMPT) && !tier.equals("starter"), id + " opens with " + tier);
        }
        opensWith.forEach((item, tier) -> helper.assertTrue(!(item instanceof SpawnEggItem), item + " opens with " + tier));
        helper.succeed();
    }

    private static Item item(GameTestHelper helper, JsonElement id)
    {
        ResourceLocation key = new ResourceLocation(id.getAsString());
        helper.assertTrue(ForgeRegistries.ITEMS.containsKey(key), "unknown item " + key);
        return ForgeRegistries.ITEMS.getValue(key);
    }

    private static JsonObject read(String file) throws IOException
    {
        Path path = Path.of(System.getProperty("helianthus.projectDir"), "modpack_configs/kubejs/config", file);
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }
}
