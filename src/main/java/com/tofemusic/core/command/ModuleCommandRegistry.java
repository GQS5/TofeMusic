package com.tofemusic.core.command;

import com.tofemusic.core.module.ModuleId;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * In-memory {@link CommandRegistry}. It owns availability: a command exists
 * only while its module is enabled, and dispatch, completion and help all read
 * the same map. Every mutation pushes the full set to the bound
 * {@link CommandBackend} outside the registry lock.
 *
 * <p>Branches extend a core-owned root (e.g. {@code /music}); they share the
 * same ownership map, so disabling a module removes both its root commands and
 * its branches in one step.</p>
 */
public final class ModuleCommandRegistry implements CommandRegistry {

    private static final int MAX_SUGGESTIONS = 50;

    private final Object lock = new Object();
    private final Map<String, Registration> commands = new LinkedHashMap<>();
    private final Map<String, Map<String, BranchRegistration>> branches = new LinkedHashMap<>();
    private final Set<String> reserved;
    private final Consumer<Throwable> errorReporter;
    private CommandBackend backend;

    public ModuleCommandRegistry() {
        this(RESERVED, error -> {
        });
    }

    public ModuleCommandRegistry(Consumer<Throwable> errorReporter) {
        this(RESERVED, errorReporter);
    }

    public ModuleCommandRegistry(Set<String> reserved, Consumer<Throwable> errorReporter) {
        this.reserved = reserved == null ? RESERVED : Set.copyOf(reserved);
        this.errorReporter = errorReporter == null ? error -> {
        } : errorReporter;
    }

    // ------------------------------------------------------------------
    // Registration
    // ------------------------------------------------------------------

    @Override
    public void register(ModuleId owner, CommandSpec spec) {
        if (owner == null || spec == null) {
            throw new IllegalArgumentException("owner and spec are required");
        }
        if (reserved.contains(spec.name())) {
            throw new IllegalStateException("Command '" + spec.name() + "' is reserved by the core; "
                    + "module " + owner + " cannot register it");
        }
        synchronized (lock) {
            Registration existing = commands.get(spec.name());
            if (existing != null) {
                throw new IllegalStateException("Command '" + spec.name()
                        + "' is already registered by module " + existing.owner()
                        + "; module " + owner + " cannot register it");
            }
            commands.put(spec.name(), new Registration(owner, spec));
        }
        sync();
    }

    @Override
    public void registerBranch(ModuleId owner, String root, Subcommand branch) {
        if (owner == null || branch == null) {
            throw new IllegalArgumentException("owner and branch are required");
        }
        String normalizedRoot = root == null ? "" : root.toLowerCase(Locale.ROOT).trim();
        if (!BRANCH_ROOTS.contains(normalizedRoot)) {
            throw new IllegalStateException("Command root '/" + root + "' is not a core-owned root; "
                    + "module " + owner + " cannot extend it (allowed: " + BRANCH_ROOTS + ")");
        }
        synchronized (lock) {
            Map<String, BranchRegistration> rootBranches = branches.computeIfAbsent(
                    normalizedRoot, ignored -> new LinkedHashMap<>());
            BranchRegistration existing = rootBranches.get(branch.name());
            if (existing != null) {
                throw new IllegalStateException("Subcommand '/" + normalizedRoot + " "
                        + branch.name() + "' is already registered by module " + existing.owner()
                        + "; module " + owner + " cannot register it");
            }
            rootBranches.put(branch.name(), new BranchRegistration(owner, branch));
        }
    }

    @Override
    public void unregisterAll(ModuleId owner) {
        if (owner == null) {
            return;
        }
        boolean changed;
        synchronized (lock) {
            changed = commands.values().removeIf(registration -> registration.owner().equals(owner));
            changed |= removeBranchesLocked(owner);
        }
        if (changed) {
            sync();
        }
    }

    @Override
    public void unregisterBranches(ModuleId owner) {
        if (owner == null) {
            return;
        }
        synchronized (lock) {
            removeBranchesLocked(owner);
        }
    }

    private boolean removeBranchesLocked(ModuleId owner) {
        boolean changed = false;
        var iterator = branches.entrySet().iterator();
        while (iterator.hasNext()) {
            Map<String, BranchRegistration> rootBranches = iterator.next().getValue();
            if (rootBranches.values().removeIf(registration -> registration.owner().equals(owner))) {
                changed = true;
            }
            if (rootBranches.isEmpty()) {
                iterator.remove();
            }
        }
        return changed;
    }

