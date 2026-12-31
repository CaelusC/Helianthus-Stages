package com.helianthus.gods.command;

import com.helianthus.gods.GodsService;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

// /god: speak, accept, decline and status for players, reload and debug for operators
public final class GodCommand
{
    private static final int OPERATOR_LEVEL = 2;

    private GodCommand()
    {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, GodsService service, Supplier<Path> directory)
    {
        dispatcher.register(Commands.literal("god")
                .then(Commands.literal("speak").then(word("god")
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(service.config().gods().stream().map(god -> god.id()), builder))
                        .executes(ctx -> result(service.speak(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "god"))))))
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
