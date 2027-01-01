package com.helianthus.gods.command;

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
import java.util.function.Supplier;
import java.util.stream.Stream;

// /god: accept, decline, status and approach for players, bind, unbind, reload and debug for operators.
// speak is for everyone, or only for operators while the gods need an altar. The menu of an altar runs approach.
public final class GodCommand
{
    private static final int OPERATOR_LEVEL = 2;
    private static final double BIND_REACH = 6;

    private GodCommand()
    {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, GodsService service, GodShrines shrines, Supplier<Path> directory)
    {
        dispatcher.register(Commands.literal("god")
                .then(Commands.literal("speak").then(god(service)
                        .executes(ctx -> result(shrines.speakByCommand(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "god"),
                                isOperator(ctx.getSource()))))))
                .then(Commands.literal("approach").then(god(service)
                        .executes(ctx -> result(shrines.approach(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "god"))))))
                .then(Commands.literal("bind").requires(GodCommand::isOperator).then(god(service, GodShrines.ANY)
                        .executes(ctx -> bind(ctx, service, shrines, lookedAt(ctx.getSource())))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> bind(ctx, service, shrines, BlockPosArgument.getLoadedBlockPos(ctx, "pos"))))))
                .then(Commands.literal("unbind").requires(GodCommand::isOperator)
                        .executes(ctx -> unbind(ctx.getSource(), lookedAt(ctx.getSource())))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> unbind(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos")))))
                .then(Commands.literal("accept").then(word("offer")
                        .executes(ctx -> result(service.accept(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "offer"))))))
                .then(Commands.literal("decline").then(word("offer")
                        .executes(ctx -> result(service.decline(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "offer"))))))
                .then(Commands.literal("status")
                        .executes(ctx -> send(ctx.getSource(), service.statusLines(ctx.getSource().getPlayerOrException()))))
                .then(Commands.literal("debug").requires(GodCommand::isOperator)
                        .executes(ctx -> send(ctx.getSource(), service.debugLines(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> send(ctx.getSource(), service.debugLines(EntityArgument.getPlayer(ctx, "player"))))))
                .then(Commands.literal("reload").requires(GodCommand::isOperator)
                        .executes(ctx -> reload(ctx.getSource(), service, directory.get()))));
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

    private static int bind(CommandContext<CommandSourceStack> ctx, GodsService service, GodShrines shrines, BlockPos pos)
    {
        CommandSourceStack source = ctx.getSource();
        String god = StringArgumentType.getString(ctx, "god");
        if (!god.equals(GodShrines.ANY) && service.config().god(god).isEmpty())
            return fail(source, "Unknown god '" + god + "'");
        if (pos == null || source.getLevel().getBlockState(pos).isAir())
            return fail(source, "Look at a block or give its position");
        shrines.bind(source.getLevel(), pos, god, source.getTextName());
        source.sendSuccess(() -> Component.literal("Bound " + pos.toShortString() + " to " + god), true);
        return 1;
    }

    private static int unbind(CommandSourceStack source, BlockPos pos)
    {
        if (pos == null)
            return fail(source, "Look at a block or give its position");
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

    private static RequiredArgumentBuilder<CommandSourceStack, String> god(GodsService service, String... extra)
    {
        return word("god").suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                Stream.concat(Stream.of(extra), service.config().gods().stream().map(god -> god.id())), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> word(String name)
    {
        return Commands.argument(name, StringArgumentType.word());
    }

    private static boolean isOperator(CommandSourceStack source)
    {
        return source.hasPermission(OPERATOR_LEVEL);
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
