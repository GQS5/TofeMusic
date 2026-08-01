package com.tofemusic.settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Per-player persistence for settings, mirroring the favorites/stats stores.
 * Each player's settings live in {@code settings/<uuid>.yml} under the plugin
 * data folder. All filesystem I/O happens on a single daemon I/O thread
 * ({@code TofeMusic-SettingsIO}) so neither the plugin main thread nor any
 * entity thread ever blocks on disk. Writes are atomic (temp file +
 * {@code ATOMIC_MOVE}) and queued in order; in-memory state is the read source
 * of truth and is updated synchronously before a write is queued.
 *
 * <p>Because {@link PlayerSettings} is immutable, the map holds the latest
 * snapshot per player; the {@link SettingsService} computes a new snapshot and
 * calls {@link #put(UUID, PlayerSettings)}. New players start from defaults
 * with the server-configured page size.
 */
public final class SettingsStore {

    private final Path directory;
    private final ExecutorService ioExecutor;
    private final Logger logger;
    private final int defaultPageSize;
    private final ConcurrentHashMap<UUID, PlayerSettings> settings = new ConcurrentHashMap<>();

    public SettingsStore(Path directory, Logger logger, int defaultPageSize) {
        this.directory = directory;
        this.logger = logger;
        this.defaultPageSize = Math.max(1, defaultPageSize);
        this.ioExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "TofeMusic-SettingsIO");
            thread.setDaemon(true);
            return thread;
        });
    }

    /** Synchronous load of every settings file. Called once at enable time. */
    public void loadAll() {
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            logger.log(Level.SEVERE, "TofeMusic: could not create settings directory: " + directory, e);
            return;
        }
        try (var stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".yml"))
                    .forEach(this::loadFile);
        } catch (IOException e) {
            logger.log(Level.WARNING, "TofeMusic: failed to scan settings directory: " + directory, e);
        }
        logger.info("TofeMusic: loaded settings for " + settings.size() + " player(s) from " + directory);
    }

    private void loadFile(Path path) {
        String fileName = path.getFileName().toString();
        String base = fileName.substring(0, fileName.length() - 4);
        UUID playerId;
        try {
            playerId = UUID.fromString(base);
        } catch (IllegalArgumentException e) {
            logger.warning("TofeMusic: skipping non-player settings file " + fileName);
            return;
        }
        try {
            String content = Files.readString(path, StandardCharsets.UTF_8);
            settings.put(playerId, SettingsYaml.deserialize(content));
        } catch (SettingsFormatException | IOException e) {
            logger.log(Level.WARNING, "TofeMusic: skipping unreadable settings file " + fileName + ": "
                    + (e.getMessage() == null ? e : e.getMessage()));
        }
    }

    /** The player's settings, or defaults when never seen. */
    public PlayerSettings getOrCreate(UUID playerId) {
        if (playerId == null) {
            return PlayerSettings.defaults(defaultPageSize);
        }
        return settings.computeIfAbsent(playerId, ignored -> PlayerSettings.defaults(defaultPageSize));
    }

    /** The player's stored settings, or null when the player has no record. */
    public PlayerSettings get(UUID playerId) {
        return playerId == null ? null : settings.get(playerId);
    }

    public boolean contains(UUID playerId) {
        return playerId != null && settings.containsKey(playerId);
    }

    public int size() {
        return settings.size();
    }

    /** Replaces the player's settings in memory and queues an atomic write. */
    public void put(UUID playerId, PlayerSettings value) {
        if (playerId == null || value == null) {
            return;
        }
        settings.put(playerId, value);
        Path target = directory.resolve(playerId + ".yml");
        String content = SettingsYaml.serialize(value);
        ioExecutor.execute(() -> writeFile(target, content));
    }

    /** Waits for all queued writes to land. Called on disable. */
    public void flush() {
        try {
            ioExecutor.submit(() -> null).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            logger.log(Level.WARNING, "TofeMusic: timed out flushing settings", e);
        }
    }

    public void shutdown() {
        flush();
        ioExecutor.shutdownNow();
    }

    private void writeFile(Path target, String content) {
        try {
            Files.createDirectories(directory);
            Path temp = directory.resolve(target.getFileName() + ".tmp." + System.nanoTime());
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            logger.log(Level.WARNING, "TofeMusic: failed to save settings file " + target, e);
        }
    }
}
