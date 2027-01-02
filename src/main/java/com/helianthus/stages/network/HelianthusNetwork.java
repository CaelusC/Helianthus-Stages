package com.helianthus.stages.network;

import com.helianthus.gods.GodScreens;
import com.helianthus.gods.GodsModule;
import com.helianthus.gods.config.God;
import com.helianthus.gods.rule.GodHud;
import com.helianthus.gods.rule.GodView;
import com.helianthus.gods.rule.Ledger;
import com.helianthus.stages.HelianthusStages;
import com.helianthus.stages.block.entity.HelianthusAltarBlockEntity;
import com.helianthus.stages.registry.HelianthusRegistry;
import com.helianthus.stages.state.HelianthusSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.List;
import java.util.Optional;

/**
 * Server -> client sync of unlocked stages, altar ceremonies and the god screens, and client -> server answers to god offers, tributes, debt transfers and altar bindings.
 */
public final class HelianthusNetwork
{
    // 7 added the debt tier, debt transfers and the ledger. Bump on every wire change; client and server must match
    public static final String PROTOCOL_VERSION = "7";

    // How often a shown altar state is repeated; well inside CeremonyCache.STALE_AFTER_MS even on a slow server
    public static final int HEARTBEAT_TICKS = 40;

    public static final int SYNC_STAGES_ID = 0;
    public static final int SYNC_CEREMONY_ID = 1;
    public static final int GOD_SCREEN_ID = 2;
    public static final int GOD_ANSWER_ID = 3;
    public static final int GOD_BIND_SCREEN_ID = 4;
    public static final int GOD_BIND_ID = 5;
    public static final int GOD_TRIBUTE_ID = 6;
    public static final int GOD_TITHE_ID = 7;
    public static final int GOD_HUD_ID = 8;
    public static final int DEBT_TRANSFER_ID = 9;
    public static final int LEDGER_ID = 10;

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(HelianthusStages.MODID, "main"),
            () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);

    private HelianthusNetwork() {}

    public static void register(GodsModule gods)
    {
        CHANNEL.registerMessage(SYNC_STAGES_ID, SyncStagesPacket.class, SyncStagesPacket::encode, SyncStagesPacket::decode,
                SyncStagesPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(SYNC_CEREMONY_ID, SyncCeremonyPacket.class, SyncCeremonyPacket::encode, SyncCeremonyPacket::decode,
                SyncCeremonyPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(GOD_SCREEN_ID, GodScreenPacket.class, GodScreenPacket::encode, GodScreenPacket::decode,
                GodScreenPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(GOD_ANSWER_ID, GodAnswerPacket.class, GodAnswerPacket::encode, GodAnswerPacket::decode,
                (packet, ctx) -> packet.handle(ctx, gods.service()), Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(GOD_BIND_SCREEN_ID, GodBindScreenPacket.class, GodBindScreenPacket::encode, GodBindScreenPacket::decode,
                GodBindScreenPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(GOD_BIND_ID, GodBindPacket.class, GodBindPacket::encode, GodBindPacket::decode,
                (packet, ctx) -> packet.handle(ctx, gods.shrines()), Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(GOD_TRIBUTE_ID, GodTributePacket.class, GodTributePacket::encode, GodTributePacket::decode,
                (packet, ctx) -> packet.handle(ctx, gods.requests()), Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(GOD_TITHE_ID, GodTithePacket.class, GodTithePacket::encode, GodTithePacket::decode,
                (packet, ctx) -> packet.handle(ctx, gods.service()), Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(GOD_HUD_ID, GodHudPacket.class, GodHudPacket::encode, GodHudPacket::decode,
                GodHudPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(DEBT_TRANSFER_ID, DebtTransferPacket.class, DebtTransferPacket::encode, DebtTransferPacket::decode,
                (packet, ctx) -> packet.handle(ctx, gods.transfers()), Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(LEDGER_ID, LedgerPacket.class, LedgerPacket::encode, LedgerPacket::decode,
                LedgerPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        MinecraftForge.EVENT_BUS.addListener(HelianthusNetwork::onPlayerLoggedIn);
        MinecraftForge.EVENT_BUS.addListener(HelianthusNetwork::onChunkWatch);
    }

    // Ceremony packets are only sent on change, so a player coming into range needs the current state
    private static void onChunkWatch(ChunkWatchEvent.Watch event)
    {
        event.getChunk().getBlockEntities().values().forEach(blockEntity -> {
            if (blockEntity instanceof HelianthusAltarBlockEntity altar)
                CHANNEL.send(PacketDistributor.PLAYER.with(event::getPlayer), altar.currentPacket());
        });
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event)
    {
        if (event.getEntity() instanceof ServerPlayer player)
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), SyncStagesPacket.of(HelianthusSavedData.get(player.serverLevel())));
    }

    // Stages are server-scoped, so every online player gets the update
    public static void syncStagesToAll(ServerLevel level)
    {
        CHANNEL.send(PacketDistributor.ALL.noArg(), SyncStagesPacket.of(HelianthusSavedData.get(level)));
    }

    // The sound is for this player only and also plays when the deal is made in chat
    private static void showGod(ServerPlayer player, GodView view, boolean open)
    {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new GodScreenPacket(view, open));
        SoundEvent sound = switch (view.notice())
        {
            case NONE -> null;
            case OFFERED, NO_OFFER -> HelianthusRegistry.GOD_OPEN.get();
            case ACCEPTED -> HelianthusRegistry.GOD_ACCEPT.get();
            case DECLINED -> HelianthusRegistry.GOD_DECLINE.get();
            case LOCKED, REFUSED, OFFER_CLOSED -> HelianthusRegistry.GOD_DENIED.get();
        };
        if (sound != null)
            player.playNotifySound(sound, SoundSource.PLAYERS, 0.5F, 1.0F);
    }

    // Implements the god screens for the gods module
    public static GodScreens godScreens()
    {
        return new GodScreens()
        {
            @Override
            public void show(ServerPlayer player, GodView view, boolean open)
            {
                showGod(player, view, open);
            }

            @Override
            public void showHud(ServerPlayer player, GodHud hud)
            {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new GodHudPacket(hud));
            }

            @Override
            public void showLedger(ServerPlayer player, Ledger ledger)
            {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new LedgerPacket(ledger));
            }
        };
    }

    public static void chooseGod(ServerPlayer player, BlockPos pos, List<God> gods)
    {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new GodBindScreenPacket(pos, gods.stream()
                .map(god -> new GodBindScreenPacket.Choice(god.id(), god.def().name(), god.def().color())).toList()));
    }

    public static void syncCeremony(LevelChunk chunk, SyncCeremonyPacket packet)
    {
        CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> chunk), packet);
    }
}
