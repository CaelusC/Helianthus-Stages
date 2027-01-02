package com.helianthus.gods.state;

import com.google.gson.Gson;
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

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

// Stored with the Overworld, keyed by player UUID, so it is independent of the player entity and its dimension
public final class GodsSavedData extends SavedData
{
    public static final String NAME = "helianthus_gods";
    private static final Gson GSON = new Gson();

    private final Map<UUID, PlayerGodState> players = new HashMap<>();
    private final Map<GlobalPos, Shrine> shrines = new HashMap<>();

    private final Map<String, DailyPool> pools = new HashMap<>();
    private final Map<String, Long> tributes = new TreeMap<>();
    private GlobalRequest request;
    private long lastRequestEpochMs;
    private long nextRollEpochMs;
    private int knownStages = -1;
    private long stagesSinceEpochMs;
    private boolean forsaken;

    // block is the id of the block that was bound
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

    // Does not add the player, for lookups by others such as the machines of other mods
    public Optional<PlayerGodState> find(UUID id)
    {
        return Optional.ofNullable(players.get(id));
    }

    public Map<UUID, PlayerGodState> players()
    {
        return Collections.unmodifiableMap(players);
    }

    // Whether the last ledger had a player in the worst debt tier. Not saved
    public boolean hasForsaken()
    {
        return forsaken;
    }

    public void setForsaken(boolean forsaken)
    {
        this.forsaken = forsaken;
    }

    public void forget(UUID id)
    {
        if (players.remove(id) != null)
            setDirty();
    }

    public Set<UUID> knownPlayers()
    {
        return Set.copyOf(players.keySet());
    }

    // Null before the first roll
    public DailyPool pool(String god)
    {
        return pools.get(god);
    }

    public void setPool(String god, DailyPool pool)
    {
        pools.put(god, pool);
        setDirty();
    }

    // The running request to the whole server, or null
    public GlobalRequest request()
    {
        return request;
    }

    public void setRequest(GlobalRequest request)
    {
        this.request = request;
        setDirty();
    }

    // All items each house ever gave to global requests. The key is the house id, empty for players without one
    public Map<String, Long> tributes()
    {
        return Collections.unmodifiableMap(tributes);
    }

    public void addTribute(String house, int amount)
    {
        tributes.merge(house, (long) amount, Long::sum);
        setDirty();
    }

    // Players who were online at or after this time
    public int playersSince(long epochMs)
    {
        return (int) players.values().stream().filter(state -> state.lastSeenEpochMs() > 0 && state.lastSeenEpochMs() >= epochMs).count();
    }

    // When the last request started, 0 for never
    public long lastRequestEpochMs()
    {
        return lastRequestEpochMs;
    }

    public void setLastRequest(long epochMs)
    {
        lastRequestEpochMs = epochMs;
        setDirty();
    }

    public long nextRollEpochMs()
    {
        return nextRollEpochMs;
    }

    public void setNextRoll(long epochMs)
    {
        nextRollEpochMs = epochMs;
        setDirty();
    }

