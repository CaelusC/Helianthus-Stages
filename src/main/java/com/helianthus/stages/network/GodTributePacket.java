package com.helianthus.stages.network;

import com.helianthus.gods.GlobalRequests;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * The player hands in tribute for the global request. Has no fields; the server knows the request and counts the items.
 */
public record GodTributePacket()
{
    public void encode(FriendlyByteBuf buf)
    {
    }

    public static GodTributePacket decode(FriendlyByteBuf buf)
    {
        return new GodTributePacket();
    }

    public void handle(Supplier<NetworkEvent.Context> ctx, GlobalRequests requests)
    {
        ServerPlayer player = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (player != null && player.isAlive())
                requests.contribute(player);
        });
        ctx.get().setPacketHandled(true);
    }
}
