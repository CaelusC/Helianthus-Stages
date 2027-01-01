package com.helianthus.gods.config;

import com.helianthus.core.config.InvalidConfigException;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static com.helianthus.core.config.InvalidConfigException.require;
import static com.helianthus.core.config.InvalidConfigException.requireText;

// knownItem is passed in because the item registry is a Minecraft class
record GodsConfigValidator(Predicate<String> knownItem)
{
    private static final int MAX_AMOUNT = 10_000;
    private static final Set<String> COLORS = Set.of("black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple",
            "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white");
    private static final Set<String> LINE_TRIGGERS = Set.of(LineDef.GREET, LineDef.NO_OFFER, LineDef.ACCEPT, LineDef.DECLINE);
    private static final Set<String> EVENT_TRIGGERS = Set.of(EventDef.LOGIN, EventDef.RESPAWN, EventDef.DEAL_EXPIRED);
    private static final Set<String> DISPLAYS = Set.of(EventDef.CHAT, EventDef.TITLE);
    private static final Set<String> EFFECTS = Set.of(Effect.LEVELS, Effect.ITEM, Effect.MAX_HEALTH, Effect.DEBT);

    List<HouseDef> houses(List<HouseDef> houses) throws InvalidConfigException
    {
        require(!houses.isEmpty(), "$", "at least one house is required");
        Set<String> ids = new HashSet<>();
        Set<String> teams = new HashSet<>();
        for (int i = 0; i < houses.size(); i++)
        {
            HouseDef house = houses.get(i);
            String path = "$[" + i + "]";
            require(house != null, path, "must be an object");
            requireId(house.id(), path + ".id");
            requireText(house.name(), path + ".name");
            requireText(house.team(), path + ".team");
            require(ids.add(house.id()), path + ".id", "duplicate house '" + house.id() + "'");
            require(teams.add(house.team()), path + ".team", "duplicate team '" + house.team() + "'");
        }
        return List.copyOf(houses);
    }

    // A null house list means houses.json was rejected, so the reference cannot be checked
    GodDef god(GodDef god, String folder, List<HouseDef> houses) throws InvalidConfigException
    {
        requireId(god.id(), "$.id");
        require(god.id().equals(folder), "$.id", "must match the folder name '" + folder + "'");
        requireText(god.name(), "$.name");
        requireOneOf(god.color(), COLORS, "$.color");
        requireText(god.house(), "$.house");
        require(houses == null || houses.stream().anyMatch(house -> house.id().equals(god.house())), "$.house", "unknown house '" + god.house() + "'");
        weighting(god.homeHouse(), "$.homeHouse");
        weighting(god.offHouse(), "$.offHouse");
        require(god.offerCooldownSeconds() >= 0, "$.offerCooldownSeconds", "must not be negative");
        require(god.offerExpirySeconds() > 0, "$.offerExpirySeconds", "must be greater than 0");
        requireText(god.acceptLabel(), "$.acceptLabel");
        requireText(god.declineLabel(), "$.declineLabel");
        return god;
    }

    List<LineDef> lines(List<LineDef> lines) throws InvalidConfigException
    {
        for (int i = 0; i < lines.size(); i++)
        {
            LineDef line = lines.get(i);
            String path = "$[" + i + "]";
            require(line != null, path, "must be an object");
            requireOneOf(line.on(), LINE_TRIGGERS, path + ".on");
            requireText(line.text(), path + ".text");
            require(line.weight() > 0, path + ".weight", "must be greater than 0");
            condition(line.when(), path + ".when");
        }
        return List.copyOf(lines);
    }

    DealDef deal(DealDef deal) throws InvalidConfigException
    {
        requireId(deal.id(), "$.id");
        requireText(deal.name(), "$.name");
        requireText(deal.pitch(), "$.pitch");
        require(deal.weight() > 0, "$.weight", "must be greater than 0");
        require(!deal.gain().isEmpty(), "$.gain", "at least one gain is required");
        effects(deal.gain(), "$.gain");
        effects(deal.cost(), "$.cost");
        effects(deal.hiddenCost(), "$.hiddenCost");
        require(deal.deceptive() || deal.hiddenCost().isEmpty(), "$.hiddenCost", "only allowed when deceptive is true");
        require(!deal.deceptive() || !deal.hiddenCost().isEmpty(), "$.hiddenCost", "is required when deceptive is true");
        require(deal.durationSeconds() >= 0, "$.durationSeconds", "must not be negative");
        require(deal.cooldownSeconds() >= 0, "$.cooldownSeconds", "must not be negative");
        condition(deal.when(), "$.when");
        return deal;
    }

    EventDef event(EventDef event) throws InvalidConfigException
    {
        requireId(event.id(), "$.id");
        requireOneOf(event.on(), EVENT_TRIGGERS, "$.on");
        requireText(event.text(), "$.text");
        requireOneOf(event.display(), DISPLAYS, "$.display");
        require(event.chance() > 0 && event.chance() <= 1, "$.chance", "must be above 0 and at most 1");
        require(event.cooldownSeconds() >= 0, "$.cooldownSeconds", "must not be negative");
        condition(event.when(), "$.when");
        return event;
    }

    private void effects(List<Effect> effects, String listPath) throws InvalidConfigException
    {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < effects.size(); i++)
        {
            Effect effect = effects.get(i);
            String path = listPath + "[" + i + "]";
            requireOneOf(effect.type(), EFFECTS, path + ".type");
            require(effect.amount() > 0 && effect.amount() <= MAX_AMOUNT, path + ".amount", "must be between 1 and " + MAX_AMOUNT);
            boolean isItem = effect.type().equals(Effect.ITEM);
            require(isItem == (effect.item() != null), path + ".item", "is required for item effects and not allowed for others");
            require(!isItem || knownItem.test(effect.item()), path + ".item", "unknown item '" + effect.item() + "'");
            require(seen.add(effect.type() + "|" + effect.item()), path, "duplicate effect, use one entry with the full amount");
        }
    }

    private static void condition(Condition when, String path) throws InvalidConfigException
    {
        if (when.house() != null)
            requireOneOf(when.house(), Set.of(Condition.HOME, Condition.OFF), path + ".house");
        if (when.stage() != null)
            requireText(when.stage(), path + ".stage");
        if (when.notStage() != null)
            requireText(when.notStage(), path + ".notStage");
        require(when.stage() == null || !when.stage().equals(when.notStage()), path + ".notStage", "must differ from stage");
    }

    private static void weighting(Weighting weighting, String path) throws InvalidConfigException
    {
        require(weighting != null, path, "is required");
        require(weighting.gain() > 0 && weighting.gain() <= 10, path + ".gain", "must be above 0 and at most 10");
        require(weighting.cost() > 0 && weighting.cost() <= 10, path + ".cost", "must be above 0 and at most 10");
    }

    // Ids end up in commands and folder names
    private static void requireId(String id, String path) throws InvalidConfigException
    {
        requireText(id, path);
        require(id.matches("[a-z0-9_]+"), path, "may only contain a-z, 0-9 and _");
    }

    private static void requireOneOf(String value, Set<String> allowed, String path) throws InvalidConfigException
    {
        require(value != null && allowed.contains(value), path, "must be one of " + allowed.stream().sorted().toList());
    }
}
