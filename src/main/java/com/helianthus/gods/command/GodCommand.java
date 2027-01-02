package com.helianthus.gods.command;

import com.helianthus.gods.DebtTransfers;
import com.helianthus.gods.GlobalRequests;
import com.helianthus.gods.GodShrines;
import com.helianthus.gods.GodsService;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

// /god: accept, decline, absorb, status and stats for players, bind, unbind, global, reload and debug for operators.
// speak is for everyone, or only for operators while the gods need an altar.
public final class GodCommand
{
    private static final double BIND_REACH = 6;

    private GodCommand()
    {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, GodsService service, GodShrines shrines, GlobalRequests requests,
                                DebtTransfers transfers, Supplier<Path> directory)
    {
        dispatcher.register(Commands.literal("god")
                .then(Commands.literal("speak").then(god(service)
                        .executes(ctx -> result(shrines.speakByCommand(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "god"),
                                isOperator(ctx.getSource()))))))
                .then(Commands.literal("bind").requires(GodCommand::isOperator).then(god(service)
                        .executes(ctx -> bind(ctx, shrines, lookedAt(ctx.getSource())))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> bind(ctx, shrines, BlockPosArgument.getLoadedBlockPos(ctx, "pos"))))))
                .then(Commands.literal("unbind").requires(GodCommand::isOperator)
                        .executes(ctx -> unbind(ctx.getSource(), lookedAt(ctx.getSource())))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> unbind(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos")))))
                .then(Commands.literal("accept").then(word("offer")
                        .executes(ctx -> result(service.accept(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "offer"))))))
                .then(Commands.literal("decline").then(word("offer")
                        .executes(ctx -> result(service.decline(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "offer"))))))
                .then(Commands.literal("absorb")
                        .then(Commands.literal("accept").then(word("request").executes(ctx -> absorb(ctx, transfers, true))))
                        .then(Commands.literal("decline").then(word("request").executes(ctx -> absorb(ctx, transfers, false)))))
                .then(Commands.literal("status")
                        .executes(ctx -> send(ctx.getSource(), service.statusLines(ctx.getSource().getPlayerOrException()))))
                .then(Commands.literal("stats")
                        .executes(ctx -> send(ctx.getSource(), service.statsLines(ctx.getSource().getServer()))))
                .then(Commands.literal("debug").requires(GodCommand::isOperator)
                        .executes(ctx -> send(ctx.getSource(), service.debugLines(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> send(ctx.getSource(), service.debugLines(EntityArgument.getPlayer(ctx, "player"))))))
                .then(Commands.literal("global").requires(GodCommand::isOperator)
                        .then(Commands.literal("trigger")
                                .executes(ctx -> trigger(ctx.getSource(), requests, null))
                                .then(god(service).executes(ctx -> trigger(ctx.getSource(), requests, StringArgumentType.getString(ctx, "god")))))
                        .then(Commands.literal("status").executes(ctx -> send(ctx.getSource(), requests.statusLines(ctx.getSource().getServer()))))
                        .then(Commands.literal("clear").executes(ctx -> clear(ctx.getSource(), requests))))
                .then(Commands.literal("reload").requires(GodCommand::isOperator)
                        .executes(ctx -> reload(ctx.getSource(), service, directory.get()))));
    }

    private static int absorb(CommandContext<CommandSourceStack> ctx, DebtTransfers transfers, boolean accepted) throws CommandSyntaxException
    {
        return result(transfers.answer(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "request"), accepted,
                ctx.getSource().getServer().getPlayerList()::getPlayer));
    }

    private static int reload(CommandSourceStack source, GodsService service, Path directory)
    {
        List<String> errors = service.reload(directory);
        if (errors.isEmpty())
        {
            source.getServer().getPlayerList().getPlayers().forEach(service::refreshScreen);
            source.sendSuccess(() -> Component.literal("Reloaded " + service.config().gods().size() + " god(s)"), true);
            return 1;
        }
        source.sendFailure(Component.literal("Reload found " + errors.size() + " error(s), the previous config stays active:"));
        errors.forEach(error -> source.sendFailure(Component.literal(" - " + error)));
        return 0;
    }

    private static int trigger(CommandSourceStack source, GlobalRequests requests, String god)
    {
        Optional<String> error = requests.trigger(source.getServer(), god, source.getTextName());
        if (error.isPresent())
            return fail(source, error.get());
        source.sendSuccess(() -> Component.literal("Started a global request"), true);
        return 1;
    }

    private static int clear(CommandSourceStack source, GlobalRequests requests)
    {
        if (!requests.clear(source.getServer(), source.getTextName()))
            return fail(source, "No global request is running");
        source.sendSuccess(() -> Component.literal("Cleared the global request"), true);
        return 1;
    }

    private static int bind(CommandContext<CommandSourceStack> ctx, GodShrines shrines, BlockPos pos)
    {
        CommandSourceStack source = ctx.getSource();
        String god = StringArgumentType.getString(ctx, "god");
        if (pos == null)
            return fail(source, "Look at a Godly Altar or give its position");
        Optional<String> error = shrines.bind(source.getLevel(), pos, god, source.getTextName());
        if (error.isPresent())
            return fail(source, error.get());
        source.sendSuccess(() -> Component.literal("Bound " + pos.toShortString() + " to " + god), true);
        return 1;
    }

    private static int unbind(CommandSourceStack source, BlockPos pos)
    {
        if (pos == null)
            return fail(source, "Look at a Godly Altar or give its position");
        if (!GodShrines.unbind(source.getLevel(), pos, source.getTextName()))
            return fail(source, "Nothing is bound at " + pos.toShortString());
        source.sendSuccess(() -> Component.literal("Unbound " + pos.toShortString()), true);
        return 1;
    }

    // Null when the player looks at no block
    private static BlockPos lookedAt(CommandSourceStack source) throws CommandSyntaxException
    {
        HitResult hit = source.getPlayerOrException().pick(BIND_REACH, 1F, false);
        return hit.getType() == HitResult.Type.BLOCK ? ((BlockHitResult) hit).getBlockPos() : null;
    }

    private static int fail(CommandSourceStack source, String message)
    {
        source.sendFailure(Component.literal(message));
        return 0;
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> god(GodsService service)
    {
        return word("god").suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                service.config().gods().stream().map(god -> god.id()), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> word(String name)
    {
        return Commands.argument(name, StringArgumentType.word());
    }

    private static boolean isOperator(CommandSourceStack source)
    {
        return source.hasPermission(GodShrines.OPERATOR_LEVEL);
    }

    private static int send(CommandSourceStack source, List<String> lines)
    {
        lines.forEach(line -> source.sendSuccess(() -> Component.literal(line), false));
        return 1;
    }

    private static int result(boolean success)
    {
        return success ? 1 : 0;
    }
}
