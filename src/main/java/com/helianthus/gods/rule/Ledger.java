package com.helianthus.gods.rule;

import com.helianthus.gods.config.GodsConfig;
import com.helianthus.gods.config.HouseDef;
import com.helianthus.gods.state.PlayerGodState;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

// What the whole server owes, for the Ledger Plaque and /god stats. Players count for the house they were last seen in
public record Ledger(List<House> houses, List<Debtor> debtors, List<Creditor> gods, boolean forsaken)
{
    private static final int DEBTORS = 3;

    // The last entry has an empty name, for players without a house
    public record House(String name, long debt, int members, long tributes)
    {
        public double average()
        {
            return members == 0 ? 0 : (double) debt / members;
        }
    }

    public record Debtor(String name, long debt, int tier, String tierName)
    {
    }

    public record Creditor(String name, String color, long debt, int debtors)
    {
    }

    public static Ledger of(GodsConfig config, Map<UUID, PlayerGodState> players, Map<String, Long> tributes, BiFunction<UUID, PlayerGodState, String> names)
    {
        Collection<PlayerGodState> states = players.values();
        List<House> houses = new ArrayList<>();
        for (HouseDef house : config.houses())
            houses.add(house(config, states, tributes, house.id(), house.name()));
        houses.add(house(config, states, tributes, "", ""));

        List<Debtor> debtors = players.entrySet().stream().filter(entry -> DebtTiers.total(config, entry.getValue()) > 0)
                .map(entry -> {
                    long debt = DebtTiers.total(config, entry.getValue());
                    int tier = DebtTiers.tier(config, debt);
                    return new Debtor(names.apply(entry.getKey(), entry.getValue()), debt, tier, tier == 0 ? "" : config.tiers().get(tier - 1).name());
                })
                .sorted(Comparator.comparingLong(Debtor::debt).reversed().thenComparing(Debtor::name)).toList();
        boolean forsaken = debtors.stream().anyMatch(debtor -> debtor.tier() > 0 && config.tiers().get(debtor.tier() - 1).forsaken());

        List<Creditor> gods = config.gods().stream().map(god -> new Creditor(god.def().name(), god.def().color(),
                states.stream().mapToLong(state -> state.debt(god.id())).sum(),
                (int) states.stream().filter(state -> state.debt(god.id()) > 0).count())).toList();
        return new Ledger(List.copyOf(houses), debtors.stream().limit(DEBTORS).toList(), gods, forsaken);
    }

    private static House house(GodsConfig config, Collection<PlayerGodState> states, Map<String, Long> tributes, String id, String name)
    {
        List<PlayerGodState> members = states.stream().filter(state -> state.house().equals(id))
                .filter(state -> state.lastSeenEpochMs() > 0 || !state.debts().isEmpty()).toList();
        return new House(name, members.stream().mapToLong(state -> DebtTiers.total(config, state)).sum(), members.size(), tributes.getOrDefault(id, 0L));
    }
}
