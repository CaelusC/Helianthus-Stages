package com.helianthus.stages.network;

import com.helianthus.gods.rule.GodHud;
import com.helianthus.gods.rule.GodView;
import com.helianthus.gods.rule.Ledger;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NetworkPacketTest
{
    @Test
    void stagesRoundTrip()
    {
        SyncStagesPacket packet = new SyncStagesPacket(List.of("novice", "adept", "master"));
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        packet.encode(buf);
        assertEquals(packet, SyncStagesPacket.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void emptyStagesRoundTrip()
    {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        new SyncStagesPacket(List.of()).encode(buf);
        assertEquals(new SyncStagesPacket(List.of()), SyncStagesPacket.decode(buf));
    }

    @Test
    void ceremonyRoundTrip()
    {
        SyncCeremonyPacket packet = new SyncCeremonyPacket(new BlockPos(-12, 64, 300000), "novice", 42,
                Map.of("sun", true, "moon", false));
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        packet.encode(buf);
        assertEquals(packet, SyncCeremonyPacket.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void sealedCeremonyRoundTrip()
    {
        SyncCeremonyPacket packet = SyncCeremonyPacket.sealed(BlockPos.ZERO, "novice", "shared_monopoly");
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        packet.encode(buf);
        assertEquals(packet, SyncCeremonyPacket.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void debtPacketsRoundTrip()
    {
        assertEquals("7", HelianthusNetwork.PROTOCOL_VERSION);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        for (DebtTransferPacket packet : List.of(DebtTransferPacket.offer(UUID.randomUUID(), 15), DebtTransferPacket.answer("ab", true),
                DebtTransferPacket.answer("ab", false)))
        {
            packet.encode(buf);
            assertEquals(packet, DebtTransferPacket.decode(buf));
        }
        LedgerPacket ledger = new LedgerPacket(new Ledger(List.of(new Ledger.House("H", 5, 2, 7)), List.of(new Ledger.Debtor("Ada", 5, 1, "Marked")),
                List.of(new Ledger.Creditor("G", "red", 5, 1)), true));
        ledger.encode(buf);
        assertEquals(ledger, LedgerPacket.decode(buf));

        GodHud.CurseLine curse = new GodHud.CurseLine(2, "Indebted", "+10% mining speed", "-1 heart", 10);
        GodHudPacket hud = new GodHudPacket(new GodHud(15, Optional.empty(), Optional.empty(), Optional.of(curse)));
        hud.encode(buf);
        assertEquals(hud, GodHudPacket.decode(buf));
        GodScreenPacket screen = new GodScreenPacket(new GodView("G", "red", GodView.Notice.NONE, "", Optional.empty(), List.of(), List.of(), Optional.empty(),
                Optional.of(new GodView.Tithe("8x bread", 5, 25, 60)), Optional.of(curse),
                Optional.of(new GodView.Transfer("ab", "Ada", "G", "red", 10, 9, 60, 70)), 10), true);
        screen.encode(buf);
        assertEquals(screen, GodScreenPacket.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void idleCeremonyRoundTrip()
    {
        SyncCeremonyPacket packet = new SyncCeremonyPacket(BlockPos.ZERO, "", 0, Map.of());
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        packet.encode(buf);
        assertEquals(packet, SyncCeremonyPacket.decode(buf));
    }
}
