package com.helianthus.stages.network;

import com.helianthus.gods.DebtTransfers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * A player asks {@code target} to take over {@code amount} debt, or answers such a request by its {@code token}. The server knows the god.
 */
public record DebtTransferPacket(Action action, UUID target, int amount, String token)
{
    public enum Action
    {
        OFFER, ACCEPT, DECLINE
    }

    private static final UUID NOBODY = new UUID(0, 0);
    private static final int MAX_TOKEN = 32;

    public static DebtTransferPacket offer(UUID target, int amount)
    {
        return new DebtTransferPacket(Action.OFFER, target, amount, "");
    }

    public static DebtTransferPacket answer(String token, boolean accepted)
    {
        return new DebtTransferPacket(accepted ? Action.ACCEPT : Action.DECLINE, NOBODY, 0, token);
    }

    public void encode(FriendlyByteBuf buf)
    {
        buf.writeEnum(action);
        buf.writeUUID(target);
        buf.writeVarInt(amount);
        buf.writeUtf(token, MAX_TOKEN);
    }

    public static DebtTransferPacket decode(FriendlyByteBuf buf)
    {
        return new DebtTransferPacket(buf.readEnum(Action.class), buf.readUUID(), buf.readVarInt(), buf.readUtf(MAX_TOKEN));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx, DebtTransfers transfers)
    {
        ServerPlayer player = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (player == null || !player.isAlive())
                return;
            if (action == Action.OFFER)
                transfers.offer(player, player.server.getPlayerList().getPlayer(target), amount);
            else
                transfers.answer(player, token, action == Action.ACCEPT, player.server.getPlayerList()::getPlayer);
        });
        ctx.get().setPacketHandled(true);
    }
}
