package com.helianthus.gods.state;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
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

    public static GodsSavedData load(CompoundTag tag)
    {
        GodsSavedData data = new GodsSavedData();
        CompoundTag players = tag.getCompound("players");
        for (String id : players.getAllKeys())
            data.players.put(UUID.fromString(id), loadPlayer(players.getCompound(id)));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag)
    {
        CompoundTag saved = new CompoundTag();
        players.forEach((id, state) -> saved.put(id.toString(), savePlayer(state)));
        tag.put("players", saved);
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
