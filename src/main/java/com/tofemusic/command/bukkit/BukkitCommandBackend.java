package com.tofemusic.command.bukkit;

import com.tofemusic.core.command.CommandBackend;
import com.tofemusic.core.command.CommandInvocation;
import com.tofemusic.core.command.CommandSpec;
import com.tofemusic.core.command.CommandSyncPlan;
import com.tofemusic.core.command.CompletionRequest;
import com.tofemusic.core.command.DispatchResult;
import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * Keeps the server command map in sync with the core registry.
 *
 * <p>Registration happens on the server thread (the scheduler runs it inline
 * when already there, or queues it on Folia's global region). Each module
 * command is registered under the {@code tofemusic} fallback prefix, so it is
 * reachable as {@code /tofemusic:<name>} and as {@code /<name>} when free.
 * Removal takes it out of the command map and its known-command aliases, then
 * online players get a fresh client command tree.</p>
 *
 * <p>The registry is still the authority for execution, permissions and
 * completion; this class only mirrors availability to the server.</p>
 */
public final class BukkitCommandBackend implements CommandBackend {

    private final Plugin plugin;
    private final PlatformScheduler platform;
    private final Function<CommandInvocation, DispatchResult> dispatcher;
    private final Function<CompletionRequest, List<String>> completer;
    private final Logger logger;
    private final Map<String, DynamicModuleCommand> registered = new LinkedHashMap<>();
    private final Set<String> conflicts = new LinkedHashSet<>();

    private volatile List<CommandSpec> desired = List.of();
    private boolean pending;

    public BukkitCommandBackend(Plugin plugin, PlatformScheduler platform,
                                Function<CommandInvocation, DispatchResult> dispatcher,
                                Function<CompletionRequest, List<String>> completer, Logger logger) {
        this.plugin = plugin;
        this.platform = platform;
        this.dispatcher = dispatcher;
        this.completer = completer;
        this.logger = logger;
    }

    @Override
    public void sync(List<CommandSpec> commands) {
        desired = List.copyOf(commands == null ? List.of() : commands);
        if (pending) {
            return;
        }
        pending = true;
        platform.runOnMain(() -> {
            pending = false;
            apply(desired);
        });
    }

    /** Names taken by another plugin; the module command was skipped. */
    public Set<String> conflicts() {
        return Set.copyOf(conflicts);
    }

    private void apply(List<CommandSpec> commands) {
        Map<String, CommandSpec> wanted = new LinkedHashMap<>();
        for (CommandSpec spec : commands) {
            wanted.put(spec.name(), spec);
        }
        CommandSyncPlan plan = CommandSyncPlan.between(registered.keySet(), wanted.keySet());
        for (String name : plan.removed()) {
            unregister(name);
        }
        for (String name : plan.added()) {
            register(wanted.get(name));
        }
        if (plan.hasChanges()) {
            refreshClientCommandTree();
        }
    }

    private void register(CommandSpec spec) {
        CommandMap commandMap = plugin.getServer().getCommandMap();
        Command existing = commandMap.getCommand(spec.name());
        if (existing != null && !(existing instanceof DynamicModuleCommand)) {
            conflicts.add(spec.name());
            logger.warning("TofeMusic: command '" + spec.name()
                    + "' is already taken by another plugin; the module command was not registered");
            return;
        }
        DynamicModuleCommand command = new DynamicModuleCommand(spec.name(), spec.description(),
                spec.usage(), spec.permission(), dispatcher, completer, logger);
        if (!commandMap.register("tofemusic", command)) {
            // The plain label was taken meanwhile; only /tofemusic:<name> works (R-27).
            logger.warning("TofeMusic: command '" + spec.name() + "' is only reachable as /tofemusic:"
                    + spec.name() + " because another command already uses the plain name");
        }
        registered.put(spec.name(), command);
    }

    private void unregister(String name) {
        DynamicModuleCommand command = registered.remove(name);
        if (command == null) {
            return;
        }
        CommandMap commandMap = plugin.getServer().getCommandMap();
        command.unregister(commandMap);
        commandMap.getKnownCommands().entrySet().removeIf(entry -> entry.getValue() == command);
    }

    /**
     * Resends the command tree to online players. Runs per player on its entity
     * thread on Folia; guarded because older server versions lack the API.
     */
    private void refreshClientCommandTree() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            platform.runOnEntity(player, () -> {
                try {
                    player.updateCommands();
                } catch (RuntimeException | LinkageError unsupported) {
                    // Client tree refresh is best-effort; execution stays server-side.
                }
            });
        }
    }
}
