package com.tofemusic.core;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.core.command.CommandRegistry;
import com.tofemusic.core.command.ModuleCommandRegistry;
import com.tofemusic.core.config.CoreConfig;
import com.tofemusic.core.config.ModuleConfigurationException;
import com.tofemusic.core.engine.MusicEngineService;
import com.tofemusic.core.engine.NativeMusicEngineService;
import com.tofemusic.core.listener.ListenerRegistrar;
import com.tofemusic.core.mode.ModuleSelection;
import com.tofemusic.core.mode.MusicMode;
import com.tofemusic.core.module.ModuleDescriptor;
import com.tofemusic.core.module.ModuleException;
import com.tofemusic.core.module.ModuleFactory;
import com.tofemusic.core.module.ModuleFailure;
import com.tofemusic.core.module.ModuleManager;
import com.tofemusic.core.module.ModuleStartupException;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.core.storage.StorageManager;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.playback.FadeManager;

import java.io.IOException;
import java.nio.file.Path;
import java.util.logging.Logger;

/**
 * The composition root of the modular architecture: owns storage, the service
 * bus, the command integration point, the engine facade and the module
 * manager, and runs their lifecycle as one unit.
 *
 * <p>It contains no Individual or Group logic - those are modules registered by
 * the plugin. Starting is all-or-nothing: a configuration error is reported
 * before anything is allocated, and a module failure shuts the partial core
 * down before the plugin disables itself.</p>
 */
public final class TofeCore implements AutoCloseable {

    private final CoreConfig config;
    private final Path dataFolder;
    private final Logger logger;
    private final StorageManager storage;
    private final ServiceRegistry services = new ServiceRegistry();
    private final CommandRegistry commands;
    private final MusicEngineService engine;
    private final ModuleManager modules;
    private boolean running;

    public TofeCore(CoreConfig config, Path dataFolder, PlatformScheduler scheduler,
                    MusicAPI musicAPI, FadeManager fadeManager, Logger logger) {
        this(config, dataFolder, scheduler, musicAPI, fadeManager, ListenerRegistrar.NONE, logger);
    }

    public TofeCore(CoreConfig config, Path dataFolder, PlatformScheduler scheduler,
                    MusicAPI musicAPI, FadeManager fadeManager, ListenerRegistrar listeners,
                    Logger logger) {
        this.config = config;
        this.dataFolder = dataFolder;
        this.logger = logger;
        this.storage = new StorageManager(dataFolder.resolve(config.storageDirectory()), logger);
        this.commands = new ModuleCommandRegistry(error -> logger.log(
                java.util.logging.Level.WARNING, "TofeMusic: command error", error));
        this.engine = new NativeMusicEngineService(musicAPI, fadeManager);
        this.modules = new ModuleManager(new ModuleEnvironment(config, storage, engine, commands,
                services, scheduler, listeners, logger));
    }

    /**
     * Validates the mode selection, starts storage and enables the selected
     * mode module. Throws before allocating anything on a configuration error.
     */
    public void start() throws ModuleConfigurationException, ModuleStartupException {
        if (running) {
            return;
        }
        MusicMode mode = ModuleSelection.select(config);
        try {
            storage.start();
        } catch (IOException e) {
            storage.close();
            throw new ModuleStartupException(new ModuleFailure(mode.moduleId(),
                    ModuleFailure.Phase.ENABLE, e));
        }
        try {
            modules.enable(mode.moduleId());
            running = true;
        } catch (ModuleException e) {
            modules.shutdownAll();
            storage.close();
            throw new ModuleStartupException(e.failure());
        } catch (IllegalArgumentException unregistered) {
            ModuleFailure failure = new ModuleFailure(mode.moduleId(),
                    ModuleFailure.Phase.ENABLE, unregistered);
            modules.shutdownAll();
            storage.close();
            throw new ModuleStartupException(failure);
        }
        logger.info("TofeMusic core started in " + mode + " mode (storage: "
                + storage.root() + ")");
    }

    /** Registers a module before {@link #start()}. */
    public void register(ModuleDescriptor descriptor, ModuleFactory factory) {
        modules.register(descriptor, factory);
    }

    public boolean isRunning() {
        return running;
    }

    public CoreConfig config() {
        return config;
    }

    public ModuleManager modules() {
        return modules;
    }

    public StorageManager storage() {
        return storage;
    }

    public ServiceRegistry services() {
        return services;
    }

    public CommandRegistry commands() {
        return commands;
    }

    public MusicEngineService engine() {
        return engine;
    }

    /** Releases modules in reverse dependency order, then the storage thread. Idempotent. */
    public void shutdown() {
        modules.shutdownAll();
        storage.close();
        running = false;
    }

    @Override
    public void close() {
        shutdown();
    }
}
