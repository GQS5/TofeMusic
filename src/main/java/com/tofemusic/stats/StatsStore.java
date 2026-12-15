package com.tofemusic.stats;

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
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Per-player persistence for statistics, mirroring the favorites store. Each
 * player's data lives in {@code stats/<uuid>.yml} under the plugin data folder.
 * All filesystem I/O happens on a single daemon I/O thread
 * ({@code TofeMusic-StatsIO}) so neither the plugin main thread nor the
 * playback owner thread ever blocks on disk. Writes are atomic (temp file +
 * {@code ATOMIC_MOVE}) and queued in order; in-memory state is the read source
 * of truth and is always updated synchronously before a write is queued.
 *
 * <p>The in-memory map is an evictable {@link PlayerDataCache}: entries are
 * dropped on quit and reloaded on join, and mutations during a reload are
 * queued so no play event is lost.</p>
 */
public final class StatsStore {

    private final Path directory;
    private final ExecutorService ioExecutor;
    private final Logger logger;
    private final PlayerDataCache<PlayerStatsData> data;

    public StatsStore(Path directory, Logger logger) {
        this.directory = directory;
        this.logger = logger;
        this.ioExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "TofeMusic-StatsIO");
            thread.setDaemon(true);
            return thread;
        });
        this.data = new PlayerDataCache<>(ioExecutor,
                this::readFile,
                PlayerStatsData::new,
                this::scheduleSave);
    }

    /** Synchronous load of every stats file. Called once at enable time. */
    public void loadAll() {
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            logger.log(Level.SEVERE, "TofeMusic: could not create stats directory: " + directory, e);
            return;
        }
        try (var stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".yml"))
                    .forEach(this::loadFile);
        } catch (IOException e) {
            logger.log(Level.WARNING, "TofeMusic: failed to scan stats directory: " + directory, e);
        }
        logger.info("TofeMusic: loaded statistics for " + data.size() + " player(s) from " + directory);
    }

    private void loadFile(Path path) {
        String fileName = path.getFileName().toString();
        String base = fileName.substring(0, fileName.length() - 4);
        UUID playerId;
        try {
            playerId = UUID.fromString(base);
        } catch (IllegalArgumentException e) {
            logger.warning("TofeMusic: skipping non-player stats file " + fileName);
            return;
        }
        PlayerStatsData loaded = readFile(playerId);
        if (loaded != null) {
            data.putLoaded(playerId, loaded);
        }
    }

    private PlayerStatsData readFile(UUID playerId) {
        Path path = directory.resolve(playerId + ".yml");
        if (!Files.isRegularFile(path)) {
            return null;
        }
        try {
            String content = Files.readString(path, StandardCharsets.UTF_8);
            return StatsYaml.deserialize(content);
        } catch (StatsFormatException | IOException e) {
            logger.log(Level.WARNING, "TofeMusic: skipping unreadable stats file "
                    + path.getFileName() + ": " + (e.getMessage() == null ? e : e.getMessage()));
            return null;
        }
    }

    private void scheduleSave(UUID playerId, PlayerStatsData value) {
        Path target = directory.resolve(playerId + ".yml");
        ioExecutor.execute(() -> writeFile(target, StatsYaml.serialize(value)));
    }

    /** The player's accumulator, creating a fresh empty one if never seen. */
    public PlayerStatsData getOrCreate(UUID playerId) {
        if (playerId == null) {
            return new PlayerStatsData();
        }
        return data.getOrStore(playerId, new PlayerStatsData());
    }

    /** Applies a change to the player's accumulator and persists the result. */
    public void update(UUID playerId, Consumer<PlayerStatsData> change) {
        if (playerId == null || change == null) {
            return;
        }
        data.mutate(playerId, value -> {
            change.accept(value);
            return value;
        });
    }

    /** The player's accumulator, or null when the player has no recorded data. */
    public PlayerStatsData get(UUID playerId) {
        return playerId == null ? null : data.peek(playerId);
    }

    public boolean contains(UUID playerId) {
        return playerId != null && data.contains(playerId);
    }

    public int size() {
        return data.size();
    }

    /** Queues an atomic write of the player's current in-memory state. */
    public void save(UUID playerId) {
        if (playerId == null) {
            return;
        }
        if (data.contains(playerId) || data.isLoading(playerId)) {
            data.mutate(playerId, value -> value);
        }
    }

    /** Loads the player's data into memory (called on join). */
    public void preload(UUID playerId) {
        data.preload(playerId);
    }

    /** Drops the player's in-memory data after pending work landed (called on quit). */
    public void unload(UUID playerId) {
        data.unload(playerId);
    }

    /** Waits for all queued writes to land. Called on disable. */
    public void flush() {
        try {
            ioExecutor.submit(() -> null).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            logger.log(Level.WARNING, "TofeMusic: timed out flushing stats", e);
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
            logger.log(Level.WARNING, "TofeMusic: failed to save stats file " + target, e);
        }
    }
}
