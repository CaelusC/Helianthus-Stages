package com.helianthus.stages.network;

import com.helianthus.gods.GodsService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * The player's answer to an offer. Only names the offer; the server looks up and checks everything else.
 */
public record GodAnswerPacket(String token, boolean accept)
{
    private static final int MAX_TOKEN_LENGTH = 32;

    public void encode(FriendlyByteBuf buf)
    {
        buf.writeUtf(token, MAX_TOKEN_LENGTH);
        buf.writeBoolean(accept);
    }

    public static GodAnswerPacket decode(FriendlyByteBuf buf)
    {
        return new GodAnswerPacket(buf.readUtf(MAX_TOKEN_LENGTH), buf.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx, GodsService gods)
    {
        ServerPlayer player = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            // Items given to a dead player would be lost
            if (player == null || !player.isAlive())
                return;
            if (accept)
                gods.accept(player, token);
            else
                gods.decline(player, token);
        });
        ctx.get().setPacketHandled(true);
    }
}
