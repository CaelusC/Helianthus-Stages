package com.helianthus.gods.config;

import com.google.gson.annotations.SerializedName;

// The rules for taking over the debt of another player. Missing values get a default
public record TransferSettings(@SerializedName("discount_percent") Integer discountPercent,
                               @SerializedName("min_amount") Integer minAmount,
                               @SerializedName("lock_hours") Integer lockHours,
                               @SerializedName("min_hours_since_join") Integer minHoursSinceJoin,
                               @SerializedName("expiry_seconds") Integer expirySeconds)
{
    public TransferSettings
    {
        discountPercent = discountPercent == null ? 10 : discountPercent;
        minAmount = minAmount == null ? 10 : minAmount;
        lockHours = lockHours == null ? 48 : lockHours;
        minHoursSinceJoin = minHoursSinceJoin == null ? 24 : minHoursSinceJoin;
        expirySeconds = expirySeconds == null ? 60 : expirySeconds;
    }
}
