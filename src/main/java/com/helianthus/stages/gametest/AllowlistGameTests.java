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
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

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
        check(helper, read("kubejs/config/helianthus_allowlist.json"), Set.of(EXEMPT, "starter"));
        helper.succeed();
    }

    @GameTest(template = "gametest/empty", timeoutTicks = 40)
    public static void seasonAllowlistHasNoBackwardRecipes(GameTestHelper helper) throws IOException
    {
        JsonObject allowlist = read("season_1/config/helianthus_allowlist.json");
        Map<Item, String> opensWith = check(helper, allowlist, Set.of(EXEMPT));
        List<String> order = List.copyOf(new LinkedHashSet<>(opensWith.values()));
        Map<Item, List<Recipe<?>>> recipes = new HashMap<>();
        for (Recipe<?> recipe : helper.getLevel().getRecipeManager().getRecipes())
            if (!recipe.isSpecial())
                recipes.computeIfAbsent(recipe.getResultItem(helper.getLevel().registryAccess()).getItem(), item -> new ArrayList<>()).add(recipe);
        List<JsonObject> lists = new ArrayList<>(List.of(allowlist.getAsJsonObject(EXEMPT)));
        allowlist.getAsJsonObject("stages").entrySet().forEach(entry -> lists.add(entry.getValue().getAsJsonObject()));
        List<String> late = new ArrayList<>();
        // Only items listed by id: a tag like minecraft:stairs also opens shapes of blocks from later dimensions
        lists.stream().flatMap(list -> vanilla(list).stream()).map(id -> item(helper, id)).forEach(item -> {
            String tier = opensWith.get(item);
            List<Recipe<?>> ways = recipes.getOrDefault(item, List.of());
            if (!ways.isEmpty() && ways.stream().noneMatch(recipe -> recipe.getIngredients().stream().allMatch(ingredient -> ingredient.isEmpty()
                    || Stream.of(ingredient.getItems()).anyMatch(stack -> opensWith.containsKey(stack.getItem())
                            && order.indexOf(opensWith.get(stack.getItem())) <= order.indexOf(tier)))))
                late.add(item + " (" + tier + ")");
        });
        helper.assertTrue(late.isEmpty(), "craftable only from later tiers: " + late);
        helper.succeed();
    }

    // Returns the tier that opens each vanilla item. Items of other mods are not in this registry and are skipped
    private static Map<Item, String> check(GameTestHelper helper, JsonObject allowlist, Set<String> early) throws IOException
    {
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
            for (JsonElement id : vanilla(lists))
                opensWith.putIfAbsent(item(helper, id), tier);
        });
        tiers.forEach((tier, lists) -> vanilla(lists).forEach(id ->
                helper.assertTrue(tier.equals(opensWith.get(item(helper, id))), id + " is listed for " + tier + " but opens with " + opensWith.get(item(helper, id)))));

        JsonObject highRisk = read("kubejs/config/helianthus_high_risk.json");
        for (JsonElement id : highRisk.getAsJsonArray("never"))
            helper.assertTrue(!opensWith.containsKey(item(helper, id)), id + " must stay locked but opens with " + opensWith.get(item(helper, id)));
        for (JsonElement id : highRisk.getAsJsonArray("notEarly"))
        {
            String tier = opensWith.get(item(helper, id));
            helper.assertTrue(tier != null && !early.contains(tier), id + " opens with " + tier);
        }
        opensWith.forEach((item, tier) -> helper.assertTrue(!(item instanceof SpawnEggItem), item + " opens with " + tier));
        return opensWith;
    }

    private static List<JsonElement> vanilla(JsonObject tier)
    {
        return tier.getAsJsonArray("items").asList().stream().filter(id -> id.getAsString().startsWith("minecraft:")).toList();
    }

    private static Item item(GameTestHelper helper, JsonElement id)
    {
        ResourceLocation key = new ResourceLocation(id.getAsString());
        helper.assertTrue(ForgeRegistries.ITEMS.containsKey(key), "unknown item " + key);
        return ForgeRegistries.ITEMS.getValue(key);
    }

    private static JsonObject read(String file) throws IOException
    {
        Path path = Path.of(System.getProperty("helianthus.projectDir"), "modpack_configs", file);
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }
}
