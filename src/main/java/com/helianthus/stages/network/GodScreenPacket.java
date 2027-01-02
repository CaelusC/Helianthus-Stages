package com.helianthus.stages.network;

import com.helianthus.gods.rule.GodView;
import com.helianthus.stages.client.GodScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Opens the god screen, or with {@code open} false updates it if it is still open.
 */
public record GodScreenPacket(GodView view, boolean open)
{
    public void encode(FriendlyByteBuf buf)
    {
        buf.writeBoolean(open);
        buf.writeUtf(view.godName());
        buf.writeUtf(view.color());
        buf.writeEnum(view.notice());
        buf.writeUtf(view.detail());
        buf.writeOptional(view.offer(), (out, offer) -> {
            out.writeUtf(offer.token());
            out.writeUtf(offer.dealName());
            out.writeUtf(offer.pitch());
            out.writeUtf(offer.gainLine());
            out.writeUtf(offer.costLine());
            out.writeUtf(offer.acceptLabel());
            out.writeUtf(offer.declineLabel());
            out.writeVarLong(offer.millisLeft());
        });
        buf.writeCollection(view.pacts(), (out, pact) -> {
            out.writeUtf(pact.godName());
            out.writeUtf(pact.color());
            out.writeUtf(pact.dealName());
            out.writeVarLong(pact.millisLeft());
        });
        buf.writeCollection(view.debts(), (out, debt) -> {
            out.writeUtf(debt.godName());
            out.writeUtf(debt.color());
            out.writeVarInt(debt.amount());
            out.writeVarInt(debt.cap());
            out.writeVarLong(debt.millisLeft());
        });
        buf.writeOptional(view.request(), (out, request) -> {
            out.writeUtf(request.godName());
            out.writeUtf(request.color());
            out.writeUtf(request.name());
            out.writeUtf(request.text());
            out.writeUtf(request.tribute());
            out.writeUtf(request.penalty());
            out.writeVarInt(request.given());
            out.writeVarInt(request.needed());
            out.writeVarLong(request.millisLeft());
        });
        buf.writeOptional(view.tithe(), (out, tithe) -> {
            out.writeUtf(tithe.cost());
            out.writeVarInt(tithe.debt());
            out.writeVarInt(tithe.surchargePercent());
            out.writeVarLong(tithe.millisLeft());
        });
        buf.writeOptional(view.curse(), GodHudPacket::writeCurse);
        buf.writeOptional(view.transfer(), (out, transfer) -> {
            out.writeUtf(transfer.token());
            out.writeUtf(transfer.fromName());
            out.writeUtf(transfer.godName());
            out.writeUtf(transfer.color());
            out.writeVarInt(transfer.amount());
            out.writeVarInt(transfer.added());
            out.writeVarLong(transfer.millisLeft());
            out.writeVarLong(transfer.millisDue());
        });
        buf.writeVarInt(view.transferMin());
    }

    public static GodScreenPacket decode(FriendlyByteBuf buf)
    {
        boolean open = buf.readBoolean();
        return new GodScreenPacket(new GodView(buf.readUtf(), buf.readUtf(), buf.readEnum(GodView.Notice.class), buf.readUtf(),
                buf.readOptional(in -> new GodView.Offer(in.readUtf(), in.readUtf(), in.readUtf(), in.readUtf(), in.readUtf(),
                        in.readUtf(), in.readUtf(), in.readVarLong())),
                buf.readList(in -> new GodView.Pact(in.readUtf(), in.readUtf(), in.readUtf(), in.readVarLong())),
                buf.readList(in -> new GodView.Debt(in.readUtf(), in.readUtf(), in.readVarInt(), in.readVarInt(), in.readVarLong())),
                buf.readOptional(in -> new GodView.Request(in.readUtf(), in.readUtf(), in.readUtf(), in.readUtf(), in.readUtf(),
                        in.readUtf(), in.readVarInt(), in.readVarInt(), in.readVarLong())),
                buf.readOptional(in -> new GodView.Tithe(in.readUtf(), in.readVarInt(), in.readVarInt(), in.readVarLong())),
                buf.readOptional(GodHudPacket::readCurse),
                buf.readOptional(in -> new GodView.Transfer(in.readUtf(), in.readUtf(), in.readUtf(), in.readUtf(), in.readVarInt(), in.readVarInt(),
                        in.readVarLong(), in.readVarLong())), buf.readVarInt()), open);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx)
    {
        // The nested lambda keeps the screen class off dedicated servers
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> GodScreen.receive(view, open)));
        ctx.get().setPacketHandled(true);
    }
}
