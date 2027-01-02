package com.helianthus.gods.config;

import com.google.gson.annotations.SerializedName;

// Missing values get a default, so an incomplete or older file keeps working and does not open the command to everyone
public record GodsSettings(@SerializedName("require_altar_for_gods") Boolean requireAltarForGods,
                           @SerializedName("deals_per_day") Integer dealsPerDay,
                           @SerializedName("rotation_hours") Integer rotationHours,
                           @SerializedName("rotation_offset_minutes") Integer rotationOffsetMinutes,
                           @SerializedName("global_request_chance_per_hour") Double globalChancePerHour,
                           @SerializedName("global_request_cooldown_days") Integer globalCooldownDays,
                           @SerializedName("global_request_deadline_hours") Integer globalDeadlineHours,
                           @SerializedName("global_request_boss_bar_hours") Integer globalBossBarHours,
                           @SerializedName("global_request_stalled_days") Integer globalStalledDays,
                           @SerializedName("global_request_active_days") Integer globalActiveDays,
                           @SerializedName("debt_transfer") TransferSettings transfer)
{
    public static final GodsSettings DEFAULT = new GodsSettings(null, null, null, null, null, null, null, null, null, null, null);

    public GodsSettings
    {
        requireAltarForGods = requireAltarForGods == null || requireAltarForGods;
        dealsPerDay = dealsPerDay == null ? 3 : dealsPerDay;
        rotationHours = rotationHours == null ? 24 : rotationHours;
        rotationOffsetMinutes = rotationOffsetMinutes == null ? 0 : rotationOffsetMinutes;
        globalChancePerHour = globalChancePerHour == null ? 0.02 : globalChancePerHour;
        globalCooldownDays = globalCooldownDays == null ? 7 : globalCooldownDays;
        globalDeadlineHours = globalDeadlineHours == null ? 12 : globalDeadlineHours;
        globalBossBarHours = globalBossBarHours == null ? 4 : globalBossBarHours;
        globalStalledDays = globalStalledDays == null ? 7 : globalStalledDays;
        globalActiveDays = globalActiveDays == null ? 7 : globalActiveDays;
        transfer = transfer == null ? new TransferSettings(null, null, null, null, null) : transfer;
    }
}
