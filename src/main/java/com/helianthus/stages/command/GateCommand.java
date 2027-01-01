package com.helianthus.stages.command;

import com.helianthus.core.bridge.TeamMatcher;
import com.helianthus.stages.ceremony.StageGate;
import com.helianthus.stages.config.ConfigManager;
import com.helianthus.stages.config.HouseConfig;
import com.helianthus.stages.config.StageConfig;
import com.helianthus.stages.state.HelianthusSavedData;
import com.helianthus.stages.state.HouseReadinessState;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Coordinates;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * /helianthus gate status | ready | unready | unlock | lock | abort | bind | reload | debug.
 * Only status is open to everyone. An FTB Quests command reward runs as the claiming player and reaches operator
 * level 2 only when the reward elevates permissions, so rewards using the other subcommands must enable that.
 * A player can only ready or unready their own house, elevated or not. The console and command blocks may name any house.
 * Stage and house names with characters outside [A-Za-z0-9_.+-] have to be quoted.
 */
final class GateCommand
{
    private GateCommand()
    {
    }

    // Optional arguments are null when left out
    interface Actions<S>
    {
        int reload(S source);

        int status(S source);

        int ready(S source, String house, String stageId, boolean ready);

        int unlock(S source, String stageId, boolean force);

        int lock(S source, String stageId);

        int abort(S source, Coordinates altar);

        int bind(S source, String stageId, Coordinates altar);

        int debug(S source, Coordinates altar);
    }

    static <S> LiteralArgumentBuilder<S> build(Predicate<S> isOperator, Actions<S> actions)
    {
        return GateCommand.<S>literal("gate")
                .then(GateCommand.<S>literal("status").executes(ctx -> actions.status(ctx.getSource())))
                .then(GateCommand.<S>literal("reload").requires(isOperator).executes(ctx -> actions.reload(ctx.getSource())))
                .then(readiness("ready", true, isOperator, actions))
                .then(readiness("unready", false, isOperator, actions))
                .then(GateCommand.<S>literal("unlock").requires(isOperator).then(GateCommand.<S>stage()
                        .executes(ctx -> actions.unlock(ctx.getSource(), text(ctx, "stageId"), false))
                        .then(GateCommand.<S>literal("--force")
                                .executes(ctx -> actions.unlock(ctx.getSource(), text(ctx, "stageId"), true)))))
                .then(GateCommand.<S>literal("lock").requires(isOperator).then(GateCommand.<S>stage()
                        .executes(ctx -> actions.lock(ctx.getSource(), text(ctx, "stageId")))))
                .then(atAltar(GateCommand.<S>literal("abort").requires(isOperator), (ctx, pos) -> actions.abort(ctx.getSource(), pos)))
                .then(GateCommand.<S>literal("bind").requires(isOperator)
                        .then(atAltar(GateCommand.<S>literal("--clear"), (ctx, pos) -> actions.bind(ctx.getSource(), null, pos)))
                        .then(atAltar(GateCommand.<S>stage(), (ctx, pos) -> actions.bind(ctx.getSource(), text(ctx, "stageId"), pos))))
                .then(atAltar(GateCommand.<S>literal("debug").requires(isOperator), (ctx, pos) -> actions.debug(ctx.getSource(), pos)));
    }

    private static <S> LiteralArgumentBuilder<S> readiness(String name, boolean ready, Predicate<S> isOperator, Actions<S> actions)
    {
        return GateCommand.<S>literal(name).requires(isOperator)
                .executes(ctx -> actions.ready(ctx.getSource(), null, null, ready))
                .then(GateCommand.<S>name("house", () -> ConfigManager.getHouses().stream().map(HouseConfig::team))
                        .executes(ctx -> actions.ready(ctx.getSource(), text(ctx, "house"), null, ready))
                        .then(GateCommand.<S>stage()
                                .executes(ctx -> actions.ready(ctx.getSource(), text(ctx, "house"), text(ctx, "stageId"), ready))));
    }

    private interface AltarAction<S>
    {
        int run(CommandContext<S> ctx, Coordinates altar);
    }

    // Adds an optional trailing altar position
    private static <S, T extends ArgumentBuilder<S, T>> T atAltar(T node, AltarAction<S> action)
    {
        return node.executes(ctx -> action.run(ctx, null))
                .then(RequiredArgumentBuilder.<S, Coordinates>argument("altar", BlockPosArgument.blockPos())
                        .executes(ctx -> action.run(ctx, ctx.getArgument("altar", Coordinates.class))));
    }

    private static <S> LiteralArgumentBuilder<S> literal(String name)
    {
        return LiteralArgumentBuilder.literal(name);
    }

