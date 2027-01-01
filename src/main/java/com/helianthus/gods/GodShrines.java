package com.helianthus.gods;

import com.helianthus.gods.config.God;
import com.helianthus.gods.state.GodsSavedData;
import com.helianthus.gods.state.GodsSavedData.Shrine;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The places where gods can be spoken to: every altar, and any other block an operator has bound. A shrine belongs to one
 * god or to ANY; an altar without a binding counts as ANY.
 */
public final class GodShrines
{
    public static final String ANY = "any";

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String LOG = "[helianthus/gods] event={} player={} uuid={} god={} at={} detail={}";
    private static final double REACH = 8;

    private final GodsService service;
    private final Predicate<BlockState> altar;
    // The shrine each player last used, which lets them pick a god there
    private final Map<UUID, GlobalPos> visits = new HashMap<>();

    public GodShrines(GodsService service, Predicate<BlockState> altar)
    {
        this.service = service;
        this.altar = altar;
    }

    public boolean isShrine(ServerLevel level, BlockPos pos)
    {
        return boundGod(level, pos).isPresent();
    }

    // The player used the shrine: speak to its god, or to the god of their house and list the others
    public boolean open(ServerPlayer player, BlockPos pos)
    {
        GlobalPos place = GlobalPos.of(player.level().dimension(), pos.immutable());
        String bound = boundGod(player.serverLevel(), pos).orElse(null);
        if (bound == null)
            return deny(player, null, place, "not_a_shrine", "No god listens here");
        if (!bound.equals(ANY))
            return speak(player, bound, place);

        List<God> gods = service.config().gods();
        if (gods.isEmpty())
            return deny(player, ANY, place, "no_gods", "No god listens here");
        visits.put(player.getUUID(), place);
        String house = service.houseId(player);
        Optional<God> own = gods.size() == 1 ? Optional.of(gods.get(0))
                : gods.stream().filter(god -> god.def().house().equals(house)).findFirst();
        List<God> others = gods.stream().filter(god -> !own.equals(Optional.of(god))).toList();
        if (!others.isEmpty())
            player.sendSystemMessage(menu(own.isPresent() ? "Also listening:" : "Who do you want to speak to?", others));
        if (own.isPresent())
            return speak(player, own.get().id(), place);
        log("open", player, ANY, place, "menu");
        return true;
    }

    // The player picked a god from the menu of the shrine they stand at
    public boolean approach(ServerPlayer player, String god)
    {
        GlobalPos place = visits.get(player.getUUID());
        if (place == null || !place.dimension().equals(player.level().dimension())
                || player.distanceToSqr(place.pos().getCenter()) > REACH * REACH
                || !boundGod(player.serverLevel(), place.pos()).equals(Optional.of(ANY)))
            return deny(player, god, place, "not_at_altar", "Right-click an altar first and stay close to it");
        return speak(player, god, place);
    }

    // /god speak, which only operators may use while the altar is required
    public boolean speakByCommand(ServerPlayer player, String god, boolean operator)
    {
        if (service.config().settings().requireAltarForGods() && !operator)
            return deny(player, god, null, "altar_required", "The gods only listen at an altar. Find a Helianthus Altar and right-click it");
        return speak(player, god, null);
    }

    public void bind(ServerLevel level, BlockPos pos, String god, String by)
    {
        String block = blockId(level, pos);
        GodsSavedData.get(level.getServer()).bindShrine(GlobalPos.of(level.dimension(), pos), new Shrine(god, block));
        LOGGER.info("[helianthus/gods] event=bind by={} god={} at={} block={}", by, god, describe(GlobalPos.of(level.dimension(), pos)), block);
    }

    // False when nothing was bound there
    public static boolean unbind(ServerLevel level, BlockPos pos, String by)
    {
        GlobalPos place = GlobalPos.of(level.dimension(), pos);
        Shrine previous = GodsSavedData.get(level.getServer()).unbindShrine(place);
        if (previous != null)
            LOGGER.info("[helianthus/gods] event=unbind by={} god={} at={}", by, previous.god(), describe(place));
        return previous != null;
    }

    void forgetVisit(ServerPlayer player)
    {
        visits.remove(player.getUUID());
    }

    void forgetVisits()
    {
        visits.clear();
    }

    // A binding only counts while the block it was made for is still there
    private Optional<String> boundGod(ServerLevel level, BlockPos pos)
    {
        Shrine shrine = GodsSavedData.get(level.getServer()).shrine(GlobalPos.of(level.dimension(), pos));
        if (shrine != null && shrine.block().equals(blockId(level, pos)))
            return Optional.of(shrine.god());
        return altar.test(level.getBlockState(pos)) ? Optional.of(ANY) : Optional.empty();
    }

    private boolean speak(ServerPlayer player, String god, GlobalPos place)
    {
        if (service.config().god(god).isEmpty())
            return deny(player, god, place, "unknown_god", "Unknown god '" + god + "'");
        boolean offered = service.speak(player, god);
        log("open", player, god, place, offered ? "offered" : "no_offer");
        return offered;
    }

    private static MutableComponent menu(String title, List<God> gods)
    {
        MutableComponent line = Component.literal(title);
        for (God god : gods)
            line.append(" ").append(Component.literal("[" + god.def().name() + "]").withStyle(style -> style.withColor(GodsService.color(god))
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/god approach " + god.id()))));
        return line.withStyle(ChatFormatting.GRAY);
    }

    private static boolean deny(ServerPlayer player, String god, GlobalPos place, String reason, String message)
    {
        log("denied", player, god, place, reason);
        return GodsService.fail(player, message);
    }

    private static void log(String event, ServerPlayer player, String god, GlobalPos place, String detail)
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
