package com.helianthus.core.bridge;

import java.util.Collection;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Matches FTB Teams short names against configured team ids. FTB Teams builds a short name as the display name
 * plus '#' and the first 8 hex digits of the team UUID, so "sun" is configured but "sun#1a2b3c4d" is reported.
 * A configured id may include the suffix to pin one specific team.
 */
public final class TeamMatcher
{
    private static final Pattern ID_SUFFIX = Pattern.compile("#[0-9a-fA-F]{8}$");

    private TeamMatcher()
    {
    }

    public static String baseName(String shortName)
    {
        return ID_SUFFIX.matcher(shortName).replaceFirst("");
    }

    // An exact match wins, so a pinned id is preferred over a plain one with the same name
    public static <T> Optional<T> find(Collection<T> candidates, Function<T, String> teamId, String shortName)
    {
        if (shortName == null)
            return Optional.empty();
        String base = baseName(shortName);
        return candidates.stream().filter(candidate -> teamId.apply(candidate).equals(shortName)).findFirst()
                .or(() -> candidates.stream().filter(candidate -> teamId.apply(candidate).equals(base)).findFirst());
    }
}
