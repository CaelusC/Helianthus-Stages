package com.helianthus.stages.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Ceremony state of one altar. {@code stageId} is empty when no session is running; {@code readiness} is keyed by house team.
 * {@code status} says whether the ceremony runs or what holds it up; {@code blockedBy} names the missing stage or quest.
 */
public record SyncCeremonyPacket(BlockPos altarPos, String stageId, int progressPercent, Map<String, Boolean> readiness,
                                 Status status, String blockedBy)
{
    public enum Status
    {
        ACTIVE, QUORUM_PENDING, STAGE_LOCKED, QUEST_SEALED
    }

    public SyncCeremonyPacket(BlockPos altarPos, String stageId, int progressPercent, Map<String, Boolean> readiness)
    {
        this(altarPos, stageId, progressPercent, readiness, Status.ACTIVE, "");
    }

    // Tells clients to drop whatever they show for this altar
    public static SyncCeremonyPacket idle(BlockPos altarPos)
    {
        return new SyncCeremonyPacket(altarPos, "", 0, Map.of());
    }

    public static SyncCeremonyPacket pending(BlockPos altarPos, String stageId, Map<String, Boolean> readiness)
    {
        return new SyncCeremonyPacket(altarPos, stageId, 0, readiness, Status.QUORUM_PENDING, "");
    }

    public static SyncCeremonyPacket locked(BlockPos altarPos, String stageId, String requiredStage)
    {
        return new SyncCeremonyPacket(altarPos, stageId, 0, Map.of(), Status.STAGE_LOCKED, requiredStage);
    }

    public static SyncCeremonyPacket sealed(BlockPos altarPos, String stageId, String quest)
    {
        return new SyncCeremonyPacket(altarPos, stageId, 0, Map.of(), Status.QUEST_SEALED, quest);
    }

    public boolean isIdle()
    {
        return stageId.isEmpty();
    }

    public void encode(FriendlyByteBuf buf)
    {
        buf.writeBlockPos(altarPos);
        buf.writeUtf(stageId);
        buf.writeVarInt(progressPercent);
        buf.writeMap(readiness, FriendlyByteBuf::writeUtf, FriendlyByteBuf::writeBoolean);
        buf.writeEnum(status);
        buf.writeUtf(blockedBy);
    }

    public static SyncCeremonyPacket decode(FriendlyByteBuf buf)
    {
        return new SyncCeremonyPacket(buf.readBlockPos(), buf.readUtf(), buf.readVarInt(),
                Map.copyOf(buf.readMap(FriendlyByteBuf::readUtf, FriendlyByteBuf::readBoolean)),
                buf.readEnum(Status.class), buf.readUtf());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx)
    {
        ctx.get().enqueueWork(() -> ClientSyncCache.putCeremony(this));
        ctx.get().setPacketHandled(true);
    }
}
