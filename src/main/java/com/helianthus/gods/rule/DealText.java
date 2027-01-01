package com.helianthus.gods.rule;

import com.helianthus.gods.config.Effect;

import java.util.List;
import java.util.stream.Collectors;

// Plain text for a quote
public final class DealText
{
    private DealText()
    {
    }

    public static String gainLine(Quote quote)
    {
        String gains = quote.gain().stream()
                .map(gain -> gain.type().equals(Effect.DEBT) ? gain.amount() + " less debt" : describe(gain))
                .collect(Collectors.joining(", "));
        int seconds = quote.deal().durationSeconds();
        return "You get: " + gains + (seconds > 0 ? " (lasts " + (seconds + 59) / 60 + " min)" : "");
    }

    // Lists only the costs the god admits to
    public static String costLine(Quote quote)
    {
        return "Cost: " + (quote.cost().isEmpty() ? "nothing" : join(quote.cost()));
    }

    // Everything, for operators
    public static String debugLine(Quote quote)
    {
        return gainLine(quote) + "; " + costLine(quote) + "; Hidden: " + (quote.hiddenCost().isEmpty() ? "nothing" : join(quote.hiddenCost()));
    }

    public static String describe(Effect effect)
    {
        int amount = effect.amount();
        return switch (effect.type())
        {
            case Effect.LEVELS -> amount + (amount == 1 ? " level" : " levels");
            case Effect.ITEM -> amount + "x " + effect.item().substring(effect.item().indexOf(':') + 1).replace('_', ' ');
            case Effect.MAX_HEALTH -> amount / 2 + (amount % 2 == 0 ? "" : ".5") + (amount == 2 ? " max heart" : " max hearts");
            case Effect.FOOD -> amount + " food";
            case Effect.EFFECT -> effect.effect().substring(effect.effect().indexOf(':') + 1).replace('_', ' ') + (amount == 1 ? "" : " " + amount)
                    + " for " + (effect.seconds() + 59) / 60 + " min";
            default -> amount + " " + effect.type();
        };
    }

    public static String join(List<Effect> effects)
    {
        return effects.stream().map(DealText::describe).collect(Collectors.joining(", "));
    }
}
