package com.tofemusic.core.module;

import com.tofemusic.core.ModuleEnvironment;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;

/**
 * Central owner of every module's lifecycle.
 *
 * <ul>
 *   <li>Registration declares metadata + a factory; nothing runs yet.</li>
 *   <li>Enabling activates dependencies first, refuses modules that exclude
 *       each other, and creates a fresh instance every time.</li>
 *   <li>Disabling releases the module context exactly once (resources,
 *       commands, services) and refuses while dependents are enabled.</li>
 *   <li>A failure always cleans up the partial activation, records the
 *       module/phase/cause and leaves the module retryable.</li>
 * </ul>
 *
 * <p>Lifecycle operations are serialized on this manager; a module never
 * enables or disables another module directly.</p>
 */
public final class ModuleManager {

    private final ModuleEnvironment environment;
    private final Map<ModuleId, Entry> modules = new LinkedHashMap<>();
    private final List<ModuleId> activationHistory = new ArrayList<>();
    private boolean shutdown;

    public ModuleManager(ModuleEnvironment environment) {
        this.environment = environment;
    }

    // ------------------------------------------------------------------
    // Registration and queries
    // ------------------------------------------------------------------

    public synchronized void register(ModuleDescriptor descriptor, ModuleFactory factory) {
        if (shutdown) {
            throw new IllegalStateException("Module manager is shut down");
        }
        if (modules.containsKey(descriptor.id())) {
            throw new IllegalStateException("Module already registered: " + descriptor.id());
        }
        modules.put(descriptor.id(), new Entry(descriptor, factory));
    }

    public synchronized ModuleState state(ModuleId id) {
        return require(id).state;
    }

    public synchronized boolean isEnabled(ModuleId id) {
        Entry entry = modules.get(id);
        return entry != null && entry.state == ModuleState.ENABLED;
    }

    public synchronized Optional<TofeModule> module(ModuleId id) {
        Entry entry = modules.get(id);
        return entry == null ? Optional.empty() : Optional.ofNullable(entry.instance);
    }

    public synchronized Optional<ModuleContext> context(ModuleId id) {
        Entry entry = modules.get(id);
        return entry == null ? Optional.empty() : Optional.ofNullable(entry.context);
    }

    public synchronized Optional<ModuleFailure> lastFailure(ModuleId id) {
        Entry entry = modules.get(id);
        return entry == null ? Optional.empty() : Optional.ofNullable(entry.failure);
    }

    public synchronized List<ModuleId> registered() {
        return List.copyOf(modules.keySet());
    }

    public synchronized List<ModuleId> enabled() {
        return modules.values().stream()
                .filter(entry -> entry.state == ModuleState.ENABLED)
                .map(Entry::id)
                .toList();
    }

