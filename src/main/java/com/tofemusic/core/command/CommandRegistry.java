package com.tofemusic.core.command;

import com.tofemusic.core.module.ModuleId;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Central command integration point. Modules register their commands here and
 * the registry removes them when the owning module is disabled, so no command
 * can outlive its module - in execution, completion or help.
 *
 * <p>Root commands are owned by the core ({@link #RESERVED}). Modules extend a
 * core-owned root by registering <em>branches</em> under it
 * ({@link #BRANCH_ROOTS}); a branch disappears with its module while the root
 * stays available.</p>
 */
public interface CommandRegistry {

    /** Names owned by the plugin's static commands; modules may never take them. */
    Set<String> RESERVED = Set.of("music", "musicdev", "musicdisco", "tofemusic");

    /** Core-owned roots that modules may extend with branches. */
    Set<String> BRANCH_ROOTS = Set.of("music");

    void register(ModuleId owner, CommandSpec spec);

    /** Registers a branch under a core-owned root such as {@code music}. */
    void registerBranch(ModuleId owner, String root, Subcommand branch);

    /** Removes every command and branch registered by the module. */
    void unregisterAll(ModuleId owner);

    /** Removes only the module's branches. */
    void unregisterBranches(ModuleId owner);

    List<CommandSpec> commandsOf(ModuleId owner);

    List<CommandSpec> all();

    Optional<CommandSpec> find(String name);

    /** Every branch registered under a root, across modules. */
    List<Subcommand> branchesOf(String root);

    Optional<Subcommand> branch(String root, String name);

    /** Routes one invocation: sender rule, permissions, subcommand, handler. */
    DispatchResult dispatch(CommandInvocation invocation);

    /**
     * Routes one branch invocation: the first argument names the branch, the
     * rest are handed to it. Returns {@link DispatchResult#UNKNOWN} when no
     * enabled module registered that branch.
     */
    DispatchResult dispatchBranch(CommandInvocation invocation);

    /** Suggestions for the current argument, filtered by permission and prefix. */
    List<String> complete(CompletionRequest request);

    /** Branch-aware completion for a core-owned root. */
    List<String> completeBranch(CompletionRequest request);

    /** Permission-aware help lines for the sender. */
    List<String> help(CommandSource source);

    /** Connects the server command map (or a test backend). */
    void bind(CommandBackend backend);
}
