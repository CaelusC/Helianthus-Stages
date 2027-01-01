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

    public static DailyPool roll(List<DealDef> deals, GodsSettings settings, long nowEpochMs, RandomGenerator random)
    {
        long length = settings.rotationHours() * 3_600_000L;
        long offset = settings.rotationOffsetMinutes() * 60_000L;
        long from = Math.floorDiv(nowEpochMs - offset, length) * length + offset;
        List<DealDef> left = new ArrayList<>(deals);
        List<String> drawn = new ArrayList<>();
        while (!left.isEmpty() && drawn.size() < settings.dealsPerDay())
        {
            DealDef deal = WeightedPicker.pick(left, DealDef::weight, random).orElseThrow();
            left.remove(deal);
            drawn.add(deal.id());
        }
        return new DailyPool(from, from + length, List.copyOf(drawn));
    }
}
