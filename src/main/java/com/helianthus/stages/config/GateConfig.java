package com.helianthus.stages.config;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record GateConfig(
        double radius,
        int quorumPerHouse,
        int commitTimeoutSeconds,
        int ceremonySeconds,
        int abortCooldownSeconds,
        boolean requireSameDimension,
        List<String> allowedGameModes,
        int tickIntervalTicks,
        String ceremonyParticle,
        String activeParticle,
        String completionSound,
        String ceremonyTickSound)
{
    public static final String DEFAULT_CEREMONY_PARTICLE = "minecraft:enchant";
    public static final String DEFAULT_ACTIVE_PARTICLE = "minecraft:portal";
    public static final String DEFAULT_COMPLETION_SOUND = "minecraft:ui.toast.challenge_complete";
    public static final String DEFAULT_CEREMONY_TICK_SOUND = "minecraft:block.enchantment_table.use";

    // namespace:path, where a missing or empty namespace means minecraft
    private static final Pattern IDENTIFIER = Pattern.compile("(?:([a-z0-9_.-]*):)?([a-z0-9_./-]+)");

    // Missing or malformed identifiers fall back to the defaults so an old or broken gate.json still loads
    public GateConfig
    {
        allowedGameModes = allowedGameModes == null ? null : List.copyOf(allowedGameModes);
        ceremonyParticle = identifierOr(ceremonyParticle, DEFAULT_CEREMONY_PARTICLE);
        activeParticle = identifierOr(activeParticle, DEFAULT_ACTIVE_PARTICLE);
        completionSound = identifierOr(completionSound, DEFAULT_COMPLETION_SOUND);
        ceremonyTickSound = identifierOr(ceremonyTickSound, DEFAULT_CEREMONY_TICK_SOUND);
    }

    public GateConfig(double radius, int quorumPerHouse, int commitTimeoutSeconds, int ceremonySeconds,
                      int abortCooldownSeconds, boolean requireSameDimension, List<String> allowedGameModes,
                      int tickIntervalTicks)
    {
        this(radius, quorumPerHouse, commitTimeoutSeconds, ceremonySeconds, abortCooldownSeconds,
                requireSameDimension, allowedGameModes, tickIntervalTicks, null, null, null, null);
    }

    public static GateConfig defaultConfig()
    {
        return new GateConfig(8.0, 1, 30, 10, 60, true, List.of("survival", "adventure"), 20,
                DEFAULT_CEREMONY_PARTICLE, DEFAULT_ACTIVE_PARTICLE, DEFAULT_COMPLETION_SOUND, DEFAULT_CEREMONY_TICK_SOUND);
    }

    private static String identifierOr(String value, String fallback)
    {
        Matcher id = IDENTIFIER.matcher(value == null ? "" : value.trim());
        if (!id.matches())
            return fallback;
        String namespace = id.group(1);
        return (namespace == null || namespace.isEmpty() ? "minecraft" : namespace) + ":" + id.group(2);
    }
}
