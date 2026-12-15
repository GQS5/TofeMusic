package com.tofemusic.settings;

import com.tofemusic.storage.PlayerDataCache;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;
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
 * <p>The in-memory map is an evictable {@link PlayerDataCache}: a player's
 * data is unloaded on quit and transparently reloaded from disk on the next
 * access, so a long-running network does not keep every player ever seen in
 * memory.</p>
 */
public final class SettingsStore {

    private final Path directory;
    private final ExecutorService ioExecutor;
    private final Logger logger;
    private final int defaultPageSize;
    private final OverlayStyle defaultOverlayStyle;
    private final PlayerDataCache<PlayerSettings> settings;

    public SettingsStore(Path directory, Logger logger, int defaultPageSize) {
        this(directory, logger, defaultPageSize, OverlayStyle.BOSSBAR);
    }

    public SettingsStore(Path directory, Logger logger, int defaultPageSize, OverlayStyle defaultOverlayStyle) {
        this.directory = directory;
        this.logger = logger;
        this.defaultPageSize = Math.max(1, defaultPageSize);
        this.defaultOverlayStyle = defaultOverlayStyle == null ? OverlayStyle.BOSSBAR : defaultOverlayStyle;
        this.ioExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "TofeMusic-SettingsIO");
            thread.setDaemon(true);
            return thread;
        });
        this.settings = new PlayerDataCache<>(ioExecutor,
                this::readFile,
                () -> PlayerSettings.defaults(this.defaultPageSize, this.defaultOverlayStyle),
                this::scheduleWrite);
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
        PlayerSettings loaded = readFile(playerId);
        if (loaded != null) {
            settings.putLoaded(playerId, loaded);
        }
    }

    private PlayerSettings readFile(UUID playerId) {
        Path path = directory.resolve(playerId + ".yml");
        if (!Files.isRegularFile(path)) {
            return null;
        }
        try {
            String content = Files.readString(path, StandardCharsets.UTF_8);
            return SettingsYaml.deserialize(content);
        } catch (SettingsFormatException | IOException e) {
            logger.log(Level.WARNING, "TofeMusic: skipping unreadable settings file "
                    + path.getFileName() + ": " + (e.getMessage() == null ? e : e.getMessage()));
            return null;
        }
    }

    private void scheduleWrite(UUID playerId, PlayerSettings value) {
        Path target = directory.resolve(playerId + ".yml");
        String content = SettingsYaml.serialize(value);
        ioExecutor.execute(() -> writeFile(target, content));
    }

    /** The player's settings, or defaults when never seen. */
    public PlayerSettings getOrCreate(UUID playerId) {
        if (playerId == null) {
            return PlayerSettings.defaults(defaultPageSize, defaultOverlayStyle);
        }
        return settings.getOrStore(playerId, PlayerSettings.defaults(defaultPageSize, defaultOverlayStyle));
    }

    /** The player's stored settings, or null when the player has no record in memory. */
    public PlayerSettings get(UUID playerId) {
        return playerId == null ? null : settings.peek(playerId);
    }

    public boolean contains(UUID playerId) {
        return playerId != null && settings.contains(playerId);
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
    }

    /** Applies a change to the player's settings and persists the result. */
    public PlayerSettings update(UUID playerId, UnaryOperator<PlayerSettings> change) {
        if (playerId == null) {
            return null;
        }
        return settings.mutate(playerId, change);
    }

    /** Loads the player's data into memory (called on join). */
    public void preload(UUID playerId) {
        settings.preload(playerId);
    }

    /** Drops the player's in-memory data after all pending work landed (called on quit). */
    public void unload(UUID playerId) {
        settings.unload(playerId);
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