    private static <S> RequiredArgumentBuilder<S, String> stage()
    {
        return name("stageId", () -> ConfigManager.getStages().stream().map(StageConfig::id));
    }

    private static <S> RequiredArgumentBuilder<S, String> name(String argument, Supplier<Stream<String>> suggestions)
    {
        return RequiredArgumentBuilder.<S, String>argument(argument, StringArgumentType.string())
                .suggests((ctx, builder) -> {
                    suggestions.get().map(StringArgumentType::escapeIfRequired).forEach(builder::suggest);
                    return builder.buildFuture();
                });
    }

    private static String text(CommandContext<?> ctx, String argument)
    {
        return StringArgumentType.getString(ctx, argument);
    }

    // What an operation did, or why it was refused
    record Result(boolean success, String message)
    {
        static Result ok(String message)
        {
            return new Result(true, message);
        }

        static Result fail(String message)
        {
            return new Result(false, message);
        }
    }

    // Why a player may not change the readiness of a house, or null when it is their own. party is null without one
    static String houseBlocker(List<HouseConfig> houses, boolean housesFileBroken, String party, String house)
    {
        if (housesFileBroken)
            return ConfigManager.HOUSES_FILE + " has errors, an operator has to fix it and run /helianthus gate reload";
        Optional<HouseConfig> target = TeamMatcher.find(houses, HouseConfig::team, house);
        if (house != null && target.isEmpty())
            return "Unknown house '" + house + "'";
        if (party == null)
            return "You are not in a house party";
        Optional<HouseConfig> own = TeamMatcher.find(houses, HouseConfig::team, party);
        if (own.isEmpty())
            return "Your party '" + party + "' is not a house";
        if (house != null && !own.equals(target))
            return "You belong to " + own.get().name() + ", not " + target.get().name();
        return null;
    }

    // Without a stage id the next available stage is used
    static Result setReady(HelianthusSavedData data, List<StageConfig> stages, List<HouseConfig> houses, String house,
                           String stageId, boolean ready, long nowEpochMs)
    {
        Optional<HouseConfig> found = TeamMatcher.find(houses, HouseConfig::team, house);
        if (found.isEmpty())
            return Result.fail("Unknown house '" + house + "'");
        String target = stageId != null ? stageId : StageGate.nextStage(stages, id -> data.getStage(id).unlocked(), null);
        if (target == null)
            return Result.fail("No stage is available");
        if (StageGate.find(stages, target).isEmpty())
            return Result.fail("Unknown stage '" + target + "'");
        if (data.getStage(target).unlocked())
            return Result.fail("Stage '" + target + "' is already unlocked");
        data.setReadiness(target, found.get().team(), new HouseReadinessState(ready, nowEpochMs, HouseReadinessState.VIA_COMMAND));
        return Result.ok(found.get().name() + " is " + (ready ? "ready" : "not ready") + " for stage '" + target + "'");
    }

    // Why a normal unlock is refused, or null when only the ceremony is being skipped
    static String unlockBlocker(HelianthusSavedData data, List<StageConfig> stages, String stageId, Predicate<String> serverHasStage)
    {
        Optional<StageConfig> stage = StageGate.find(stages, stageId);
        if (stage.isEmpty())
            return null;
        String required = stage.get().requiresStage();
        if (required != null && !data.getStage(required).unlocked())
            return "Stage '" + stageId + "' requires stage '" + required + "' first (use --force to override)";
        String quest = StageGate.sealedQuest(stages, stageId, id -> data.getStage(id).unlocked() || serverHasStage.test(id));
        return quest.isEmpty() ? null : "Stage '" + stageId + "' is sealed by quest '" + quest + "' (use --force to override)";
    }

    // Stages that depend on the locked one keep their own state
    static Result lock(HelianthusSavedData data, List<StageConfig> stages, String stageId, Consumer<String> removeAStage)
    {
        Optional<StageConfig> stage = StageGate.find(stages, stageId);
        if (stage.isEmpty())
            return Result.fail("Unknown stage '" + stageId + "'");
        if (!data.getStage(stageId).unlocked())
            return Result.fail("Stage '" + stageId + "' is not unlocked");
        data.lockStage(stageId);
        removeAStage.accept(stage.get().astagesStage());
        return Result.ok("Locked stage '" + stageId + "'");
    }

    static Result bind(HelianthusSavedData data, List<StageConfig> stages, String altarKey, String stageId)
    {
        if (stageId != null && StageGate.find(stages, stageId).isEmpty())
            return Result.fail("Unknown stage '" + stageId + "'");
        data.bind(altarKey, stageId);
        return Result.ok(stageId == null ? "Cleared the binding of altar " + altarKey : "Bound altar " + altarKey + " to stage '" + stageId + "'");
    }
}
