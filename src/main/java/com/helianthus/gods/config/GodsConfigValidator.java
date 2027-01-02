package com.helianthus.gods.config;

import com.helianthus.core.config.InvalidConfigException;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static com.helianthus.core.config.InvalidConfigException.require;
import static com.helianthus.core.config.InvalidConfigException.requireText;

// knownItem and knownEffect are passed in because the registries are Minecraft classes
record GodsConfigValidator(Predicate<String> knownItem, Predicate<String> knownEffect)
{
    private static final int MAX_AMOUNT = 10_000;
    private static final Set<String> COLORS = Set.of("black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple",
            "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white");
    private static final Set<String> LINE_TRIGGERS = Set.of(LineDef.GREET, LineDef.NO_OFFER, LineDef.ACCEPT, LineDef.DECLINE);
    private static final Set<String> EVENT_TRIGGERS = Set.of(EventDef.LOGIN, EventDef.RESPAWN, EventDef.DEAL_EXPIRED);
    private static final Set<String> DISPLAYS = Set.of(EventDef.CHAT, EventDef.TITLE);
    private static final Set<String> EFFECTS = Set.of(Effect.LEVELS, Effect.ITEM, Effect.MAX_HEALTH, Effect.DEBT, Effect.FOOD, Effect.EFFECT);
    private static final Set<String> REASONS = Set.of(RequestDef.DEBT, RequestDef.STALLED, RequestDef.IMPATIENCE);
    private static final int MIN_GLOBAL_COOLDOWN_DAYS = 7;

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
        requireText(god.acceptLabel(), "$.acceptLabel");
        requireText(god.declineLabel(), "$.declineLabel");
        // Otherwise a player who ran out of deals could never pay
        require(god.debtLimit() == null || god.tithe() != null, "$.tithe", "is required with a debtLimit");
        if (god.debtLimit() != null)
            debtLimit(god.debtLimit());
        if (god.tithe() != null)
            tithe(god.tithe());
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

    RequestDef request(RequestDef request) throws InvalidConfigException
    {
        requireId(request.id(), "$.id");
        requireText(request.name(), "$.name");
        requireText(request.text(), "$.text");
        requireOneOf(request.reason(), REASONS, "$.reason");
        require(request.weight() > 0, "$.weight", "must be greater than 0");
        require(request.item() != null && knownItem.test(request.item()), "$.item", "unknown item '" + request.item() + "'");
        if (request.amountPerPlayer() == null)
        {
            require(request.amount() > 0 && request.amount() <= MAX_AMOUNT, "$.amount", "must be between 1 and " + MAX_AMOUNT);
            require(request.minAmount() == null && request.maxAmount() == null, "$.amountPerPlayer", "is required with minAmount and maxAmount");
        }
        else
        {
            require(request.amount() == 0, "$.amount", "is not allowed together with amountPerPlayer");
            require(request.amountPerPlayer() > 0 && request.amountPerPlayer() <= MAX_AMOUNT, "$.amountPerPlayer", "must be between 1 and " + MAX_AMOUNT);
            require(request.minAmount() != null && request.minAmount() > 0, "$.minAmount", "must be at least 1");
            require(request.maxAmount() != null && request.maxAmount() >= request.minAmount() && request.maxAmount() <= MAX_AMOUNT,
                    "$.maxAmount", "must be between minAmount and " + MAX_AMOUNT);
        }
        require(!request.penalty().isEmpty(), "$.penalty", "at least one effect is required");
        effects(request.penalty(), "$.penalty");
        require(request.penaltySeconds() >= 0, "$.penaltySeconds", "must not be negative");
        return request;
    }

    GodsSettings settings(GodsSettings settings) throws InvalidConfigException
    {
        require(settings.dealsPerDay() > 0, "$.deals_per_day", "must be greater than 0");
        require(settings.rotationHours() >= 24, "$.rotation_hours", "must be at least 24");
        require(settings.globalChancePerHour() >= 0 && settings.globalChancePerHour() <= 1, "$.global_request_chance_per_hour", "must be between 0 and 1");
        require(settings.globalCooldownDays() >= MIN_GLOBAL_COOLDOWN_DAYS, "$.global_request_cooldown_days", "must be at least " + MIN_GLOBAL_COOLDOWN_DAYS);
        require(settings.globalDeadlineHours() > 0, "$.global_request_deadline_hours", "must be greater than 0");
        require(settings.globalBossBarHours() >= 0 && settings.globalBossBarHours() <= settings.globalDeadlineHours(),
                "$.global_request_boss_bar_hours", "must be between 0 and the deadline");
        require(settings.globalStalledDays() > 0, "$.global_request_stalled_days", "must be greater than 0");
        require(settings.globalActiveDays() > 0, "$.global_request_active_days", "must be greater than 0");
        return settings;
    }

    private void debtLimit(DebtLimit limit) throws InvalidConfigException
    {
        require(limit.cap() > 0 && limit.cap() <= MAX_AMOUNT, "$.debtLimit.cap", "must be between 1 and " + MAX_AMOUNT);
        require(limit.repaymentHours() > 0, "$.debtLimit.repaymentHours", "must be greater than 0");
        require(limit.interestPercent() >= 0 && limit.interestPercent() <= 100, "$.debtLimit.interestPercent", "must be between 0 and 100");
        require(limit.repeatHours() > 0 && limit.repeatHours() <= MAX_AMOUNT, "$.debtLimit.repeatHours", "must be between 1 and " + MAX_AMOUNT);
        require(limit.maxStep() > 0 && limit.maxStep() <= 10, "$.debtLimit.maxStep", "must be between 1 and 10");
        require(limit.lockoutStep() >= 0 && limit.lockoutStep() <= limit.maxStep(), "$.debtLimit.lockoutStep", "must be between 0 and maxStep");
        effects(limit.penalty(), "$.debtLimit.penalty");
    }

    private void tithe(Tithe tithe) throws InvalidConfigException
    {
        require(tithe.item() != null && knownItem.test(tithe.item()), "$.tithe.item", "unknown item '" + tithe.item() + "'");
        require(tithe.amount() > 0 && tithe.amount() <= MAX_AMOUNT, "$.tithe.amount", "must be between 1 and " + MAX_AMOUNT);
        require(tithe.debt() > 0 && tithe.debt() <= MAX_AMOUNT, "$.tithe.debt", "must be between 1 and " + MAX_AMOUNT);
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
            boolean isStatus = effect.type().equals(Effect.EFFECT);
            require(isStatus == (effect.effect() != null), path + ".effect", "is required for status effects and not allowed for others");
            require(!isStatus || knownEffect.test(effect.effect()), path + ".effect", "unknown status effect '" + effect.effect() + "'");
            require(!isStatus || effect.amount() <= 10, path + ".amount", "must be at most 10 for a status effect");
            require(isStatus == (effect.seconds() > 0), path + ".seconds", "must be above 0 for status effects and is not allowed for others");
            require(seen.add(effect.type() + "|" + effect.item() + "|" + effect.effect()), path, "duplicate effect, use one entry with the full amount");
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
