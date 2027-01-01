package com.helianthus.gods.state;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

// Everything the gods remember about one player. Free of Minecraft types; GodsSavedData stores it.
public final class PlayerGodState
{
    // Keeps at least one heart and at most doubles the vanilla 20
    public static final int MIN_HEALTH_DELTA = -18;
    public static final int MAX_HEALTH_DELTA = 20;

    private final Map<String, Integer> debts = new TreeMap<>();
    private final Set<String> flags = new TreeSet<>();
    private final Map<String, Long> cooldowns = new TreeMap<>();
    private final List<ActiveDeal> activeDeals = new ArrayList<>();
    private final Set<String> claimed = new TreeSet<>();
    private final List<PendingPenalty> penalties = new ArrayList<>();
    private int permanentHealth;

    public int debt(String god)
    {
        return debts.getOrDefault(god, 0);
    }

    public Map<String, Integer> debts()
    {
        return Collections.unmodifiableMap(debts);
    }

    // Debt never drops below 0
    public void addDebt(String god, int amount)
    {
        int total = (int) Math.max(0, Math.min(Integer.MAX_VALUE, (long) debt(god) + amount));
        if (total == 0)
            debts.remove(god);
        else
            debts.put(god, total);
    }

    public Set<String> flags()
    {
        return Collections.unmodifiableSet(flags);
    }

    public void setFlag(String flag)
    {
        flags.add(flag);
    }

    public Map<String, Long> cooldowns()
    {
        return Collections.unmodifiableMap(cooldowns);
    }

    public boolean onCooldown(String key, long nowEpochMs)
    {
        return cooldowns.getOrDefault(key, 0L) > nowEpochMs;
    }

    public void startCooldown(String key, long nowEpochMs, int seconds)
    {
        cooldowns.values().removeIf(until -> until <= nowEpochMs);
        if (seconds > 0)
            setCooldown(key, nowEpochMs + seconds * 1000L);
    }

    public void setCooldown(String key, long untilEpochMs)
    {
        cooldowns.put(key, untilEpochMs);
    }

    // Every deal the player ever accepted, as god/deal
    public Set<String> claimed()
    {
        return Collections.unmodifiableSet(claimed);
    }

    public boolean hasClaimed(String god, String deal)
    {
        return claimed.contains(god + "/" + deal);
    }

    public void claim(String god, String deal)
    {
        claimed.add(god + "/" + deal);
    }

    void restoreClaim(String key)
    {
        claimed.add(key);
    }

    public List<PendingPenalty> penalties()
    {
        return Collections.unmodifiableList(penalties);
    }

    public void addPenalty(PendingPenalty penalty)
    {
        penalties.add(penalty);
    }

    public List<PendingPenalty> takePenalties()
    {
        List<PendingPenalty> taken = List.copyOf(penalties);
        penalties.clear();
        return taken;
    }

    public List<ActiveDeal> activeDeals()
    {
        return Collections.unmodifiableList(activeDeals);
    }

    public boolean isActive(String god, String deal)
    {
        return activeDeals.stream().anyMatch(active -> active.god().equals(god) && active.deal().equals(deal));
    }

    public void addActive(ActiveDeal deal)
    {
        activeDeals.add(deal);
    }

    // Removes and returns the deals that have run out
    public List<ActiveDeal> expire(long nowEpochMs)
    {
        List<ActiveDeal> expired = activeDeals.stream().filter(deal -> deal.expiresAtEpochMs() <= nowEpochMs).toList();
        activeDeals.removeAll(expired);
        return expired;
    }

    public int permanentHealth()
    {
        return permanentHealth;
    }

    public void addPermanentHealth(int amount)
    {
        permanentHealth += amount;
    }

    // The max health change to apply right now, in half hearts
    public int healthDelta()
    {
        int total = permanentHealth + activeDeals.stream().mapToInt(ActiveDeal::healthDelta).sum();
        return Math.max(MIN_HEALTH_DELTA, Math.min(MAX_HEALTH_DELTA, total));
    }
}
