package com.helianthus.stages.block.entity;

import com.helianthus.core.time.Clock;
import com.helianthus.stages.ceremony.CeremonyRewardHandler;
import com.helianthus.stages.ceremony.StageGate;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.GateConfig;
import com.helianthus.stages.config.HouseConfig;
import com.helianthus.stages.integration.AStagesBridge;
import com.helianthus.stages.integration.TeamsBridge;
import com.helianthus.stages.network.HelianthusNetwork;
import com.helianthus.stages.network.SyncCeremonyPacket;
import com.helianthus.stages.state.HelianthusSavedData;
import com.helianthus.stages.state.HouseReadinessState;
import com.helianthus.stages.state.ParticipantRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Altar that hosts the multi-house ceremony. Ticks on the server only; the owning block hands out
 * {@link #serverTick} as its ticker.
 */
public class HelianthusAltarBlockEntity extends BlockEntity
{
    private static TeamsBridge teams;
    private static CeremonyRewardHandler rewards;
    private static AStagesBridge stages;

    private final AltarCeremony ceremony = new AltarCeremony();
    private final Clock clock;
    private SyncCeremonyPacket lastSynced;

    public HelianthusAltarBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state)
    {
        this(type, pos, state, Clock.SYSTEM);
    }

    public HelianthusAltarBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Clock clock)
    {
        super(type, pos, state);
        this.clock = clock;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, HelianthusAltarBlockEntity altar)
    {
        GateConfig gate = ConfigManager.getGate();
        if (!(level instanceof ServerLevel serverLevel) || level.getGameTime() % gate.tickIntervalTicks() != 0)
            return;
        altar.evaluate(serverLevel, gate);
    }

    private void evaluate(ServerLevel level, GateConfig gate)
    {
        HelianthusSavedData data = HelianthusSavedData.get(level);
        Map<String, Integer> quorums = new LinkedHashMap<>();
        ConfigManager.getHouses().forEach(house -> quorums.put(house.team(), house.quorumOr(gate.quorumPerHouse())));
        String stageId = StageGate.nextStage(ConfigManager.getStages(), id -> data.getStage(id).unlocked(), data.getBinding(altarKey(level)));
        // Readiness belongs to the stage of the running session, even if that session aborts this tick
        String sessionStage = ceremony.getPhase() == AltarCeremony.Phase.IDLE ? stageId : ceremony.getStageId();
        String sealedQuest = StageGate.sealedQuest(ConfigManager.getStages(), stageId,
                id -> data.getStage(id).unlocked() || stages().serverHasStage(id));
        Set<String> pledged = stageId == null ? Set.of() : data.getStage(stageId).pledgedHouses();

        AltarCeremony.Event event = ceremony.evaluate(level.getGameTime(), stageId, quorums, pledged,
                presentByHouse(level, gate, quorums), gate, !sealedQuest.isEmpty());
        if (event == AltarCeremony.Event.NONE && ceremony.getPhase() == AltarCeremony.Phase.IDLE)
        {
            // Shows the seal, or clears whatever clients still display for this altar
            sync(level, sealedQuest.isEmpty() ? idlePacket() : sealedPacket(stageId, sealedQuest));
            return;
        }
        playEffects(level, event, gate);

        if (event == AltarCeremony.Event.COMPLETED)
        {
            data.unlockStage(sessionStage, clock.nowEpochMs(), ceremony.getParticipants());
            rewards().reward(level.getServer(), sessionStage);
            HelianthusNetwork.syncStagesToAll(level);
        }
        else if (sessionStage != null && !sessionStage.isEmpty())
            syncReadiness(data, sessionStage, quorums.keySet());
        boolean sealedSession = !sealedQuest.isEmpty() && ceremony.getPhase() == AltarCeremony.Phase.COMMITTING;
        sync(level, sealedSession ? sealedPacket(stageId, sealedQuest)
                : ceremonyPacket(level.getGameTime(), event, sessionStage, quorums.keySet(), gate));
        setChanged();
    }

    // Aborts the running session into cooldown; false when there is none
    public boolean abortSession(ServerLevel level)
    {
        String sessionStage = ceremony.getStageId();
        if (ceremony.abortSession(level.getGameTime(), ConfigManager.getGate()) == AltarCeremony.Event.NONE)
            return false;
        syncReadiness(HelianthusSavedData.get(level), sessionStage, ConfigManager.getHouses().stream().map(HouseConfig::team).toList());
        sync(level, idlePacket());
        setChanged();
        return true;
    }

    public String altarKey(ServerLevel level)
    {
        return HelianthusSavedData.altarKey(level.dimension().location(), getBlockPos());
    }

    // What a client that starts watching this altar has to be told
    public SyncCeremonyPacket currentPacket()
    {
        return lastSynced == null ? idlePacket() : lastSynced;
    }

    // Clients keep the last packet, so only changes are sent; new watchers get currentPacket()
    private void sync(ServerLevel level, SyncCeremonyPacket packet)
    {
        if (packet.equals(currentPacket()))
            return;
        lastSynced = packet;
        HelianthusNetwork.syncCeremony(level.getChunkAt(getBlockPos()), packet);
    }

    private SyncCeremonyPacket idlePacket()
    {
        return new SyncCeremonyPacket(getBlockPos(), "", 0, Map.of());
    }

    private SyncCeremonyPacket sealedPacket(String stageId, String quest)
    {
        return new SyncCeremonyPacket(getBlockPos(), stageId, 0, Map.of(), quest);
    }

    // Committing shows the active particle; the countdown adds the ceremony particle and tick sound; completion plays its sound
    private void playEffects(ServerLevel level, AltarCeremony.Event event, GateConfig gate)
    {
        Vec3 center = Vec3.atCenterOf(getBlockPos());
        if (event == AltarCeremony.Event.COMPLETED)
        {
            playSound(level, center, sound(gate.completionSound(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE));
            return;
        }
        switch (ceremony.getPhase())
        {
            case COMMITTING -> spawnParticles(level, center, particle(gate.activeParticle(), ParticleTypes.PORTAL));
            case CEREMONY ->
            {
                spawnParticles(level, center, particle(gate.ceremonyParticle(), ParticleTypes.ENCHANT));
                playSound(level, center, sound(gate.ceremonyTickSound(), SoundEvents.ENCHANTMENT_TABLE_USE));
            }
            default -> {}
        }
    }

    private static void spawnParticles(ServerLevel level, Vec3 center, SimpleParticleType particle)
    {
        level.sendParticles(particle, center.x, center.y + 0.5, center.z, 20, 0.75, 0.5, 0.75, 0.05);
    }

    private static void playSound(ServerLevel level, Vec3 center, SoundEvent sound)
    {
        level.playSound(null, center.x, center.y, center.z, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
    }

    // Only parameterless particles can be spawned from a bare id; anything else falls back
    private static SimpleParticleType particle(String id, SimpleParticleType fallback)
    {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location != null && ForgeRegistries.PARTICLE_TYPES.getValue(location) instanceof SimpleParticleType type
                ? type
                : fallback;
    }

    private static SoundEvent sound(String id, SoundEvent fallback)
    {
        ResourceLocation location = ResourceLocation.tryParse(id);
        SoundEvent sound = location == null ? null : ForgeRegistries.SOUND_EVENTS.getValue(location);
        return sound == null ? fallback : sound;
    }

    // Completion reports the finished stage at 100%; otherwise progress runs only while the ceremony phase counts down
    private SyncCeremonyPacket ceremonyPacket(long gameTime, AltarCeremony.Event event, String sessionStage,
                                              Collection<String> requiredHouses, GateConfig gate)
    {
        if (event == AltarCeremony.Event.COMPLETED)
        {
            Map<String, Boolean> allReady = new LinkedHashMap<>();
            requiredHouses.forEach(house -> allReady.put(house, true));
            return new SyncCeremonyPacket(getBlockPos(), sessionStage, 100, allReady);
        }
        int progress = 0;
        if (ceremony.getPhase() == AltarCeremony.Phase.CEREMONY)
        {
            long total = (long) gate.ceremonySeconds() * AltarCeremony.TICKS_PER_SECOND;
            long remaining = Math.max(0, ceremony.getDeadline() - gameTime);
            progress = (int) Math.min(100, (total - remaining) * 100 / total);
        }
        Map<String, Boolean> readiness = new LinkedHashMap<>();
        requiredHouses.forEach(house -> readiness.put(house, ceremony.getReadyHouses().contains(house)));
        return new SyncCeremonyPacket(getBlockPos(), ceremony.getStageId(), progress, readiness);
    }

    private Map<String, List<ParticipantRecord>> presentByHouse(ServerLevel level, GateConfig gate, Map<String, Integer> quorums)
    {
        TeamsBridge bridge = teams();
        Vec3 center = Vec3.atCenterOf(getBlockPos());
        // With every quorum at 0 anyone can run the ceremony, so it also works without a team or FTB Teams
        boolean openToAll = quorums.values().stream().allMatch(quorum -> quorum == 0);
        double radiusSqr = gate.radius() * gate.radius();
        List<ServerPlayer> candidates = gate.requireSameDimension()
                ? level.players()
                : level.getServer().getPlayerList().getPlayers();

        Map<String, List<ParticipantRecord>> result = new HashMap<>();
        for (ServerPlayer player : candidates)
        {
            if (player.position().distanceToSqr(center) > radiusSqr
                    || !gate.allowedGameModes().contains(player.gameMode.getGameModeForPlayer().getName()))
                continue;
            String house = bridge.getHouse(player).map(HouseConfig::team).orElse(AltarCeremony.NO_HOUSE);
            if (!house.equals(AltarCeremony.NO_HOUSE) || openToAll)
                result.computeIfAbsent(house, k -> new ArrayList<>())
                        .add(new ParticipantRecord(player.getUUID(), player.getGameProfile().getName(), house));
        }
        return result;
    }

    private void syncReadiness(HelianthusSavedData data, String stageId, Collection<String> requiredHouses)
    {
        long now = clock.nowEpochMs();
        for (String house : requiredHouses)
        {
            boolean ready = ceremony.getReadyHouses().contains(house);
            HouseReadinessState current = data.getStage(stageId).readiness().get(house);
            // A pledge made by command outlives the session
            if (current != null && current.pledged())
                continue;
            if (current == null ? ready : current.ready() != ready)
                data.setReadiness(stageId, house, new HouseReadinessState(ready, now, HouseReadinessState.VIA_ALTAR));
        }
    }

    private static TeamsBridge teams()
    {
        if (teams == null)
            teams = TeamsBridge.create(ConfigManager::getHouses);
        return teams;
    }

    private static CeremonyRewardHandler rewards()
    {
        if (rewards == null)
            rewards = new CeremonyRewardHandler(stages());
        return rewards;
    }

    private static AStagesBridge stages()
    {
        if (stages == null)
            stages = AStagesBridge.create();
        return stages;
    }

    public AltarCeremony getCeremony()
    {
        return ceremony;
    }

    @Override
    protected void saveAdditional(CompoundTag tag)
    {
        super.saveAdditional(tag);
        tag.put("ceremony", ceremony.save());
    }

    @Override
    public void load(CompoundTag tag)
    {
        super.load(tag);
        ceremony.load(tag.getCompound("ceremony"));
    }
}
