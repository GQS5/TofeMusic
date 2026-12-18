package com.tofemusic.command.bukkit;

import com.tofemusic.core.command.CommandInvocation;
import com.tofemusic.core.command.CompletionRequest;
import com.tofemusic.core.command.DispatchResult;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * The live Bukkit command object for one module command. It holds no spec
 * state: execution and completion are routed back through the registry, so a
 * module update never needs the command re-registered.
 */
final class DynamicModuleCommand extends Command {

    private final Function<CommandInvocation, DispatchResult> dispatcher;
    private final Function<CompletionRequest, List<String>> completer;
    private final Logger logger;

    DynamicModuleCommand(String name, String description, String usage, String permission,
                         Function<CommandInvocation, DispatchResult> dispatcher,
                         Function<CompletionRequest, List<String>> completer, Logger logger) {
        super(name, description, usage, List.of());
        this.dispatcher = dispatcher;
        this.completer = completer;
        this.logger = logger;
        setPermission(permission == null || permission.isBlank() ? null : permission);
    }

    @Override
    public boolean execute(CommandSender sender, String commandLabel, String[] args) {
        DispatchResult result = dispatcher.apply(new CommandInvocation(getName(), List.of(args),
                new BukkitCommandSource(sender)));
        if (result == DispatchResult.FAILED) {
            logger.warning("TofeMusic: command /" + getName() + " failed for " + sender.getName()
                    + " (see the previous log entry)");
        }
        return result == DispatchResult.EXECUTED;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
        try {
            return completer.apply(new CompletionRequest(getName(), List.of(args),
                    new BukkitCommandSource(sender)));
        } catch (RuntimeException e) {
            // A completion failure must never break the client or the command.
            return List.of();
        }
    }
}
