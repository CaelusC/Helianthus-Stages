package com.helianthus.core.bridge;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Matches FTB Teams short names against configured team ids. FTB Teams builds a short name as the display name
 * plus '#' and the first 8 hex digits of the team UUID, so "sun" is configured but "sun#1a2b3c4d" is reported.
 * A configured id may include the suffix to pin one specific team. Letter case only matters when two ids differ
 * in nothing else; a name that fits several of those without equalling one matches none.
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

    // The full name is tried first, so a pinned id is preferred over a plain one with the same name
    public static <T> Optional<T> find(Collection<T> candidates, Function<T, String> teamId, String shortName)
    {
        if (shortName == null)
            return Optional.empty();
        return findName(candidates, teamId, shortName).or(() -> findName(candidates, teamId, baseName(shortName)));
    }

    private static <T> Optional<T> findName(Collection<T> candidates, Function<T, String> teamId, String name)
    {
        return candidates.stream().filter(candidate -> teamId.apply(candidate).equals(name)).findFirst().or(() -> {
            List<T> matches = candidates.stream().filter(candidate -> teamId.apply(candidate).equalsIgnoreCase(name)).toList();
            return matches.size() == 1 ? Optional.of(matches.get(0)) : Optional.empty();
        });
    }
}