    @Override
    public List<CommandSpec> commandsOf(ModuleId owner) {
        synchronized (lock) {
            return commands.values().stream()
                    .filter(registration -> registration.owner().equals(owner))
                    .map(Registration::spec)
                    .toList();
        }
    }

    @Override
    public List<CommandSpec> all() {
        synchronized (lock) {
            return commands.values().stream().map(Registration::spec).toList();
        }
    }

    @Override
    public Optional<CommandSpec> find(String name) {
        if (name == null) {
            return Optional.empty();
        }
        synchronized (lock) {
            Registration registration = commands.get(name.toLowerCase(Locale.ROOT));
            return registration == null ? Optional.empty() : Optional.of(registration.spec());
        }
    }

    @Override
    public List<Subcommand> branchesOf(String root) {
        synchronized (lock) {
            Map<String, BranchRegistration> rootBranches = branches.get(normalize(root));
            return rootBranches == null ? List.of()
                    : rootBranches.values().stream().map(BranchRegistration::branch).toList();
        }
    }

    @Override
    public Optional<Subcommand> branch(String root, String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        synchronized (lock) {
            Map<String, BranchRegistration> rootBranches = branches.get(normalize(root));
            BranchRegistration registration = rootBranches == null ? null
                    : rootBranches.get(name.toLowerCase(Locale.ROOT));
            return registration == null ? Optional.empty() : Optional.of(registration.branch());
        }
    }

    public int size() {
        synchronized (lock) {
            return commands.size();
        }
    }

    public int branchCount() {
        synchronized (lock) {
            return branches.values().stream().mapToInt(Map::size).sum();
        }
    }

    // ------------------------------------------------------------------
    // Execution
    // ------------------------------------------------------------------

    @Override
    public DispatchResult dispatch(CommandInvocation invocation) {
        if (invocation == null) {
            return DispatchResult.UNKNOWN;
        }
        CommandSpec spec;
        synchronized (lock) {
            Registration registration = commands.get(invocation.label());
            spec = registration == null ? null : registration.spec();
        }
        if (spec == null) {
            return DispatchResult.UNKNOWN;
        }
        CommandSource source = invocation.source();
        if (!spec.senderRequirement().accepts(source)) {
            return DispatchResult.WRONG_SENDER;
        }
        if (!Permissions.has(source, spec.permission())) {
            return DispatchResult.NO_PERMISSION;
        }
        Subcommand subcommand = spec.subcommand(invocation.argument(0)).orElse(null);
        if (subcommand != null) {
            if (!Permissions.has(source, subcommand.permission())) {
                return DispatchResult.NO_PERMISSION;
            }
            // The subcommand handler sees its own arguments, without the subcommand token.
            CommandInvocation subInvocation = new CommandInvocation(invocation.label(),
                    invocation.arguments().subList(1, invocation.arguments().size()), source);
            return run(subcommand.handler(), subInvocation);
        }
        return run(spec.handler(), invocation);
    }

    @Override
    public DispatchResult dispatchBranch(CommandInvocation invocation) {
        if (invocation == null || invocation.arguments().isEmpty()) {
            return DispatchResult.UNKNOWN;
        }
        BranchRegistration registration;
        synchronized (lock) {
            Map<String, BranchRegistration> rootBranches = branches.get(invocation.label());
            registration = rootBranches == null ? null
                    : rootBranches.get(invocation.argument(0).toLowerCase(Locale.ROOT));
        }
        if (registration == null) {
            return DispatchResult.UNKNOWN;
        }
        CommandSource source = invocation.source();
        if (!Permissions.has(source, registration.branch().permission())) {
            return DispatchResult.NO_PERMISSION;
        }
        CommandInvocation subInvocation = new CommandInvocation(invocation.label(),
                invocation.arguments().subList(1, invocation.arguments().size()), source);
        return run(registration.branch().handler(), subInvocation);
    }

    private DispatchResult run(CommandSpec.Handler handler, CommandInvocation invocation) {
        try {
            handler.execute(invocation);
            return DispatchResult.EXECUTED;
        } catch (RuntimeException e) {
            errorReporter.accept(e);
            return DispatchResult.FAILED;
        }
    }

    // ------------------------------------------------------------------
    // Completion
    // ------------------------------------------------------------------

