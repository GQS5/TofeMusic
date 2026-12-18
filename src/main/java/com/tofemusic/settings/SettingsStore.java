package com.tofemusic.settings;

import com.tofemusic.storage.PlayerDataCache;

import com.tofemusic.storage.PlayerFiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
    private final PlayerSettings defaults;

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
        this.defaults = PlayerSettings.defaults(this.defaultPageSize, this.defaultOverlayStyle);
        this.settings = new PlayerDataCache<>(ioExecutor,
                this::readFile,
                () -> defaults,
                this::scheduleWrite);
        this.settings.setFailureListener(PlayerFiles.logTo(logger, "settings"));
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
            settings.markScanned();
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
        switch (readFile(playerId)) {
            case PlayerDataCache.LoadResult.Found<PlayerSettings> found -> settings.putLoaded(playerId, found.value());
            case PlayerDataCache.LoadResult.Corrupt<PlayerSettings> bad -> settings.markCorrupt(playerId, bad.reason());
            case PlayerDataCache.LoadResult.Failed<PlayerSettings> error -> settings.markLoadFailed(playerId, error.reason());
            case PlayerDataCache.LoadResult.NotFound<PlayerSettings> ignored -> { }
        }
    }

    private PlayerDataCache.LoadResult<PlayerSettings> readFile(UUID playerId) {
        return PlayerFiles.read(directory.resolve(playerId + ".yml"), SettingsYaml::deserialize);
    }

    private void scheduleWrite(UUID playerId, PlayerSettings value, PlayerDataCache.WriteTicket ticket) {
        Path target = directory.resolve(playerId + ".yml");
        String content = SettingsYaml.serialize(value);
        ioExecutor.execute(() -> settings.runWrite(playerId, ticket,
                mode -> PlayerFiles.write(directory, target, content, mode, logger, "settings")));
    }

    /**
     * The player's settings, or defaults when none are in memory. The defaults
     * are never stored, so reading can not create (and later persist) a record.
     */
    public PlayerSettings getOrCreate(UUID playerId) {
        return settings.getOrDefault(playerId, defaults);
    }

    /** The player's load state (see {@link PlayerDataCache.LoadState}). */
    public PlayerDataCache.LoadState state(UUID playerId) {
        return settings.state(playerId);
    }

    /** How many persistence failures were reported. */
    public long failureCount() {
        return settings.failureCount();
    }

    /** Receives persistence failures in addition to the log. */
    public void setFailureListener(java.util.function.Consumer<PlayerDataCache.PersistenceFailure> listener) {
        java.util.function.Consumer<PlayerDataCache.PersistenceFailure> log = PlayerFiles.logTo(logger, "settings");
        settings.setFailureListener(listener == null ? log : log.andThen(listener));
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

    /** Applies a change and persists it; null when the change was queued behind a load or refused. */
    public PlayerDataCache.MutationResult<PlayerSettings> updateResult(UUID playerId, UnaryOperator<PlayerSettings> change) {
        return settings.mutateResult(playerId, change);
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
        PlayerFiles.flush(ioExecutor, logger, "settings");
    }

    /** Lets queued writes land (up to 10 s), then stops the I/O thread. */
    public void shutdown() {
        PlayerFiles.shutdown(ioExecutor, logger, "settings");
    }
}
