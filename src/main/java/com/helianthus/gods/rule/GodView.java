package com.helianthus.gods.rule;

import com.helianthus.gods.config.DealDef;
import com.helianthus.gods.config.DebtLimit;
import com.helianthus.gods.config.Effect;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodsConfig;
import com.helianthus.gods.state.DebtClock;
import com.helianthus.gods.state.GlobalRequest;
import com.helianthus.gods.state.PlayerGodState;

import java.util.List;
import java.util.Optional;

/**
 * Everything the client is told about a god. Hidden costs, the deceptive flag and the health change of a pact are left
 * out on purpose, so a modified client cannot read them either. Times are durations, as the client clock may differ.
 */
public record GodView(String godName, String color, Notice notice, String detail, Optional<Offer> offer, List<Pact> pacts, List<Debt> debts,
                      Optional<Request> request, Optional<Tithe> tithe, Optional<GodHud.CurseLine> curse, Optional<Transfer> transfer, int transferMin)
{
    // detail is only set for REFUSED
    public enum Notice
    {
        NONE, OFFERED, NO_OFFER, LOCKED, ACCEPTED, DECLINED, REFUSED, OFFER_CLOSED
    }

    public record Offer(String token, String dealName, String pitch, String gainLine, String costLine,
                        String acceptLabel, String declineLabel, long millisLeft)
    {
        public static Offer of(OfferBook.Offer offer, String pitch, String acceptLabel, String declineLabel, long nowEpochMs)
        {
            Quote quote = offer.quote();
            return new Offer(offer.token(), quote.deal().name(), pitch, DealText.gainLine(quote), DealText.costLine(quote),
                    acceptLabel, declineLabel, Math.max(0, offer.expiresAtEpochMs() - nowEpochMs));
        }
    }

    public record Pact(String godName, String color, String dealName, long millisLeft)
    {
    }

    // cap is 0 for a god without a limit
    public record Debt(String godName, String color, int amount, int cap, long millisLeft)
    {
    }

    // What the god of this screen takes against debt, with what that is above the usual price, and how long until it takes some again
    public record Tithe(String cost, int debt, int surchargePercent, long millisLeft)
    {
    }

    // Another player asks this one to take over debt. millisDue is 0 for a god without a limit
    public record Transfer(String token, String fromName, String godName, String color, int amount, int added, long millisLeft, long millisDue)
    {
    }

    // The request to the whole server
    public record Request(String godName, String color, String name, String text, String tribute, String penalty, int given, int needed, long millisLeft)
    {
    }

    // A god or deal that a reload removed is shown by its id
    public static GodView of(String godId, Notice notice, String detail, Optional<Offer> offer, GodsConfig config, PlayerGodState state,
                             Optional<GlobalRequest> request, long nowEpochMs)
    {
        return of(godId, notice, detail, offer, config, state, request, Optional.empty(), nowEpochMs);
    }

    public static GodView of(String godId, Notice notice, String detail, Optional<Offer> offer, GodsConfig config, PlayerGodState state,
                             Optional<GlobalRequest> request, Optional<Transfer> transfer, long nowEpochMs)
    {
        List<Pact> pacts = state.activeDeals().stream()
                .map(active -> new Pact(name(config, active.god()), color(config, active.god()),
                        config.god(active.god()).stream().flatMap(god -> god.deals().stream())
                                .filter(deal -> deal.id().equals(active.deal())).map(DealDef::name).findFirst().orElse(active.deal()),
                        Math.max(0, active.expiresAtEpochMs() - nowEpochMs)))
                .toList();
        List<Debt> debts = config.gods().stream().map(god -> debt(god, state, nowEpochMs)).toList();
        return new GodView(name(config, godId), color(config, godId), notice, detail, offer, pacts, debts, request.map(active -> new Request(
                name(config, active.god()), color(config, active.god()), active.def().name(), active.def().text(),
                DealText.describe(new Effect(Effect.ITEM, active.def().amount(), active.def().item())), DealText.join(active.def().penalty()),
                active.given(), active.def().amount(), Math.max(0, active.deadlineEpochMs() - nowEpochMs))),
                config.god(godId).filter(god -> god.def().tithe() != null).map(god -> new Tithe(
                        DebtRules.cost(god.def().tithe(), DebtRules.titheAmount(god, state, nowEpochMs)), god.def().tithe().debt(),
                        DebtRules.surcharge(god, state, nowEpochMs), DebtRules.titheWait(god, state, config.settings(), nowEpochMs))),
                GodHud.CurseLine.of(state.curse()), transfer, config.settings().transfer().minAmount());
    }

    private static Debt debt(God god, PlayerGodState state, long nowEpochMs)
    {
        DebtLimit limit = god.def().debtLimit();
        DebtClock clock = state.debtClock(god.id());
        long due = limit == null ? 0 : (clock == null ? nowEpochMs : clock.sinceEpochMs()) + limit.repaymentMs();
        return new Debt(god.def().name(), god.def().color(), state.debt(god.id()), limit == null ? 0 : limit.cap(), Math.max(0, due - nowEpochMs));
    }

    private static String name(GodsConfig config, String godId)
    {
        return config.god(godId).map(God::def).map(def -> def.name()).orElse(godId);
    }

    private static String color(GodsConfig config, String godId)
    {
        return config.god(godId).map(God::def).map(def -> def.color()).orElse("white");
    }
}
