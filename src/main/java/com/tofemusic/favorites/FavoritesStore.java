package com.tofemusic.favorites;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Per-player persistence for favorites. Each player's favorites live in
 * {@code favorites/<uuid>.yml} under the plugin data folder, mirroring the
 * playlist store: all filesystem I/O happens on a single daemon I/O thread
 * ({@code TofeMusic-FavoritesIO}) so neither the plugin main thread nor the
 * playback owner thread ever blocks on disk. Writes are atomic (temp file +
 * {@code ATOMIC_MOVE}) and queued in order; in-memory state is the read source
 * of truth and is always updated synchronously before a write is queued.
 */
public final class FavoritesStore {

    private final Path directory;
    private final ExecutorService ioExecutor;
    private final Logger logger;
    private final ConcurrentHashMap<UUID, Set<String>> favorites = new ConcurrentHashMap<>();

    public FavoritesStore(Path directory, Logger logger) {
        this.directory = directory;
        this.logger = logger;
        this.ioExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "TofeMusic-FavoritesIO");
            thread.setDaemon(true);
            return thread;
        });
    }

    /** Synchronous load of every favorites file. Called once at enable time. */
    public void loadAll() {
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            logger.log(Level.SEVERE, "TofeMusic: could not create favorites directory: " + directory, e);
            return;
        }
        try (var stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".yml"))
                    .forEach(this::loadFile);
        } catch (IOException e) {
            logger.log(Level.WARNING, "TofeMusic: failed to scan favorites directory: " + directory, e);
        }
        logger.info("TofeMusic: loaded favorites for " + favorites.size() + " player(s) from " + directory);
    }

    private void loadFile(Path path) {
        String fileName = path.getFileName().toString();
        String base = fileName.substring(0, fileName.length() - 4);
        UUID playerId;
        try {
            playerId = UUID.fromString(base);
        } catch (IllegalArgumentException e) {
            logger.warning("TofeMusic: skipping non-player favorites file " + fileName);
            return;
        }
        try {
            String content = Files.readString(path, StandardCharsets.UTF_8);
            Set<String> ids = FavoritesYaml.deserialize(content);
            favorites.put(playerId, newConcurrentKeySet(ids));
        } catch (FavoritesFormatException | IOException e) {
            logger.log(Level.WARNING, "TofeMusic: skipping unreadable favorites file " + fileName + ": "
                    + (e.getMessage() == null ? e : e.getMessage()));
        }
    }

    private static Set<String> newConcurrentKeySet(Set<String> source) {
        Set<String> set = ConcurrentHashMap.newKeySet();
        set.addAll(source);
        return set;
    }

    public boolean contains(UUID playerId, String songId) {
        if (playerId == null) {
            return false;
        }
        Set<String> set = favorites.get(playerId);
        return set != null && set.contains(songId);
    }

    /** Adds a favorite; returns true when it was newly added. */
    public synchronized boolean add(UUID playerId, String songId) {
        if (playerId == null || songId == null || songId.isBlank()) {
            return false;
        }
        Set<String> set = favorites.computeIfAbsent(playerId, ignored -> ConcurrentHashMap.newKeySet());
        boolean changed = set.add(songId);
        if (changed) {
            scheduleSave(playerId, set);
        }
        return changed;
    }

    /** Removes a favorite; returns true when it was present. */
    public synchronized boolean remove(UUID playerId, String songId) {
        if (playerId == null) {
            return false;
        }
        Set<String> set = favorites.get(playerId);
        if (set == null) {
            return false;
        }
        boolean changed = set.remove(songId);
        if (changed) {
            scheduleSave(playerId, set);
        }
        return changed;
    }

    /** An immutable snapshot of the player's favorite song ids. */
    public Set<String> list(UUID playerId) {
        if (playerId == null) {
            return Set.of();
        }
        Set<String> set = favorites.get(playerId);
        return set == null ? Set.of() : Set.copyOf(set);
    }

    public int count(UUID playerId) {
        if (playerId == null) {
            return 0;
        }
        Set<String> set = favorites.get(playerId);
        return set == null ? 0 : set.size();
    }

    /** Waits for all queued writes to land. Called on disable. */
    public void flush() {
        try {
            ioExecutor.submit(() -> null).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            logger.log(Level.WARNING, "TofeMusic: timed out flushing favorites", e);
        }
    }

    public void shutdown() {
        flush();
        ioExecutor.shutdownNow();
    }

    private void scheduleSave(UUID playerId, Set<String> set) {
        Path target = directory.resolve(playerId + ".yml");
        String content = FavoritesYaml.serialize(set);
        ioExecutor.execute(() -> writeFile(target, content));
    }

    private void writeFile(Path target, String content) {
        try {
            Files.createDirectories(directory);
            Path temp = directory.resolve(target.getFileName() + ".tmp." + System.nanoTime());
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            logger.log(Level.WARNING, "TofeMusic: failed to save favorites file " + target, e);
        }
    }
}
