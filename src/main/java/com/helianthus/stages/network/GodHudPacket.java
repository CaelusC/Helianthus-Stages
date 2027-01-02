package com.helianthus.stages.network;

import com.helianthus.gods.rule.GodHud;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * The debt and request line of the HUD. Times are durations, as the client clock may differ.
 */
public record GodHudPacket(GodHud hud)
{
    public void encode(FriendlyByteBuf buf)
    {
        buf.writeVarInt(hud.debt());
        buf.writeOptional(hud.warning(), (out, warning) -> {
            out.writeUtf(warning.godName());
            out.writeUtf(warning.color());
            out.writeVarInt(warning.amount());
            out.writeVarInt(warning.cap());
            out.writeVarLong(warning.at());
            out.writeBoolean(warning.overdue());
        });
        buf.writeOptional(hud.request(), (out, request) -> {
            out.writeUtf(request.godName());
            out.writeUtf(request.color());
            out.writeVarLong(request.at());
        });
    }

    public static GodHudPacket decode(FriendlyByteBuf buf)
    {
        return new GodHudPacket(new GodHud(buf.readVarInt(),
                buf.readOptional(in -> new GodHud.Warning(in.readUtf(), in.readUtf(), in.readVarInt(), in.readVarInt(), in.readVarLong(), in.readBoolean())),
                buf.readOptional(in -> new GodHud.Timer(in.readUtf(), in.readUtf(), in.readVarLong()))));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx)
    {
        ctx.get().enqueueWork(() -> ClientSyncCache.setGodHud(hud));
        ctx.get().setPacketHandled(true);
    }
}
