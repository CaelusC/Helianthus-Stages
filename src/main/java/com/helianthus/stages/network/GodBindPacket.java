package com.helianthus.stages.network;

import com.helianthus.gods.GodShrines;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * The god an operator picked for an altar. The server checks the operator, the altar and the god.
 */
public record GodBindPacket(BlockPos pos, String god)
{
    public void encode(FriendlyByteBuf buf)
    {
        buf.writeBlockPos(pos);
        buf.writeUtf(god);
    }

    public static GodBindPacket decode(FriendlyByteBuf buf)
    {
        return new GodBindPacket(buf.readBlockPos(), buf.readUtf());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx, GodShrines shrines)
    {
        ServerPlayer player = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (player != null && shrines.choose(player, pos, god))
                player.sendSystemMessage(Component.literal("Bound this altar to " + god).withStyle(ChatFormatting.GREEN));
        });
        ctx.get().setPacketHandled(true);
    }
}
