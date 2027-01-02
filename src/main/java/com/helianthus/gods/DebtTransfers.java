package com.helianthus.gods;

import com.helianthus.core.time.Clock;
import com.helianthus.gods.config.DebtLimit;
import com.helianthus.gods.config.God;
import com.helianthus.gods.rule.TransferBook;
import com.helianthus.gods.rule.TransferRules;
import com.helianthus.gods.state.DebtClock;
import com.helianthus.gods.state.GodsSavedData;
import com.helianthus.gods.state.PlayerGodState;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

// A player asks another one to take over debt, who has to agree. Every step is logged
public final class DebtTransfers
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private final GodsService service;
    private final Clock clock;

    public DebtTransfers(GodsService service, Clock clock)
    {
        this.service = service;
        this.clock = clock;
    }

    // For the god whose altar the player opened last. to is null when that player is not online
    public boolean offer(ServerPlayer from, @Nullable ServerPlayer to, int amount)
    {
        Optional<God> god = service.viewedGod(from);
        if (god.isEmpty())
            return GodsService.fail(from, "Ask for this at a Godly Altar");
        if (to == null || to.getUUID().equals(from.getUUID()))
            return GodsService.fail(from, "That player is not online");
        PlayerGodState state = state(from);
        Optional<String> refusal = TransferRules.refusal(service.config(), god.get(), state, state(to), amount, clock.nowEpochMs());
        TransferBook.Transfer transfer = new TransferBook.Transfer(service.newToken(), from.getUUID(), name(from), to.getUUID(), god.get().id(), amount,
                clock.nowEpochMs() + service.config().settings().transfer().expirySeconds() * 1000L);
        if (refusal.isEmpty() && !service.transfers().open(transfer))
            refusal = Optional.of("One of you already has an open request, wait until it ends");
        if (refusal.isPresent())
        {
            log("debt_transfer_rejected", transfer, "offer: " + refusal.get());
            return GodsService.fail(from, refusal.get());
        }
        log("debt_transfer_offered", transfer, "");

        int added = TransferRules.added(service.config().settings().transfer(), amount);
        DebtLimit limit = god.get().def().debtLimit();
        DebtClock due = state.debtClock(god.get().id());
        long hours = limit == null ? 0 : Math.max(0, ((due == null ? clock.nowEpochMs() : due.sinceEpochMs()) + limit.repaymentMs() - clock.nowEpochMs()) / 3_600_000L);
        to.sendSystemMessage(Component.literal(name(from) + " asks you to take over " + amount + " debt to " + god.get().def().name() + ". You would owe "
                + added + " more" + (limit == null ? ". " : ", due in " + hours + "h or less. ")).withStyle(ChatFormatting.GOLD)
                .append(GodsService.option("[Take it over]", ChatFormatting.GREEN, "/god absorb accept " + transfer.token())).append(" ")
                .append(GodsService.option("[Refuse]", ChatFormatting.RED, "/god absorb decline " + transfer.token())));
        from.sendSystemMessage(Component.literal("You asked " + name(to) + " to take over " + amount + " debt").withStyle(ChatFormatting.GRAY));
        service.refreshScreen(to);
        return true;
    }

    // online finds a player by id, or null
    public boolean answer(ServerPlayer to, String token, boolean accepted, Function<UUID, ServerPlayer> online)
    {
        Optional<TransferBook.Transfer> open = service.transfers().incoming(to.getUUID()).filter(transfer -> transfer.token().equals(token));
        if (open.isEmpty())
        {
            service.refreshScreen(to);
            return GodsService.fail(to, "That request is no longer open");
        }
        TransferBook.Transfer transfer = open.get();
        service.transfers().close(transfer);
        ServerPlayer from = online.apply(transfer.from());
        if (!accepted)
        {
            log("debt_transfer_declined", transfer, "");
            if (from != null)
                GodsService.fail(from, name(to) + " does not take over your debt");
            service.refreshScreen(to);
            return true;
        }

        // Everything may have changed since the request
        Optional<God> god = service.config().god(transfer.god());
        Optional<String> refusal = from == null ? Optional.of("That player is not online")
                : god.isEmpty() ? Optional.of("That god is gone")
                : TransferRules.refusal(service.config(), god.get(), state(from), state(to), transfer.amount(), clock.nowEpochMs());
        if (refusal.isPresent())
        {
            log("debt_transfer_rejected", transfer, "accept: " + refusal.get());
            service.refreshScreen(to);
            return GodsService.fail(to, refusal.get());
        }
        TransferRules.apply(service.config(), god.get(), state(from), state(to), transfer.amount(), clock.nowEpochMs());
        log("debt_transfer_accepted", transfer, "added=" + TransferRules.added(service.config().settings().transfer(), transfer.amount()));
        for (ServerPlayer player : new ServerPlayer[] {from, to})
        {
            player.sendSystemMessage(Component.literal(name(to) + " took over " + transfer.amount() + " debt of " + name(from) + " to "
                    + god.get().def().name()).withStyle(ChatFormatting.GOLD));
            service.debtChanged(player);
        }
        return true;
    }

    private static PlayerGodState state(ServerPlayer player)
    {
        return GodsSavedData.get(player.server).player(player.getUUID());
    }

    private static String name(ServerPlayer player)
    {
        return player.getGameProfile().getName();
    }

    private static void log(String event, TransferBook.Transfer transfer, String detail)
    {
        LOGGER.info("[helianthus/gods] event={} from={} to={} god={} amount={} detail={}",
                event, transfer.from(), transfer.to(), transfer.god(), transfer.amount(), detail);
    }
}
