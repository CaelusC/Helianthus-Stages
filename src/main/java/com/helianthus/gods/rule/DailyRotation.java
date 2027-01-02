package com.helianthus.gods.rule;

import com.helianthus.gods.config.DealDef;
import com.helianthus.gods.config.GodsSettings;
import com.helianthus.gods.state.DailyPool;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

// Draws the deals a god offers until the next reset. Resets are fixed points in time, by default midnight UTC
public final class DailyRotation
{
    private DailyRotation()
    {
    }

    // The last reset. The affixes of the debt tiers and the tithe limit use the same ones as the deals
    public static long start(GodsSettings settings, long nowEpochMs)
    {
        long length = settings.rotationHours() * 3_600_000L;
        long offset = settings.rotationOffsetMinutes() * 60_000L;
        return Math.floorDiv(nowEpochMs - offset, length) * length + offset;
    }

    public static long end(GodsSettings settings, long nowEpochMs)
    {
        return start(settings, nowEpochMs) + settings.rotationHours() * 3_600_000L;
    }

    public static DailyPool roll(List<DealDef> deals, GodsSettings settings, long nowEpochMs, RandomGenerator random)
    {
        long from = start(settings, nowEpochMs);
        List<DealDef> left = new ArrayList<>(deals);
        List<String> drawn = new ArrayList<>();
        while (!left.isEmpty() && drawn.size() < settings.dealsPerDay())
        {
            DealDef deal = WeightedPicker.pick(left, DealDef::weight, random).orElseThrow();
            left.remove(deal);
            drawn.add(deal.id());
        }
        return new DailyPool(from, end(settings, nowEpochMs), List.copyOf(drawn));
    }
}
