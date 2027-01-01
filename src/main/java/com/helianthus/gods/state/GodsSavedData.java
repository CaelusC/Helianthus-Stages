package com.helianthus.gods.state;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Stored with the Overworld, keyed by player UUID, so it is independent of the player entity and its dimension
public final class GodsSavedData extends SavedData
{
    public static final String NAME = "helianthus_gods";

    private final Map<UUID, PlayerGodState> players = new HashMap<>();
    private final Map<GlobalPos, Shrine> shrines = new HashMap<>();

    // god is a god id or GodShrines.ANY, block the id of the block that was bound
    public record Shrine(String god, String block)
    {
    }

    public static GodsSavedData get(MinecraftServer server)
    {
        return server.overworld().getDataStorage().computeIfAbsent(GodsSavedData::load, GodsSavedData::new, NAME);
    }

    // Callers that change the returned state must call setDirty
    public PlayerGodState player(UUID id)
    {
        return players.computeIfAbsent(id, key -> new PlayerGodState());
    }

    public void forget(UUID id)
    {
        if (players.remove(id) != null)
            setDirty();
    }

    // Null without a binding
    public Shrine shrine(GlobalPos pos)
    {
        return shrines.get(pos);
    }

    public void bindShrine(GlobalPos pos, Shrine shrine)
    {
        shrines.put(GlobalPos.of(pos.dimension(), pos.pos().immutable()), shrine);
        setDirty();
    }

    // Returns the removed binding, or null
    public Shrine unbindShrine(GlobalPos pos)
    {
        Shrine removed = shrines.remove(pos);
        if (removed != null)
            setDirty();
        return removed;
    }

    public static GodsSavedData load(CompoundTag tag)
    {
        GodsSavedData data = new GodsSavedData();
        CompoundTag players = tag.getCompound("players");
        for (String id : players.getAllKeys())
            data.players.put(UUID.fromString(id), loadPlayer(players.getCompound(id)));
        for (Tag entry : tag.getList("shrines", Tag.TAG_COMPOUND))
        {
            CompoundTag shrine = (CompoundTag) entry;
            GlobalPos pos = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(shrine.getString("dimension"))),
                    BlockPos.of(shrine.getLong("pos")));
            data.shrines.put(pos, new Shrine(shrine.getString("god"), shrine.getString("block")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag)
    {
        CompoundTag saved = new CompoundTag();
        players.forEach((id, state) -> saved.put(id.toString(), savePlayer(state)));
        tag.put("players", saved);
        ListTag savedShrines = new ListTag();
        shrines.forEach((pos, shrine) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("dimension", pos.dimension().location().toString());
            entry.putLong("pos", pos.pos().asLong());
            entry.putString("god", shrine.god());
            entry.putString("block", shrine.block());
            savedShrines.add(entry);
        });
        tag.put("shrines", savedShrines);
        return tag;
    }

    private static PlayerGodState loadPlayer(CompoundTag tag)
    {
        PlayerGodState state = new PlayerGodState();
        CompoundTag debts = tag.getCompound("debts");
        debts.getAllKeys().forEach(god -> state.addDebt(god, debts.getInt(god)));
        tag.getList("flags", Tag.TAG_STRING).forEach(flag -> state.setFlag(flag.getAsString()));
        CompoundTag cooldowns = tag.getCompound("cooldowns");
        cooldowns.getAllKeys().forEach(key -> state.setCooldown(key, cooldowns.getLong(key)));
        for (Tag entry : tag.getList("activeDeals", Tag.TAG_COMPOUND))
        {
            CompoundTag deal = (CompoundTag) entry;
            state.addActive(new ActiveDeal(deal.getString("god"), deal.getString("deal"), deal.getLong("expiresAtEpochMs"), deal.getInt("healthDelta")));
        }
        state.addPermanentHealth(tag.getInt("permanentHealth"));
        return state;
    }

    private static CompoundTag savePlayer(PlayerGodState state)
    {
        CompoundTag tag = new CompoundTag();
        CompoundTag debts = new CompoundTag();
        state.debts().forEach(debts::putInt);
        tag.put("debts", debts);
        ListTag flags = new ListTag();
        state.flags().forEach(flag -> flags.add(StringTag.valueOf(flag)));
        tag.put("flags", flags);
        CompoundTag cooldowns = new CompoundTag();
        state.cooldowns().forEach(cooldowns::putLong);
        tag.put("cooldowns", cooldowns);
        ListTag active = new ListTag();
        for (ActiveDeal deal : state.activeDeals())
        {
            CompoundTag entry = new CompoundTag();
            entry.putString("god", deal.god());
            entry.putString("deal", deal.deal());
            entry.putLong("expiresAtEpochMs", deal.expiresAtEpochMs());
            entry.putInt("healthDelta", deal.healthDelta());
            active.add(entry);
        }
        tag.put("activeDeals", active);
        tag.putInt("permanentHealth", state.permanentHealth());
        return tag;
    }
}
