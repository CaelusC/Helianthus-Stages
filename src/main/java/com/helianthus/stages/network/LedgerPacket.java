package com.helianthus.stages.network;

import com.helianthus.gods.rule.Ledger;
import com.helianthus.stages.client.LedgerPlaqueScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Opens the screen of a Ledger Plaque.
 */
public record LedgerPacket(Ledger ledger)
{
    public void encode(FriendlyByteBuf buf)
    {
        buf.writeCollection(ledger.houses(), (out, house) -> {
            out.writeUtf(house.name());
            out.writeVarLong(house.debt());
            out.writeVarInt(house.members());
            out.writeVarLong(house.tributes());
        });
        buf.writeCollection(ledger.debtors(), (out, debtor) -> {
            out.writeUtf(debtor.name());
            out.writeVarLong(debtor.debt());
            out.writeVarInt(debtor.tier());
            out.writeUtf(debtor.tierName());
        });
        buf.writeCollection(ledger.gods(), (out, god) -> {
            out.writeUtf(god.name());
            out.writeUtf(god.color());
            out.writeVarLong(god.debt());
            out.writeVarInt(god.debtors());
        });
        buf.writeBoolean(ledger.forsaken());
    }

    public static LedgerPacket decode(FriendlyByteBuf buf)
    {
        return new LedgerPacket(new Ledger(
                buf.readList(in -> new Ledger.House(in.readUtf(), in.readVarLong(), in.readVarInt(), in.readVarLong())),
                buf.readList(in -> new Ledger.Debtor(in.readUtf(), in.readVarLong(), in.readVarInt(), in.readUtf())),
                buf.readList(in -> new Ledger.Creditor(in.readUtf(), in.readUtf(), in.readVarLong(), in.readVarInt())), buf.readBoolean()));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx)
    {
        // The nested lambda keeps the screen class off dedicated servers
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LedgerPlaqueScreen.open(ledger)));
        ctx.get().setPacketHandled(true);
    }
}
