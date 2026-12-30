package com.helianthus.gods.config;

public record LineDef(String on, String text, int weight, Condition when)
{
    public static final String GREET = "greet";
    public static final String NO_OFFER = "no_offer";
    public static final String ACCEPT = "accept";
    public static final String DECLINE = "decline";

    public LineDef
    {
        when = when == null ? Condition.ALWAYS : when;
    }
}
