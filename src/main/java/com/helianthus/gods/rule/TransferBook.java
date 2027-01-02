package com.helianthus.gods.rule;

import com.helianthus.core.time.Clock;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

// The open requests to take over debt. Not saved, a restart drops them. A player can have one on each side
public final class TransferBook
{
    public record Transfer(String token, UUID from, String fromName, UUID to, String god, int amount, long expiresAtEpochMs)
    {
    }

    private final Clock clock;
    private final List<Transfer> open = new ArrayList<>();

    public TransferBook(Clock clock)
    {
        this.clock = clock;
    }

    // False when one of the two already has an open request
    public boolean open(Transfer transfer)
    {
        if (find(other -> other.from().equals(transfer.from()) || other.to().equals(transfer.to())).isPresent())
            return false;
        open.add(transfer);
        return true;
    }

    public Optional<Transfer> incoming(UUID to)
    {
        return find(transfer -> transfer.to().equals(to));
    }

    public void close(Transfer transfer)
    {
        open.remove(transfer);
    }

    public void forget(UUID player)
    {
        open.removeIf(transfer -> transfer.from().equals(player) || transfer.to().equals(player));
    }

    public void clear()
    {
        open.clear();
    }

    private Optional<Transfer> find(Predicate<Transfer> filter)
    {
        open.removeIf(transfer -> transfer.expiresAtEpochMs() <= clock.nowEpochMs());
        return open.stream().filter(filter).findFirst();
    }
}
