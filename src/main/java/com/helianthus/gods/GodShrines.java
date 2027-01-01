package com.helianthus.gods;

import com.helianthus.gods.state.GodsSavedData;
import com.helianthus.gods.state.GodsSavedData.Shrine;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * The places where gods can be spoken to: blocks with a {@link GodAltar}, each bound to one god by an operator. The binding is
 * in the block entity and in the saved data. The block entity wins if they differ, and a missing side is filled in.
 */
public final class GodShrines
{
    public static final int OPERATOR_LEVEL = 2;

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String LOG = "[helianthus/gods] event={} player={} uuid={} god={} at={} detail={}";
    private static final double REACH = 8;

    private final GodsService service;
    private final GodBindScreens screens;

    public GodShrines(GodsService service, GodBindScreens screens)
    {
        this.service = service;
        this.screens = screens;
    }

    public static boolean isAltar(ServerLevel level, BlockPos pos)
    {
        return level.getBlockEntity(pos) instanceof GodAltar;
    }

    // The player used the altar: speak to its god. An operator picks the god of an altar that has none
    public boolean open(ServerPlayer player, BlockPos pos)
    {
        GlobalPos place = GlobalPos.of(player.level().dimension(), pos.immutable());
        if (!isAltar(player.serverLevel(), pos))
            return deny(player, null, place, "not_an_altar", "No god listens here");
        String god = boundGod(player.serverLevel(), pos).orElse(null);
        if (god != null)
            return speak(player, god, place);
        if (!player.hasPermissions(OPERATOR_LEVEL))
            return deny(player, null, place, "unbound", "No god has claimed this altar yet");
        log("unbound", player, null, place, "choose");
        screens.choose(player, place.pos(), service.config().gods());
        return false;
    }

    // An altar that was placed with its god, such as a copied one, does not ask again
    public void placed(ServerPlayer player, BlockPos pos)
    {
        if (player.hasPermissions(OPERATOR_LEVEL) && boundGod(player.serverLevel(), pos).isEmpty())
            open(player, pos);
    }

    // The answer to the selection screen. The client is not trusted, so everything is checked again
    public boolean choose(ServerPlayer player, BlockPos pos, String god)
    {
        GlobalPos place = GlobalPos.of(player.level().dimension(), pos.immutable());
        if (!player.hasPermissions(OPERATOR_LEVEL))
            return deny(player, god, place, "not_operator", "Only operators can bind an altar");
        if (player.distanceToSqr(pos.getCenter()) > REACH * REACH || !player.serverLevel().isLoaded(pos))
            return deny(player, god, place, "too_far", "Stay close to the altar to bind it");
        Optional<String> error = bind(player.serverLevel(), pos, god, player.getGameProfile().getName());
        if (error.isPresent())
            return deny(player, god, place, "not_bound", error.get());
        return true;
    }

    // /god speak, which only operators may use while the altar is required
    public boolean speakByCommand(ServerPlayer player, String god, boolean operator)
    {
        if (service.config().settings().requireAltarForGods() && !operator)
            return deny(player, god, null, "altar_required", "The gods only listen at their altars. Find a Godly Altar and right-click it");
        return speak(player, god, null);
    }

    // Returns what is wrong, or nothing when the altar now belongs to the god
    public Optional<String> bind(ServerLevel level, BlockPos pos, String god, String by)
    {
        if (service.config().god(god).isEmpty())
            return Optional.of("Unknown god '" + god + "'");
        if (!(level.getBlockEntity(pos) instanceof GodAltar altar))
            return Optional.of("There is no Godly Altar at " + pos.toShortString());
        Optional<String> bound = boundGod(level, pos);
        if (bound.isPresent())
            return Optional.of("This altar belongs to " + bound.get() + ". Run /god unbind first");
        altar.setGod(god);
        save(level, pos, god);
        LOGGER.info("[helianthus/gods] event=bind by={} god={} at={}", by, god, describe(GlobalPos.of(level.dimension(), pos)));
        return Optional.empty();
    }

    // False when nothing was bound there
    public static boolean unbind(ServerLevel level, BlockPos pos, String by)
    {
        GlobalPos place = GlobalPos.of(level.dimension(), pos.immutable());
        Shrine saved = GodsSavedData.get(level.getServer()).unbindShrine(place);
        String god = saved == null ? null : saved.god();
        if (level.getBlockEntity(pos) instanceof GodAltar altar && altar.god() != null)
        {
            god = altar.god();
            altar.setGod(null);
        }
        if (god != null)
            LOGGER.info("[helianthus/gods] event=unbind by={} god={} at={}", by, god, describe(place));
        return god != null;
    }

    private static Optional<String> boundGod(ServerLevel level, BlockPos pos)
    {
        if (!(level.getBlockEntity(pos) instanceof GodAltar altar))
            return Optional.empty();
        GlobalPos place = GlobalPos.of(level.dimension(), pos.immutable());
        Shrine shrine = GodsSavedData.get(level.getServer()).shrine(place);
        // Older versions could bind any block, so an entry only counts for the block it was made for
        String saved = shrine != null && shrine.block().equals(blockId(level, pos)) ? shrine.god() : null;
        String own = altar.god();
        if (own == null && saved != null)
        {
            LOGGER.warn("[helianthus/gods] event=mismatch at={} altar=none saved={} detail=altar_restored", describe(place), saved);
            altar.setGod(saved);
            return Optional.of(saved);
        }
        if (own != null && !own.equals(saved))
        {
            LOGGER.warn("[helianthus/gods] event=mismatch at={} altar={} saved={} detail=altar_kept", describe(place), own, saved);
            save(level, pos, own);
        }
        return Optional.ofNullable(own);
    }

    private static void save(ServerLevel level, BlockPos pos, String god)
    {
        GodsSavedData.get(level.getServer()).bindShrine(GlobalPos.of(level.dimension(), pos), new Shrine(god, blockId(level, pos)));
    }

    private boolean speak(ServerPlayer player, String god, @Nullable GlobalPos place)
    {
        if (service.config().god(god).isEmpty())
            return deny(player, god, place, "unknown_god", "Unknown god '" + god + "'");
        boolean offered = service.speak(player, god, place != null);
        log("open", player, god, place, offered ? "offered" : "no_offer");
        return offered;
    }

    private static boolean deny(ServerPlayer player, @Nullable String god, @Nullable GlobalPos place, String reason, String message)
    {
        log("denied", player, god, place, reason);
        return GodsService.fail(player, message);
    }

    private static void log(String event, ServerPlayer player, @Nullable String god, @Nullable GlobalPos place, String detail)
    {
        LOGGER.info(LOG, event, player.getGameProfile().getName(), player.getUUID(), god, place == null ? "command" : describe(place), detail);
    }

    private static String describe(GlobalPos place)
    {
        return place.dimension().location() + "|" + place.pos().toShortString().replace(" ", "");
    }

    private static String blockId(ServerLevel level, BlockPos pos)
    {
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
    }
}
