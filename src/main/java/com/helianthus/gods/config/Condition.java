package com.helianthus.gods.config;

// Every field is optional; an absent one always matches. Debt is the debt owed to the god that owns the entry.
// stage and notStage name a stage of the server.
public record Condition(String house, Integer minDebt, Integer maxDebt, String flag, String notFlag, String stage, String notStage)
{
    public static final String HOME = "home";
    public static final String OFF = "off";
    public static final Condition ALWAYS = new Condition(null, null, null, null, null, null, null);
}
