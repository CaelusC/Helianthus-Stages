package com.helianthus.stages.state;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * All stage state that must survive a server restart. Stored once on the Overworld.
 */
public class HelianthusSavedData extends SavedData
{
    public static final String NAME = "helianthus_stages";

    private final Map<String, StageData> stages = new HashMap<>();
    // Altar key -> the only stage that altar may attempt
    private final Map<String, String> bindings = new HashMap<>();

    public static HelianthusSavedData get(ServerLevel level)
    {
        return level.getServer().overworld().getDataStorage()
                .computeIfAbsent(HelianthusSavedData::load, HelianthusSavedData::new, NAME);
    }

    public StageData getStage(String stageId)
    {
        return stages.getOrDefault(stageId, StageData.locked());
    }

    public Map<String, StageData> getStages()
    {
        return Collections.unmodifiableMap(stages);
    }

    public void unlockStage(String stageId, long atEpochMs, List<ParticipantRecord> participants)
    {
        StageData current = getStage(stageId);
        stages.put(stageId, new StageData(true, atEpochMs, participants, current.readiness()));
        setDirty();
    }

    // Unlocks every stage of a finished ceremony in one step
    public void unlockStages(Collection<String> stageIds, long atEpochMs, List<ParticipantRecord> participants)
    {
        stageIds.forEach(stageId -> unlockStage(stageId, atEpochMs, participants));
    }

    // Drops attendance left behind by an ended session. Pledges stay, and another running altar reports its own again
    public void clearAltarReadiness()
    {
        stages.replaceAll((id, stage) -> {
            if (stage.unlocked() || stage.readiness().values().stream().noneMatch(HelianthusSavedData::attending))
                return stage;
            Map<String, HouseReadinessState> kept = new HashMap<>(stage.readiness());
            kept.values().removeIf(HelianthusSavedData::attending);
            setDirty();
            return new StageData(false, stage.unlockedAtEpochMs(), stage.participants(), kept);
        });
    }

    private static boolean attending(HouseReadinessState state)
    {
        return state.ready() && !state.pledged();
    }

    // Forgets the unlock along with its participants and readiness
    public void lockStage(String stageId)
    {
        if (stages.remove(stageId) != null)
            setDirty();
    }

    public static String altarKey(ResourceLocation dimension, BlockPos pos)
    {
        return dimension + "|" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    // The stage bound to an altar, or null when the altar follows the normal stage order
    public String getBinding(String altarKey)
    {
        return bindings.get(altarKey);
    }

    public Map<String, String> getBindings()
    {
        return Collections.unmodifiableMap(bindings);
    }

    // A null stage clears the binding
    public void bind(String altarKey, String stageId)
    {
        String previous = stageId == null ? bindings.remove(altarKey) : bindings.put(altarKey, stageId);
        if (!Objects.equals(previous, stageId))
            setDirty();
    }

    public void setReadiness(String stageId, String house, HouseReadinessState state)
    {
        StageData current = getStage(stageId);
        Map<String, HouseReadinessState> readiness = new HashMap<>(current.readiness());
        readiness.put(house, state);
        stages.put(stageId, new StageData(current.unlocked(), current.unlockedAtEpochMs(),
                current.participants(), readiness));
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag)
    {
        CompoundTag stagesTag = new CompoundTag();
        stages.forEach((id, stage) -> {
            CompoundTag stageTag = new CompoundTag();
            stageTag.putBoolean("unlocked", stage.unlocked());
            stageTag.putLong("unlockedAtEpochMs", stage.unlockedAtEpochMs());

            ListTag participantsTag = new ListTag();
            for (ParticipantRecord participant : stage.participants())
            {
                CompoundTag p = new CompoundTag();
                p.putUUID("uuid", participant.uuid());
                p.putString("name", participant.name());
                p.putString("house", participant.house());
                participantsTag.add(p);
            }
            stageTag.put("participants", participantsTag);

            CompoundTag readinessTag = new CompoundTag();
            stage.readiness().forEach((house, state) -> {
                CompoundTag r = new CompoundTag();
                r.putBoolean("ready", state.ready());
                r.putLong("atEpochMs", state.atEpochMs());
                r.putString("via", state.via());
                readinessTag.put(house, r);
            });
            stageTag.put("readiness", readinessTag);

            stagesTag.put(id, stageTag);
        });
        tag.put("stages", stagesTag);

        CompoundTag bindingsTag = new CompoundTag();
        bindings.forEach(bindingsTag::putString);
        tag.put("bindings", bindingsTag);
        return tag;
    }

    public static HelianthusSavedData load(CompoundTag tag)
    {
        HelianthusSavedData data = new HelianthusSavedData();
        CompoundTag stagesTag = tag.getCompound("stages");
        for (String id : stagesTag.getAllKeys())
        {
            CompoundTag stageTag = stagesTag.getCompound(id);

            List<ParticipantRecord> participants = new ArrayList<>();
            ListTag participantsTag = stageTag.getList("participants", Tag.TAG_COMPOUND);
            for (int i = 0; i < participantsTag.size(); i++)
            {
                CompoundTag p = participantsTag.getCompound(i);
                participants.add(new ParticipantRecord(p.getUUID("uuid"), p.getString("name"), p.getString("house")));
            }

            Map<String, HouseReadinessState> readiness = new HashMap<>();
            CompoundTag readinessTag = stageTag.getCompound("readiness");
            for (String house : readinessTag.getAllKeys())
            {
                CompoundTag r = readinessTag.getCompound(house);
                readiness.put(house, new HouseReadinessState(r.getBoolean("ready"), r.getLong("atEpochMs"), r.getString("via")));
            }

            data.stages.put(id, new StageData(stageTag.getBoolean("unlocked"), stageTag.getLong("unlockedAtEpochMs"),
                    participants, readiness));
        }
        CompoundTag bindingsTag = tag.getCompound("bindings");
        for (String altar : bindingsTag.getAllKeys())
            data.bindings.put(altar, bindingsTag.getString(altar));
        return data;
    }
}
