package com.tofemusic.core.module;

import com.tofemusic.core.command.CommandRegistry;
import com.tofemusic.core.command.CommandSource;
import com.tofemusic.core.command.CommandSpec;
import com.tofemusic.core.command.CompletionRequest;
import com.tofemusic.core.command.ModuleCommands;
import com.tofemusic.core.command.Subcommand;

import java.util.List;
import java.util.function.BooleanSupplier;

/** Owner-scoped view of the command registry handed to one module. */
final class ScopedModuleCommands implements ModuleCommands {

    private final ModuleId owner;
    private final CommandRegistry registry;
    private final BooleanSupplier active;

    ScopedModuleCommands(ModuleId owner, CommandRegistry registry) {
        this(owner, registry, () -> true);
    }

    ScopedModuleCommands(ModuleId owner, CommandRegistry registry, BooleanSupplier active) {
        this.owner = owner;
        this.registry = registry;
        this.active = active;
    }

    @Override
    public void register(CommandSpec spec) {
        requireActive();
        registry.register(owner, spec);
    }

    @Override
    public void registerBranch(String root, Subcommand branch) {
        requireActive();
        registry.registerBranch(owner, root, branch);
    }

    /** A closed module context must not add reachable routes (R-26). Removal stays allowed. */
    private void requireActive() {
        if (!active.getAsBoolean()) {
            throw new IllegalStateException("module " + owner + " is not active; it cannot register commands");
        }
    }

    @Override
    public void unregisterAll() {
        registry.unregisterAll(owner);
    }

    @Override
    public void unregisterBranches() {
        registry.unregisterBranches(owner);
    }

    @Override
    public List<CommandSpec> commands() {
        return registry.commandsOf(owner);
    }

    @Override
    public List<String> complete(CompletionRequest request) {
        return registry.complete(request);
    }

    @Override
    public List<String> help(CommandSource source) {
        return registry.help(source);
    }
}
