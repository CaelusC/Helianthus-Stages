package com.helianthus.gods.config;

import com.google.gson.annotations.SerializedName;

// A missing value means true, so an incomplete file does not open the command to everyone
public record GodsSettings(@SerializedName("require_altar_for_gods") Boolean requireAltarForGods)
{
    public GodsSettings
    {
        requireAltarForGods = requireAltarForGods == null || requireAltarForGods;
    }
}
