package com.tofemusic.core.command;

import java.util.List;

/**
 * The command surface a module sees: already scoped to that module. A module
 * can only register its own commands (and branches under a core-owned root)
 * and remove its own registrations - there is no owner parameter to point at
 * another module.
 */
public interface ModuleCommands {

    void register(CommandSpec spec);

    /**
     * Adds a branch under a core-owned command root (for example a new
     * {@code /music} subcommand). The module never owns or unregisters the
     * root itself.
     */
    void registerBranch(String root, Subcommand branch);

    /** Removes every command this module registered. */
    void unregisterAll();

    /** Removes every branch this module registered under any root. */
    void unregisterBranches();

    List<CommandSpec> commands();

    List<String> complete(CompletionRequest request);

    List<String> help(CommandSource source);
}
