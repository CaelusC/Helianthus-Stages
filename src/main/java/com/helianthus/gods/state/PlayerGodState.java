package com.helianthus.gods.state;

import com.helianthus.gods.config.Affix;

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
    private final List<TimedEffect> timedEffects = new ArrayList<>();
    private final Map<String, DebtClock> debtClocks = new TreeMap<>();
    private int permanentHealth;
    private String house = "";
    private long lastSeenEpochMs;
    private long firstSeenEpochMs;
    private String name = "";
    private Curse curse = Curse.NONE;
    private final Map<Integer, AffixRoll> rolls = new TreeMap<>();
    private long interestDay;
    private final Map<String, TitheRecord> tithes = new TreeMap<>();
    private final List<AbsorbedDebt> absorbed = new ArrayList<>();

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
        timedEffects.removeIf(effect -> effect.expiresAtEpochMs() <= nowEpochMs);
        absorbed.removeIf(debt -> debt.lockedUntilEpochMs() <= nowEpochMs);
        return expired;
    }

    public List<TimedEffect> timedEffects()
    {
        return Collections.unmodifiableList(timedEffects);
    }

    // Like in vanilla, the same effect twice does not add up: the longer one counts
    public void addTimedEffect(TimedEffect added)
    {
        if (timedEffects.stream().anyMatch(effect -> sameEffect(effect, added) && effect.expiresAtEpochMs() >= added.expiresAtEpochMs()))
            return;
        timedEffects.removeIf(effect -> sameEffect(effect, added));
        timedEffects.add(added);
    }

    private static boolean sameEffect(TimedEffect one, TimedEffect other)
    {
        return one.effect().equals(other.effect()) && one.level() == other.level();
    }

    public Map<String, DebtClock> debtClocks()
    {
        return Collections.unmodifiableMap(debtClocks);
    }

    // Null without a debt, or before the first check
    public DebtClock debtClock(String god)
    {
        return debtClocks.get(god);
    }

    public void setDebtClock(String god, DebtClock clock)
    {
        if (clock == null)
            debtClocks.remove(god);
        else
            debtClocks.put(god, clock);
    }

    // The house the player was last seen in, empty for none. Also known while they are offline
    public String house()
    {
        return house;
    }

    public void setHouse(String house)
    {
        this.house = house;
    }

    public long lastSeenEpochMs()
    {
        return lastSeenEpochMs;
    }

    public void setLastSeen(long epochMs)
    {
        lastSeenEpochMs = epochMs;
        // Worlds from before this was saved only know the last time
        if (firstSeenEpochMs == 0)
            firstSeenEpochMs = epochMs;
    }

    public long firstSeenEpochMs()
    {
        return firstSeenEpochMs;
    }

    public void setFirstSeen(long epochMs)
    {
        firstSeenEpochMs = epochMs;
    }

    // Empty until the player was online
    public String name()
    {
        return name;
    }

    public void setName(String name)
    {
        this.name = name;
    }

    public Curse curse()
    {
        return curse;
    }

    public void setCurse(Curse curse)
    {
        this.curse = curse;
    }

    // The draws per tier, also of tiers the player has left
    public Map<Integer, AffixRoll> rolls()
    {
        return Collections.unmodifiableMap(rolls);
    }

    // Null before the first draw
    public AffixRoll roll(int tier)
    {
        return rolls.get(tier);
    }

    public void setRoll(int tier, AffixRoll roll)
    {
        rolls.put(tier, roll);
    }

    // The start of the last day that is done with the interest of the worst tier
    public long interestDay()
    {
        return interestDay;
    }

    public void setInterestDay(long dayEpochMs)
    {
        interestDay = dayEpochMs;
    }

    public Map<String, TitheRecord> tithes()
    {
        return Collections.unmodifiableMap(tithes);
    }

    // Null before the first tithe
    public TitheRecord tithe(String god)
    {
        return tithes.get(god);
    }

    public void setTithe(String god, TitheRecord tithe)
    {
        tithes.put(god, tithe);
    }

    public List<AbsorbedDebt> absorbed()
    {
        return Collections.unmodifiableList(absorbed);
    }

    public void addAbsorbed(AbsorbedDebt debt)
    {
        absorbed.add(debt);
    }

    // The debt that the player took over and cannot pass on yet
    public int lockedDebt(String god, long nowEpochMs)
    {
        return absorbed.stream().filter(debt -> debt.god().equals(god) && debt.lockedUntilEpochMs() > nowEpochMs).mapToInt(AbsorbedDebt::amount).sum();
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
        int total = permanentHealth + activeDeals.stream().mapToInt(ActiveDeal::healthDelta).sum() - curse.amount(Affix.MAX_HEALTH);
        return Math.max(MIN_HEALTH_DELTA, Math.min(MAX_HEALTH_DELTA, total));
    }
}
