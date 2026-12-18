package com.tofemusic.core.module;

import com.tofemusic.core.ModuleEnvironment;
import com.tofemusic.core.command.ModuleCommands;
import com.tofemusic.core.config.CoreConfig;
import com.tofemusic.core.engine.MusicEngineService;
import com.tofemusic.core.listener.ListenerRegistrar;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.core.storage.StorageManager;
import com.tofemusic.platform.PlatformScheduler;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

/**
 * One activation of a module. It is the module's only door to core services and
 * the place where everything the module allocates is registered, so the manager
 * can release it exactly once on disable or failure.
 *
 * <p>A context is valid only while the module is enabled. After
 * {@link #close()} it is inactive and registering anything fails.</p>
 */
public final class ModuleContext implements AutoCloseable {

    private final ModuleDescriptor descriptor;
    private final ModuleEnvironment environment;
    private final ModuleResources resources;
    private final ModuleCommands commands;
    private final AtomicBoolean active = new AtomicBoolean(true);

    ModuleContext(ModuleDescriptor descriptor, ModuleEnvironment environment) {
        this.descriptor = descriptor;
        this.environment = environment;
        this.resources = new ModuleResources(descriptor.id(), environment.logger());
        this.commands = new ScopedModuleCommands(descriptor.id(), environment.commands(), active::get);
    }

    public ModuleId id() {
        return descriptor.id();
    }

    public ModuleDescriptor descriptor() {
        return descriptor;
    }

    public boolean isActive() {
        return active.get();
    }

    public ModuleResources resources() {
        return resources;
    }

    public CoreConfig config() {
        return environment.config();
    }

    public Logger logger() {
        return environment.logger();
    }

    /** The shared storage, in production always present. */
    public StorageManager storage() {
        return environment.storage();
    }

    /** The native engine contract, in production always present. */
    public MusicEngineService engine() {
        return environment.engine();
    }

    /** This module's own command surface (never another module's). */
    public ModuleCommands commands() {
        return commands;
    }

    public PlatformScheduler scheduler() {
        return environment.scheduler();
    }

    /** The platform listener seam; track the returned handle as a resource. */
    public ListenerRegistrar listeners() {
        return environment.listeners();
    }

    /** Publishes a service owned by this module; it disappears when the module is disabled. */
    public <T> void provide(Class<T> type, T service) {
        requireActive();
        environment.services().register(descriptor.id(), type, service);
    }

    /** Looks up a service provided by any enabled module. */
    public <T> T require(Class<T> type) {
        return environment.services().require(type);
    }

    public <T> Optional<T> find(Class<T> type) {
        return environment.services().find(type);
    }

    private void requireActive() {
        if (!active.get()) {
            throw new IllegalStateException("Module " + descriptor.id() + " is not active");
        }
    }

    /**
     * Releases everything exactly once: tracked resources in reverse order,
     * then the module's commands and services. Cleanup callbacks can still read
     * the module's own services because the services are removed last.
     */
    @Override
    public void close() {
        if (!active.compareAndSet(true, false)) {
            return;
        }
        resources.close();
        environment.commands().unregisterAll(descriptor.id());
        environment.services().removeAll(descriptor.id());
    }
}
