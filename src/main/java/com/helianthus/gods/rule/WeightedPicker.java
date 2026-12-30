package com.helianthus.gods.rule;

import java.util.List;
import java.util.Optional;
import java.util.function.ToIntFunction;
import java.util.random.RandomGenerator;

public final class WeightedPicker
{
    private WeightedPicker()
    {
    }

    // Weights must be positive, which the config validator checks
    public static <T> Optional<T> pick(List<T> options, ToIntFunction<T> weight, RandomGenerator random)
    {
        if (options.isEmpty())
            return Optional.empty();
        long roll = random.nextLong(options.stream().mapToLong(weight::applyAsInt).sum());
        for (T option : options)
        {
            roll -= weight.applyAsInt(option);
            if (roll < 0)
                return Optional.of(option);
        }
        throw new IllegalStateException("roll exceeded the total weight");
    }
}
