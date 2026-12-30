package com.helianthus.gods.config;

// Something a god says when the trigger happens to a player, optionally followed by a deal
public record EventDef(String id, String on, String text, String display, double chance, int cooldownSeconds, boolean offer, Condition when)
{
    public static final String LOGIN = "login";
    public static final String RESPAWN = "respawn";
    public static final String DEAL_EXPIRED = "deal_expired";

    public static final String CHAT = "chat";
    public static final String TITLE = "title";

    public EventDef
    {
        when = when == null ? Condition.ALWAYS : when;
    }
}