    @Override
    public List<String> complete(CompletionRequest request) {
        if (request == null) {
            return List.of();
        }
        CommandSpec spec;
        synchronized (lock) {
            Registration registration = commands.get(request.label());
            spec = registration == null ? null : registration.spec();
        }
        if (spec == null
                || !spec.senderRequirement().accepts(request.source())
                || !Permissions.has(request.source(), spec.permission())) {
            return List.of();
        }

        List<String> candidates = new ArrayList<>();
        List<String> arguments = request.arguments();
        if (arguments.size() <= 1) {
            for (Subcommand subcommand : spec.subcommands()) {
                if (Permissions.has(request.source(), subcommand.permission())) {
                    candidates.add(subcommand.name());
                }
            }
            candidates.addAll(safeComplete(spec.completer(), request));
        } else {
            Subcommand subcommand = spec.subcommand(arguments.get(0)).orElse(null);
            if (subcommand != null) {
                if (!Permissions.has(request.source(), subcommand.permission())) {
                    return List.of();
                }
                candidates.addAll(safeComplete(subcommand.completer(), request.afterFirstArgument()));
            } else {
                candidates.addAll(safeComplete(spec.completer(), request));
            }
        }
        return filter(candidates, request.current());
    }

    @Override
    public List<String> completeBranch(CompletionRequest request) {
        if (request == null) {
            return List.of();
        }
        if (request.arguments().size() <= 1) {
            List<String> names = new ArrayList<>();
            synchronized (lock) {
                Map<String, BranchRegistration> rootBranches = branches.get(request.label());
                if (rootBranches != null) {
                    for (BranchRegistration registration : rootBranches.values()) {
                        if (Permissions.has(request.source(), registration.branch().permission())) {
                            names.add(registration.branch().name());
                        }
                    }
                }
            }
            return filter(names, request.current());
        }
        BranchRegistration registration;
        synchronized (lock) {
            Map<String, BranchRegistration> rootBranches = branches.get(request.label());
            registration = rootBranches == null ? null
                    : rootBranches.get(request.arguments().get(0).toLowerCase(Locale.ROOT));
        }
        if (registration == null || !Permissions.has(request.source(), registration.branch().permission())) {
            return List.of();
        }
        return filter(safeComplete(registration.branch().completer(), request.afterFirstArgument()),
                request.current());
    }

    private static List<String> safeComplete(CommandCompleter completer, CompletionRequest request) {
        if (completer == null) {
            return List.of();
        }
        try {
            List<String> result = completer.complete(request);
            return result == null ? List.of() : result;
        } catch (RuntimeException broken) {
            // A broken completer must never break the command or the client.
            return List.of();
        }
    }

    /** Case-insensitive prefix filter, de-duplicated, sorted and capped. */
    private static List<String> filter(Collection<String> candidates, String prefix) {
        String needle = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        Set<String> unique = new LinkedHashSet<>();
        candidates.stream()
                .filter(candidate -> candidate != null && !candidate.isBlank())
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .forEach(candidate -> {
                    if (candidate.toLowerCase(Locale.ROOT).startsWith(needle)) {
                        unique.add(candidate);
                    }
                });
        return unique.stream().limit(MAX_SUGGESTIONS).toList();
    }

    // ------------------------------------------------------------------
    // Help
    // ------------------------------------------------------------------

    @Override
    public List<String> help(CommandSource source) {
        return CommandHelpFormatter.format(all(), source);
    }

    // ------------------------------------------------------------------
    // Backend
    // ------------------------------------------------------------------

    @Override
    public void bind(CommandBackend backend) {
        synchronized (lock) {
            this.backend = backend;
        }
        sync();
    }

    private void sync() {
        CommandBackend target;
        List<CommandSpec> snapshot;
        synchronized (lock) {
            target = backend;
            if (target == null) {
                return;
            }
            snapshot = commands.values().stream().map(Registration::spec).toList();
        }
        try {
            target.sync(snapshot);
        } catch (RuntimeException e) {
            errorReporter.accept(e);
        }
    }

    private static String normalize(String root) {
        return root == null ? "" : root.toLowerCase(Locale.ROOT).trim();
    }

    private record Registration(ModuleId owner, CommandSpec spec) {
    }

    private record BranchRegistration(ModuleId owner, Subcommand branch) {
    }
}
