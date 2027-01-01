package com.helianthus.stages.network;

import com.helianthus.stages.client.GodBindScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * Asks an operator which god the Godly Altar at {@code pos} belongs to.
 */
public record GodBindScreenPacket(BlockPos pos, List<Choice> gods)
{
    public record Choice(String id, String name, String color)
    {
    }

    public void encode(FriendlyByteBuf buf)
    {
        buf.writeBlockPos(pos);
        buf.writeCollection(gods, (out, god) -> {
            out.writeUtf(god.id());
            out.writeUtf(god.name());
            out.writeUtf(god.color());
        });
    }

    public static GodBindScreenPacket decode(FriendlyByteBuf buf)
    {
        return new GodBindScreenPacket(buf.readBlockPos(), buf.readList(in -> new Choice(in.readUtf(), in.readUtf(), in.readUtf())));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx)
    {
        // The nested lambda keeps the screen class off dedicated servers
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> GodBindScreen.open(pos, gods)));
        ctx.get().setPacketHandled(true);
    }
}
