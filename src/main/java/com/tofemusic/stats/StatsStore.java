package com.tofemusic.stats;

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
 * Per-player persistence for statistics, mirroring the favorites store. Each
 * player's data lives in {@code stats/<uuid>.yml} under the plugin data folder.
 * All filesystem I/O happens on a single daemon I/O thread
 * ({@code TofeMusic-StatsIO}) so neither the plugin main thread nor the
 * playback owner thread ever blocks on disk. Writes are atomic (temp file +
 * {@code ATOMIC_MOVE}) and queued in order; in-memory state is the read source
 * of truth and is always updated synchronously before a write is queued.
 *
 * <p>The store owns the per-player {@link PlayerStatsData} instances; the
 * {@link PlayerStatsTracker} mutates them in response to playback events and
 * calls {@link #save(UUID)} to persist, so the tracker stays a pure consumer.
 */
public final class StatsStore {

    private final Path directory;
    private final ExecutorService ioExecutor;
    private final Logger logger;
    private final ConcurrentHashMap<UUID, PlayerStatsData> data = new ConcurrentHashMap<>();

    public StatsStore(Path directory, Logger logger) {
        this.directory = directory;
        this.logger = logger;
        this.ioExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "TofeMusic-StatsIO");
            thread.setDaemon(true);
            return thread;
        });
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
        try {
            String content = Files.readString(path, StandardCharsets.UTF_8);
            PlayerStatsData loaded = StatsYaml.deserialize(content);
            data.put(playerId, loaded);
        } catch (StatsFormatException | IOException e) {
            logger.log(Level.WARNING, "TofeMusic: skipping unreadable stats file " + fileName + ": "
                    + (e.getMessage() == null ? e : e.getMessage()));
        }
    }

    /** The player's accumulator, creating a fresh empty one if never seen. */
    public PlayerStatsData getOrCreate(UUID playerId) {
        if (playerId == null) {
            return new PlayerStatsData();
        }
        return data.computeIfAbsent(playerId, ignored -> new PlayerStatsData());
    }

    /** The player's accumulator, or null when the player has no recorded data. */
    public PlayerStatsData get(UUID playerId) {
        return playerId == null ? null : data.get(playerId);
    }

    public boolean contains(UUID playerId) {
        return playerId != null && data.containsKey(playerId);
    }

    public int size() {
        return data.size();
    }

    /** Queues an atomic write of the player's current in-memory state. */
    public void save(UUID playerId) {
        if (playerId == null) {
            return;
        }
        PlayerStatsData current = data.get(playerId);
        if (current == null) {
            return;
        }
        Path target = directory.resolve(playerId + ".yml");
        String content = StatsYaml.serialize(current);
        ioExecutor.execute(() -> writeFile(target, content));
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
