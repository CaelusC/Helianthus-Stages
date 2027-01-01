package com.helianthus.core.bridge;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Matches FTB Teams short names against configured team ids. FTB Teams builds a short name as the display name
 * plus '#' and the first 8 hex digits of the team UUID, so "sun" is configured but "sun#1a2b3c4d" is reported.
 * A configured id may include the suffix to pin one specific team. Letter case only matters when two ids differ
 * in nothing else; a name that fits several of those without equalling one matches none.
 * Names are not unique in FTB Teams, so resolve() also looks at party ids.
 */
public final class TeamMatcher
{
    private static final int SHORT_ID = 8;
    private static final Pattern ID_SUFFIX = Pattern.compile("#[0-9a-fA-F]{8}$");

    private TeamMatcher()
    {
    }

    public enum Outcome
    {
        MATCHED, NO_PARTY, UNMAPPED, AMBIGUOUS_COLLISION, WRONG_HOUSE, UNKNOWN_HOUSE, CONFIG_INVALID, NO_PERMISSION
    }

    // id is the party UUID, or only its first 8 digits when nothing but the short name is known, or null without either
    public record Party(String id, String shortName)
    {
        public Party(String shortName)
        {
            this(idSuffix(shortName), shortName);
        }

        boolean hasPin(String pin)
        {
            if (id == null || pin == null)
                return false;
            return id.length() == SHORT_ID || pin.length() == SHORT_ID ? shortId(id).equals(shortId(pin)) : id.equalsIgnoreCase(pin);
        }
    }

    // match is only set when MATCHED. sameName lists every known party that shares the name, for the server log
    public record Resolution<T>(Outcome outcome, T match, Party party, List<Party> sameName)
    {
    }

    // The first 8 digits, in lower case
    public static String shortId(String id)
    {
        return id.substring(0, SHORT_ID).toLowerCase(Locale.ROOT);
    }

    // The 8 digits after the '#', or null
    public static String idSuffix(String shortName)
    {
        return baseName(shortName).equals(shortName) ? null : shortId(shortName.substring(shortName.length() - SHORT_ID));
    }

    /**
     * A candidate with a pin only matches the party with that id, whatever its name. The others match by name, unless
     * another party that is not pinned itself has the same name: then nobody can tell which one is real.
     */
    public static <T> Resolution<T> resolve(Collection<T> candidates, Function<T, String> teamId, Function<T, String> pin,
                                            Party party, Collection<Party> allParties)
    {
        if (party == null)
            return new Resolution<>(Outcome.NO_PARTY, null, null, List.of());
        for (T candidate : candidates)
            if (party.hasPin(pin.apply(candidate)))
                return new Resolution<>(Outcome.MATCHED, candidate, party, List.of());

        String name = baseName(party.shortName());
        List<Party> sameName = allParties.stream().filter(other -> baseName(other.shortName()).equalsIgnoreCase(name)).toList();
        Optional<T> match = findName(candidates.stream().filter(candidate -> pin.apply(candidate) == null).toList(), teamId, name);
        if (match.isEmpty())
            return new Resolution<>(Outcome.UNMAPPED, null, party, sameName);
        boolean collision = sameName.stream().anyMatch(other -> !other.equals(party)
                && candidates.stream().noneMatch(candidate -> other.hasPin(pin.apply(candidate))));
        return collision ? new Resolution<>(Outcome.AMBIGUOUS_COLLISION, null, party, sameName)
                : new Resolution<>(Outcome.MATCHED, match.get(), party, sameName);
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