    // Returns since when the server has had this many stages
    public long stagesSince(int stages, long nowEpochMs)
    {
        if (stages != knownStages)
        {
            knownStages = stages;
            stagesSinceEpochMs = nowEpochMs;
            setDirty();
        }
        return stagesSinceEpochMs;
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
        CompoundTag pools = tag.getCompound("pools");
        for (String god : pools.getAllKeys())
        {
            CompoundTag pool = pools.getCompound(god);
            data.pools.put(god, new DailyPool(pool.getLong("from"), pool.getLong("until"),
                    pool.getList("deals", Tag.TAG_STRING).stream().map(Tag::getAsString).toList()));
        }
        if (tag.contains("request"))
            data.request = GSON.fromJson(tag.getString("request"), GlobalRequest.class);
        CompoundTag tributes = tag.getCompound("tributes");
        tributes.getAllKeys().forEach(house -> data.tributes.put(house, tributes.getLong(house)));
        data.lastRequestEpochMs = tag.getLong("lastRequest");
        data.nextRollEpochMs = tag.getLong("nextRoll");
        data.knownStages = tag.contains("knownStages") ? tag.getInt("knownStages") : -1;
        data.stagesSinceEpochMs = tag.getLong("stagesSince");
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
        CompoundTag savedPools = new CompoundTag();
        pools.forEach((god, pool) -> {
            CompoundTag entry = new CompoundTag();
            entry.putLong("from", pool.fromEpochMs());
            entry.putLong("until", pool.untilEpochMs());
            entry.put("deals", strings(pool.deals()));
            savedPools.put(god, entry);
        });
        tag.put("pools", savedPools);
        if (request != null)
            tag.putString("request", GSON.toJson(request));
        CompoundTag savedTributes = new CompoundTag();
        tributes.forEach(savedTributes::putLong);
        tag.put("tributes", savedTributes);
        tag.putLong("lastRequest", lastRequestEpochMs);
        tag.putLong("nextRoll", nextRollEpochMs);
        tag.putInt("knownStages", knownStages);
        tag.putLong("stagesSince", stagesSinceEpochMs);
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
        tag.getList("claimed", Tag.TAG_STRING).forEach(key -> state.restoreClaim(key.getAsString()));
        tag.getList("penalties", Tag.TAG_STRING).forEach(penalty -> state.addPenalty(GSON.fromJson(penalty.getAsString(), PendingPenalty.class)));
        tag.getList("effects", Tag.TAG_STRING).forEach(effect -> state.addTimedEffect(GSON.fromJson(effect.getAsString(), TimedEffect.class)));
        CompoundTag clocks = tag.getCompound("debtClocks");
        clocks.getAllKeys().forEach(god -> state.setDebtClock(god, GSON.fromJson(clocks.getString(god), DebtClock.class)));
        state.setHouse(tag.getString("house"));
        state.setLastSeen(tag.getLong("lastSeen"));
        if (tag.contains("firstSeen"))
            state.setFirstSeen(tag.getLong("firstSeen"));
        state.setName(tag.getString("name"));
        if (tag.contains("curse"))
            state.setCurse(GSON.fromJson(tag.getString("curse"), Curse.class));
        CompoundTag rolls = tag.getCompound("rolls");
        rolls.getAllKeys().forEach(tier -> state.setRoll(Integer.parseInt(tier), GSON.fromJson(rolls.getString(tier), AffixRoll.class)));
        state.setInterestDay(tag.getLong("interestDay"));
        CompoundTag tithes = tag.getCompound("tithes");
        tithes.getAllKeys().forEach(god -> state.setTithe(god, GSON.fromJson(tithes.getString(god), TitheRecord.class)));
        tag.getList("absorbed", Tag.TAG_STRING).forEach(debt -> state.addAbsorbed(GSON.fromJson(debt.getAsString(), AbsorbedDebt.class)));
        state.addPermanentHealth(tag.getInt("permanentHealth"));
        return state;
    }

    private static CompoundTag savePlayer(PlayerGodState state)
    {
        CompoundTag tag = new CompoundTag();
        CompoundTag debts = new CompoundTag();
        state.debts().forEach(debts::putInt);
        tag.put("debts", debts);
        tag.put("flags", strings(state.flags()));
        tag.put("claimed", strings(state.claimed()));
        tag.put("penalties", strings(state.penalties().stream().map(GSON::toJson).toList()));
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
        tag.put("effects", strings(state.timedEffects().stream().map(GSON::toJson).toList()));
        CompoundTag clocks = new CompoundTag();
        state.debtClocks().forEach((god, clock) -> clocks.putString(god, GSON.toJson(clock)));
        tag.put("debtClocks", clocks);
        tag.putString("house", state.house());
        tag.putLong("lastSeen", state.lastSeenEpochMs());
        tag.putLong("firstSeen", state.firstSeenEpochMs());
        tag.putString("name", state.name());
        tag.putString("curse", GSON.toJson(state.curse()));
        CompoundTag rolls = new CompoundTag();
        state.rolls().forEach((tier, roll) -> rolls.putString(tier.toString(), GSON.toJson(roll)));
        tag.put("rolls", rolls);
        tag.putLong("interestDay", state.interestDay());
        CompoundTag tithes = new CompoundTag();
        state.tithes().forEach((god, tithe) -> tithes.putString(god, GSON.toJson(tithe)));
        tag.put("tithes", tithes);
        tag.put("absorbed", strings(state.absorbed().stream().map(GSON::toJson).toList()));
        tag.putInt("permanentHealth", state.permanentHealth());
        return tag;
    }

    private static ListTag strings(Collection<String> values)
    {
        ListTag list = new ListTag();
        values.forEach(value -> list.add(StringTag.valueOf(value)));
        return list;
    }
}
