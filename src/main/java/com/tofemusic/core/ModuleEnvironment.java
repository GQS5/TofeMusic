package com.tofemusic.core;

import com.tofemusic.core.command.CommandRegistry;
import com.tofemusic.core.config.CoreConfig;
import com.tofemusic.core.engine.MusicEngineService;
import com.tofemusic.core.listener.ListenerRegistrar;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.core.storage.StorageManager;
import com.tofemusic.platform.PlatformScheduler;

import java.util.Objects;
import java.util.logging.Logger;

/**
 * The shared services every module activation receives. This is the whole
 * surface a module may touch: it never sees the plugin, the engine internals or
 * another module's state.
 *
 * <p>{@code storage}, {@code engine} and {@code scheduler} are always present
 * in production; focused unit tests may leave the ones they do not exercise
 * null. {@code listeners} defaults to a no-op registrar.</p>
 */
public record ModuleEnvironment(
        CoreConfig config,
        StorageManager storage,
        MusicEngineService engine,
        CommandRegistry commands,
        ServiceRegistry services,
        PlatformScheduler scheduler,
        ListenerRegistrar listeners,
        Logger logger) {

    public ModuleEnvironment {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(commands, "commands");
        Objects.requireNonNull(services, "services");
        Objects.requireNonNull(logger, "logger");
        if (listeners == null) {
            listeners = ListenerRegistrar.NONE;
        }
    }

    public ModuleEnvironment(CoreConfig config, StorageManager storage, MusicEngineService engine,
                             CommandRegistry commands, ServiceRegistry services,
                             PlatformScheduler scheduler, Logger logger) {
        this(config, storage, engine, commands, services, scheduler, ListenerRegistrar.NONE, logger);
    }
}
