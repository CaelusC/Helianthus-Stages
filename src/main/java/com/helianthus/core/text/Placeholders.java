package com.helianthus.core.text;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Fills {key} tokens in configurable text. Inserted values are never expanded again.
public final class Placeholders
{
    public static final String PLAYER = "player";
    public static final String HOUSE = "house";
    public static final String GOD = "god";
    public static final String DEBT_TOTAL = "debt_total";
    public static final String DEAL = "deal";
    public static final String STAGE = "stage";
    public static final String DISPLAY_NAME = "displayName";

    private static final Pattern TOKEN = Pattern.compile("\\{([A-Za-z0-9_]+)}");

    private Placeholders()
    {
    }

    // Tokens without a value stay in the text as written, so a typo in a config is visible instead of fatal
    public static String format(String template, Map<String, ?> values)
    {
        return format(template, values, null);
    }

    // Tokens without a value become the fallback; a null fallback leaves them as written
    public static String format(String template, Map<String, ?> values, String fallback)
    {
        if (template == null)
            return "";
        return TOKEN.matcher(template).replaceAll(match -> {
            Object value = values.get(match.group(1));
            String text = value != null ? value.toString() : fallback != null ? fallback : match.group();
            return Matcher.quoteReplacement(text);
        });
    }
}
