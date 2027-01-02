package com.helianthus.stages.network;

import com.helianthus.gods.GodsService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * The player pays a tithe against their debt. Has no fields; the server knows the god and the price.
 */
public record GodTithePacket()
{
    public void encode(FriendlyByteBuf buf)
    {
    }

    public static GodTithePacket decode(FriendlyByteBuf buf)
    {
        return new GodTithePacket();
    }

    public void handle(Supplier<NetworkEvent.Context> ctx, GodsService service)
    {
        ServerPlayer player = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (player != null && player.isAlive())
                service.tithe(player);
        });
        ctx.get().setPacketHandled(true);
    }
}