    /** The order modules actually became enabled in, for diagnostics and tests. */
    public synchronized List<ModuleId> activationHistory() {
        return List.copyOf(activationHistory);
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    public synchronized void enable(ModuleId id) {
        requireRunning();
        Entry entry = require(id);
        try {
            enableRecursive(entry, new LinkedHashSet<>());
        } catch (ModuleException e) {
            if (entry.state != ModuleState.ENABLED && entry.state != ModuleState.FAILED
                    && e.failure().moduleId().equals(id)) {
                entry.state = ModuleState.FAILED;
                entry.failure = e.failure();
            }
            throw e;
        }
    }

    private void enableRecursive(Entry entry, Set<ModuleId> visiting) {
        if (entry.state == ModuleState.ENABLED) {
            return;
        }
        if (!visiting.add(entry.id())) {
            throw new ModuleException(new ModuleFailure(entry.id(), ModuleFailure.Phase.ENABLE,
                    new IllegalStateException("Circular module dependency involving " + entry.id())));
        }
        try {
            for (ModuleId dependencyId : entry.descriptor.dependencies()) {
                Entry dependency = modules.get(dependencyId);
                if (dependency == null) {
                    throw new ModuleException(new ModuleFailure(entry.id(), ModuleFailure.Phase.ENABLE,
                            new IllegalStateException("Missing module dependency " + dependencyId)));
                }
                enableRecursive(dependency, visiting);
            }
        } finally {
            visiting.remove(entry.id());
        }
        checkExclusivity(entry);
        activate(entry);
    }

    private void checkExclusivity(Entry entry) {
        for (Entry other : modules.values()) {
            if (other == entry || other.state != ModuleState.ENABLED) {
                continue;
            }
            if (entry.descriptor.excludes().contains(other.id())
                    || other.descriptor.excludes().contains(entry.id())) {
                throw new ModuleException(new ModuleFailure(entry.id(), ModuleFailure.Phase.ENABLE,
                        new IllegalStateException("Modules " + entry.id() + " and " + other.id()
                                + " cannot run together - enable exactly one of them")));
            }
        }
    }

    private void activate(Entry entry) {
        ModuleContext context = null;
        try {
            context = new ModuleContext(entry.descriptor, environment);
            TofeModule instance = entry.factory.create();
            if (instance == null) {
                throw new IllegalStateException("Factory returned no module for " + entry.id());
            }
            if (!entry.id().equals(instance.descriptor().id())) {
                throw new IllegalStateException("Factory for " + entry.id()
                        + " returned module " + instance.descriptor().id());
            }
            entry.instance = instance;
            entry.context = context;
            instance.onEnable(context);
            entry.state = ModuleState.ENABLED;
            entry.failure = null;
            activationHistory.add(entry.id());
        } catch (Exception | LinkageError e) {
            if (context != null) {
                context.close();
            }
            entry.instance = null;
            entry.context = null;
            entry.state = ModuleState.FAILED;
            entry.failure = new ModuleFailure(entry.id(), ModuleFailure.Phase.ENABLE, e);
            environment.logger().log(Level.SEVERE,
                    "TofeMusic: module " + entry.id() + " failed to enable", e);
            throw new ModuleException(entry.failure);
        }
    }

    public synchronized void disable(ModuleId id) {
        Entry entry = require(id);
        List<ModuleId> dependents = enabledDependents(entry.id());
        if (!dependents.isEmpty()) {
            throw new ModuleException(new ModuleFailure(entry.id(), ModuleFailure.Phase.DISABLE,
                    new IllegalStateException("Enabled modules depend on it: " + dependents)));
        }
        deactivate(entry);
    }

    /**
     * Disables and re-enables a module with a brand-new instance. Refused while
     * dependents are enabled so no consumer keeps a service from a half-reloaded
     * module.
     */
    public synchronized void reload(ModuleId id) {
        requireRunning();
        Entry entry = require(id);
        List<ModuleId> dependents = enabledDependents(entry.id());
        if (!dependents.isEmpty()) {
            throw new ModuleException(new ModuleFailure(entry.id(), ModuleFailure.Phase.RELOAD,
                    new IllegalStateException("Cannot reload while dependents are enabled: " + dependents)));
        }
        deactivate(entry);
        enableRecursive(entry, new LinkedHashSet<>());
    }

    private void deactivate(Entry entry) {
        if (entry.context == null && entry.instance == null) {
            return;
        }
        Throwable disableError = null;
        if (entry.instance != null && entry.context != null) {
            try {
                entry.instance.onDisable(entry.context);
            } catch (Throwable t) {
                disableError = t;
                entry.failure = new ModuleFailure(entry.id(), ModuleFailure.Phase.DISABLE, t);
                environment.logger().log(Level.WARNING,
                        "TofeMusic: module " + entry.id() + " failed while disabling", t);
            }
        }
        if (entry.context != null) {
            entry.context.close();
        }
        entry.instance = null;
        entry.context = null;
        entry.state = disableError == null ? ModuleState.DISABLED : ModuleState.FAILED;
    }

    /** Releases every module in reverse dependency order. Idempotent. */
    public synchronized void shutdownAll() {
        if (shutdown) {
            return;
        }
        shutdown = true;
        List<ModuleId> order = topologicalOrder();
        for (int i = order.size() - 1; i >= 0; i--) {
            Entry entry = modules.get(order.get(i));
            if (entry == null) {
                continue;
            }
            try {
                deactivate(entry);
            } catch (RuntimeException e) {
                environment.logger().log(Level.WARNING,
                        "TofeMusic: module " + entry.id() + " failed during shutdown", e);
            }
        }
        for (Entry entry : modules.values()) {
            if (entry.context != null) {
                entry.context.close();
                entry.context = null;
            }
        }
    }

    public synchronized boolean isShutdown() {
        return shutdown;
    }

    // ------------------------------------------------------------------
    // Graph helpers
    // ------------------------------------------------------------------

    private List<ModuleId> enabledDependents(ModuleId id) {
        List<ModuleId> dependents = new ArrayList<>();
        for (Entry entry : modules.values()) {
            if (entry.state == ModuleState.ENABLED && entry.descriptor.dependencies().contains(id)) {
                dependents.add(entry.id());
            }
        }
        return dependents;
    }

    /** Dependencies-first order of every registered module. */
    public synchronized List<ModuleId> topologicalOrder() {
        List<ModuleId> ordered = new ArrayList<>();
        Set<ModuleId> visited = new HashSet<>();
        Set<ModuleId> visiting = new HashSet<>();
        for (ModuleId id : modules.keySet()) {
            visit(id, visited, visiting, ordered);
        }
        return List.copyOf(ordered);
    }

    private void visit(ModuleId id, Set<ModuleId> visited, Set<ModuleId> visiting, List<ModuleId> ordered) {
        if (visited.contains(id)) {
            return;
        }
        if (!visiting.add(id)) {
            throw new ModuleException(new ModuleFailure(id, ModuleFailure.Phase.ENABLE,
                    new IllegalStateException("Circular module dependency involving " + id)));
        }
        Entry entry = modules.get(id);
        if (entry != null) {
            for (ModuleId dependency : entry.descriptor.dependencies()) {
                visit(dependency, visited, visiting, ordered);
            }
        }
        visiting.remove(id);
        visited.add(id);
        ordered.add(id);
    }

    private Entry require(ModuleId id) {
        Entry entry = modules.get(id);
        if (entry == null) {
            throw new IllegalArgumentException("Unknown module: " + id);
        }
        return entry;
    }

    private void requireRunning() {
        if (shutdown) {
            throw new IllegalStateException("Module manager is shut down");
        }
    }

    private static final class Entry {

        private final ModuleDescriptor descriptor;
        private final ModuleFactory factory;
        private ModuleState state = ModuleState.LOADED;
        private TofeModule instance;
        private ModuleContext context;
        private ModuleFailure failure;

        private Entry(ModuleDescriptor descriptor, ModuleFactory factory) {
            this.descriptor = descriptor;
            this.factory = factory;
        }

        private ModuleId id() {
            return descriptor.id();
        }
    }
}
