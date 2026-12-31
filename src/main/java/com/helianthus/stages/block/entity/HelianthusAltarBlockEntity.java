package com.helianthus.stages.block.entity;

import com.helianthus.core.time.Clock;
import com.helianthus.stages.block.AltarState;
import com.helianthus.stages.block.HelianthusAltarBlock;
import com.helianthus.stages.ceremony.CeremonyRewardHandler;
import com.helianthus.stages.ceremony.StageGate;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.GateConfig;
import com.helianthus.stages.config.HouseConfig;
import com.helianthus.stages.config.StageConfig;
import com.helianthus.stages.integration.AStagesBridge;
import com.helianthus.stages.integration.TeamsBridge;
import com.helianthus.stages.network.HelianthusNetwork;
import com.helianthus.stages.network.SyncCeremonyPacket;
import com.helianthus.stages.registry.HelianthusRegistry;
import com.helianthus.stages.state.HelianthusSavedData;
import com.helianthus.stages.state.HouseReadinessState;
import com.helianthus.stages.state.ParticipantRecord;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Altar that hosts the multi-house ceremony. Ticks on the server only; the owning block hands out
 * {@link #serverTick} as its ticker.
 */
public class HelianthusAltarBlockEntity extends BlockEntity
{
    private static final Logger LOGGER = LogUtils.getLogger();

    // How long the altar looks complete before it shows the next stage
    private static final int COMPLETE_TICKS = 60;

    private static TeamsBridge teams;
    private static CeremonyRewardHandler rewards;
    private static AStagesBridge stages;

    private final AltarCeremony ceremony = new AltarCeremony();
    private final Clock clock;
    private final TeamsBridge teamsOverride;
    private SyncCeremonyPacket lastSynced;
    // Stages the current session unlocks together
    private List<String> sessionTier = List.of();
    // Not saved: a session restored from disk counts as interrupted
    private long lastEvaluated = Long.MIN_VALUE / 2;
    private int configRevision = ConfigManager.getRevision();
    private boolean failing;
    private long completeUntil = Long.MIN_VALUE;
    // Whether the players now at the altar were already told that it is blocked
    private boolean denied;

    public HelianthusAltarBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state)
    {
        this(type, pos, state, Clock.SYSTEM);
    }

    public HelianthusAltarBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Clock clock)
    {
        this(type, pos, state, clock, null);
    }

    // A null bridge means the shared one, which needs every mod to be loaded and so is created on first use
    public HelianthusAltarBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Clock clock, TeamsBridge teams)
    {
        super(type, pos, state);
        this.clock = clock;
        this.teamsOverride = teams;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, HelianthusAltarBlockEntity altar)
    {
        GateConfig gate = ConfigManager.getGate();
        if (!(level instanceof ServerLevel serverLevel))
            return;
        if (level.getGameTime() % HelianthusNetwork.HEARTBEAT_TICKS == 0 && !altar.currentPacket().isIdle())
            HelianthusNetwork.syncCeremony(serverLevel.getChunkAt(pos), altar.currentPacket());
        if (level.getGameTime() % gate.tickIntervalTicks() != 0)
            return;
        altar.evaluateSafely(serverLevel, gate);
    }

    // A failing evaluation must neither crash the server nor leave a session or its HUD behind
    private void evaluateSafely(ServerLevel level, GateConfig gate)
    {
        try
        {
            evaluate(level, gate);
            failing = false;
        }
        catch (RuntimeException e)
        {
            if (!failing)
                LOGGER.error("Altar at {} failed, ending its session", getBlockPos(), e);
            failing = true;
            if (!abortSession(level))
                close(level);
        }
    }

    private void evaluate(ServerLevel level, GateConfig gate)
    {
        if (interrupted(level.getGameTime(), gate) && abortSession(level))
            return;

        HelianthusSavedData data = HelianthusSavedData.get(level);
        List<StageConfig> stages = ConfigManager.getStages();
        Map<String, Integer> quorums = new LinkedHashMap<>();
        ConfigManager.getHouses().forEach(house -> quorums.put(house.team(), house.quorumOr(gate.quorumPerHouse())));
        Predicate<String> unlocked = id -> data.getStage(id).unlocked();
        String binding = data.getBinding(altarKey(level));
        List<String> tier = StageGate.nextTier(stages, unlocked, binding);
        if (ceremony.getPhase() == AltarCeremony.Phase.IDLE)
            sessionTier = tier;
        // A session is only valid for the exact stages it started with
        String stageId = tier.isEmpty() || !tier.equals(sessionTier) ? null : tier.get(0);
        Predicate<String> fulfilled = id -> unlocked.test(id) || stages().serverHasStage(id);
        String sealedStage = StageGate.sealedStage(stages, tier, fulfilled).orElse(null);
        Set<String> pledged = new HashSet<>();
        tier.forEach(id -> pledged.addAll(data.getStage(id).pledgedHouses()));

        Map<String, List<ParticipantRecord>> present = presentByHouse(level, gate, quorums);
        AltarCeremony.Event event = ceremony.evaluate(level.getGameTime(), stageId, quorums, pledged,
                present, gate, sealedStage != null);
        playEffects(level, event, gate);

        SyncCeremonyPacket sealed = sealedStage == null ? null
                : SyncCeremonyPacket.sealed(getBlockPos(), sealedStage, StageGate.sealedQuest(stages, sealedStage, fulfilled));
        if (event == AltarCeremony.Event.NONE && ceremony.getPhase() == AltarCeremony.Phase.IDLE)
        {
            // Says what the altar is waiting for, or clears whatever clients still display for it
            if (sealed != null)
                sync(level, sealed);
            else if (stageId != null)
                sync(level, pendingPacket(stageId, quorums, house -> quorums.get(house) == 0 || pledged.contains(house)));
            else
                sync(level, StageGate.lockedStage(stages, unlocked, binding)
                        .map(stage -> SyncCeremonyPacket.locked(getBlockPos(), stage.id(), stage.requiresStage()))
                        .orElseGet(this::idlePacket));
            boolean finished = binding == null
                    ? !stages.isEmpty() && stages.stream().allMatch(stage -> unlocked.test(stage.id()))
                    : unlocked.test(binding);
            show(level, visualState(level.getGameTime(), finished));
            denyBlocked(level, !present.isEmpty());
            return;
        }

        if (event == AltarCeremony.Event.COMPLETED)
        {
            completeUntil = level.getGameTime() + COMPLETE_TICKS;
            complete(level, data);
        }
        else if (event == AltarCeremony.Event.ABORTED)
            data.clearAltarReadiness();
        else if (ceremony.getPhase() != AltarCeremony.Phase.COOLDOWN)
            sessionTier.forEach(id -> syncReadiness(data, id, quorums.keySet()));

        if (event == AltarCeremony.Event.COMPLETED)
            sync(level, ceremonyPacket(sessionTier.get(0), 100, quorums, house -> true));
        else
            sync(level, switch (ceremony.getPhase())
            {
                case IDLE, COOLDOWN -> idlePacket();
                case COMMITTING -> sealed != null ? sealed : pendingPacket(stageId, quorums, ceremony.getReadyHouses()::contains);
                case CEREMONY -> ceremonyPacket(stageId, progress(level.getGameTime(), gate), quorums, ceremony.getReadyHouses()::contains);
            });
        show(level, visualState(level.getGameTime(), false));
        setChanged();
    }

    private AltarState visualState(long gameTime, boolean finished)
    {
        if (ceremony.getPhase() == AltarCeremony.Phase.CEREMONY)
            return AltarState.ACTIVE;
        if (finished || gameTime < completeUntil)
            return AltarState.COMPLETE;
        if (isBlocked())
            return AltarState.SEALED;
        return ceremony.isRunning() ? AltarState.ACTIVE : AltarState.IDLE;
    }

    // A locked prerequisite or an unfulfilled quest; missing houses do not count
    private boolean isBlocked()
    {
        return currentPacket().status() == SyncCeremonyPacket.Status.STAGE_LOCKED
                || currentPacket().status() == SyncCeremonyPacket.Status.QUEST_SEALED;
    }

    // Swaps only the look, so the block entity stays. On removal another block is already in place and must not be replaced
    private void show(ServerLevel level, AltarState look)
    {
        BlockState state = level.getBlockState(getBlockPos());
        if (state.hasProperty(HelianthusAltarBlock.STATE) && state.getValue(HelianthusAltarBlock.STATE) != look)
            level.setBlock(getBlockPos(), state.setValue(HelianthusAltarBlock.STATE, look), Block.UPDATE_CLIENTS);
    }

    // Once per visit, and not for players who just finished a stage and still stand here
    private void denyBlocked(ServerLevel level, boolean occupied)
    {
        boolean deny = occupied && isBlocked();
        if (deny && !denied && level.getGameTime() >= completeUntil)
            playSound(level, HelianthusRegistry.ALTAR_DENIED.get());
        denied = deny;
    }

    // The whole tier is stored before any reward runs, so a failing reward cannot leave a house behind
    private void complete(ServerLevel level, HelianthusSavedData data)
    {
        data.unlockStages(sessionTier, clock.nowEpochMs(), ceremony.getParticipants());
        for (String id : sessionTier)
        {
            try
            {
                rewards().reward(level.getServer(), id);
            }
            catch (RuntimeException e)
            {
                LOGGER.error("Rewards of stage '{}' failed", id, e);
            }
        }
        HelianthusNetwork.syncStagesToAll(level);
    }

    // True after a config reload, a restart or a gap in ticking, when nobody checked that the houses stayed
    private boolean interrupted(long gameTime, GateConfig gate)
    {
        boolean interrupted = configRevision != ConfigManager.getRevision() || gameTime - lastEvaluated > gate.tickIntervalTicks();
        configRevision = ConfigManager.getRevision();
        lastEvaluated = gameTime;
        return interrupted;
    }

    // Aborts the running session into cooldown; false when there is none
    public boolean abortSession(ServerLevel level)
    {
        if (ceremony.abortSession(level.getGameTime(), ConfigManager.getGate()) == AltarCeremony.Event.NONE)
            return false;
        playSound(level, HelianthusRegistry.ALTAR_ABORT.get());
        close(level);
        return true;
    }

    // Clears attendance and everything clients display for this altar
    public void close(ServerLevel level)
    {
        HelianthusSavedData.get(level).clearAltarReadiness();
        sync(level, idlePacket());
        show(level, AltarState.IDLE);
        setChanged();
    }

    // Clients drop the altar with its chunk, and sending would load the chunk again
    @Override
    public void onChunkUnloaded()
    {
        super.onChunkUnloaded();
        if (level instanceof ServerLevel serverLevel && ceremony.isRunning())
            HelianthusSavedData.get(serverLevel).clearAltarReadiness();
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
        return SyncCeremonyPacket.idle(getBlockPos());
    }

    private SyncCeremonyPacket pendingPacket(String stageId, Map<String, Integer> quorums, Predicate<String> ready)
    {
        return SyncCeremonyPacket.pending(getBlockPos(), stageId, readiness(quorums, ready));
    }

    private SyncCeremonyPacket ceremonyPacket(String stageId, int progress, Map<String, Integer> quorums, Predicate<String> ready)
    {
        return new SyncCeremonyPacket(getBlockPos(), stageId, progress, readiness(quorums, ready));
    }

    private static Map<String, Boolean> readiness(Map<String, Integer> quorums, Predicate<String> ready)
    {
        Map<String, Boolean> readiness = new LinkedHashMap<>();
        quorums.keySet().forEach(house -> readiness.put(house, ready.test(house)));
        return readiness;
    }

    private int progress(long gameTime, GateConfig gate)
    {
        long total = (long) gate.ceremonySeconds() * AltarCeremony.TICKS_PER_SECOND;
        long remaining = Math.max(0, ceremony.getDeadline() - gameTime);
        return (int) Math.min(100, (total - remaining) * 100 / total);
    }

    // Committing shows the active particle; the countdown adds the ceremony particle and tick sound; its start, end and abort have their own sound
    private void playEffects(ServerLevel level, AltarCeremony.Event event, GateConfig gate)
    {
        Vec3 center = Vec3.atCenterOf(getBlockPos());
        if (event == AltarCeremony.Event.COMPLETED)
        {
            playSound(level, sound(gate.completionSound(), HelianthusRegistry.ALTAR_UNLOCK.get()));
            return;
        }
        if (event == AltarCeremony.Event.ABORTED)
            playSound(level, HelianthusRegistry.ALTAR_ABORT.get());
        switch (ceremony.getPhase())
        {
            case COMMITTING -> spawnParticles(level, center, particle(gate.activeParticle(), ParticleTypes.PORTAL));
            case CEREMONY ->
            {
                spawnParticles(level, center, particle(gate.ceremonyParticle(), ParticleTypes.ENCHANT));
                playSound(level, event == AltarCeremony.Event.CEREMONY_STARTED ? HelianthusRegistry.ALTAR_START.get()
                        : sound(gate.ceremonyTickSound(), HelianthusRegistry.ALTAR_TICK.get()));
            }
            default -> {}
        }
    }

    private static void spawnParticles(ServerLevel level, Vec3 center, SimpleParticleType particle)
    {
        level.sendParticles(particle, center.x, center.y + 0.5, center.z, 20, 0.75, 0.5, 0.75, 0.05);
    }

    private void playSound(ServerLevel level, SoundEvent sound)
    {
        Vec3 center = Vec3.atCenterOf(getBlockPos());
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

    private Map<String, List<ParticipantRecord>> presentByHouse(ServerLevel level, GateConfig gate, Map<String, Integer> quorums)
    {
        TeamsBridge bridge = teamsOverride == null ? teams() : teamsOverride;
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
