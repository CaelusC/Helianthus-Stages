package com.helianthus.stages.client;

import com.helianthus.core.time.Clock;
import com.helianthus.gods.rule.GodView;

import java.util.Optional;

/**
 * What the god screen knows, free of Minecraft types: the last view, its countdowns and whether an answer is on its way.
 */
public final class GodScreenState
{
    private final Clock clock;
    private GodView view;
    private long receivedAtEpochMs;
    private boolean answered;

    public GodScreenState(Clock clock, GodView view)
    {
        this.clock = clock;
        update(view);
    }

    public void update(GodView newView)
    {
        view = newView;
        receivedAtEpochMs = clock.nowEpochMs();
        answered = false;
    }

    public GodView view()
    {
        return view;
    }

    // Rounded up, so 0 means it is over
    public long secondsLeft(long millisLeft)
    {
        return Math.max(0, (millisLeft - (clock.nowEpochMs() - receivedAtEpochMs) + 999) / 1000);
    }

    public boolean canAnswer()
    {
        return !answered && view.offer().filter(offer -> secondsLeft(offer.millisLeft()) > 0).isPresent();
    }

    // The token to send, once per view, so a double click sends one answer
    public Optional<String> answer()
    {
        if (!canAnswer())
            return Optional.empty();
        answered = true;
        return view.offer().map(GodView.Offer::token);
    }
}
