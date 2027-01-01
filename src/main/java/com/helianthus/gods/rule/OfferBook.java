package com.helianthus.gods.rule;

import com.helianthus.core.time.Clock;
import com.helianthus.gods.config.God;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// The open offer of each player, at most one. Not saved; after a restart the god simply has to be asked again.
public final class OfferBook
{
    // A quiet offer came from an altar and is only shown on the screen
    public record Offer(String token, God god, Quote quote, long expiresAtEpochMs, boolean quiet)
    {
    }

    private final Clock clock;
    private final Map<UUID, Offer> offers = new HashMap<>();

    public OfferBook(Clock clock)
    {
        this.clock = clock;
    }

    // Replaces the previous offer, whose token stops working
    public Offer open(UUID player, String token, God god, Quote quote, long expiresAtEpochMs, boolean quiet)
    {
        Offer offer = new Offer(token, god, quote, expiresAtEpochMs, quiet);
        offers.put(player, offer);
        return offer;
    }

    public Optional<Offer> current(UUID player)
    {
        Offer offer = offers.get(player);
        if (offer != null && offer.expiresAtEpochMs() <= clock.nowEpochMs())
        {
            offers.remove(player);
            return Optional.empty();
        }
        return Optional.ofNullable(offer);
    }

    public Optional<Offer> find(UUID player, String token)
    {
        return current(player).filter(offer -> offer.token().equals(token));
    }

    public void close(UUID player)
    {
        offers.remove(player);
    }

    public void clear()
    {
        offers.clear();
    }
}
