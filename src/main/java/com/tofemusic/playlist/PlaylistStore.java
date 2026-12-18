package com.tofemusic.playlist;

import com.tofemusic.model.Playlist;
import com.tofemusic.storage.PlayerDataCache;
import com.tofemusic.storage.PlayerFiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Persistence for playlists, scoped by owner.
 *
 * <p>Server-owned playlists keep the legacy layout
 * {@code playlists/<name>.yml} so existing files remain valid; player-owned
 * playlists live in {@code playlists/players/<uuid>/<name>.yml}. All
 * filesystem I/O happens on a single daemon I/O thread
 * ({@code TofeMusic-PlaylistIO}) so neither the plugin main thread nor the
 * playback owner thread ever blocks on disk. Writes are atomic (temp file +
 * {@code ATOMIC_MOVE}) and queued in order; in-memory state is the read source
 * of truth and is always updated synchronously before a write is queued.
 */
public final class PlaylistStore {

    private final AtomicLong failedWrites = new AtomicLong();
    /** Owner used by server-wide playlists (for example, the disco feature). */
    public static final UUID SERVER_OWNER = new UUID(0L, 0L);

    private record Key(UUID owner, String name) {
    }

    private final Path directory;
    private final ExecutorService ioExecutor;
    private final Logger logger;
    private final Map<Key, Playlist> playlists = new ConcurrentHashMap<>();
    private final Map<Key, Path> files = new ConcurrentHashMap<>();
    /** Files found at load time that could not be read, with the reason. Never written. */
    private final Map<Path, String> damaged = new ConcurrentHashMap<>();
    /** Files skipped at load time because their name was a duplicate. Never written. */
    private final Set<Path> reserved = ConcurrentHashMap.newKeySet();

    /** Outcome of {@link #create}. */
    public enum CreateOutcome {
        CREATED,
        /** A playlist with that name is loaded. */
        EXISTS,
        /** The file for that name exists but could not be read; it is kept unchanged. */
        DAMAGED_FILE
    }

    public PlaylistStore(Path directory, Logger logger) {
        this.directory = directory;
        this.logger = logger;
        this.ioExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "TofeMusic-PlaylistIO");
            thread.setDaemon(true);
            return thread;
        });
    }

    /** Synchronous load of every playlist file. Called once at enable time. */
    public void loadAll() {
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            logger.log(Level.SEVERE, "TofeMusic: could not create playlists directory: " + directory, e);
            return;
        }
        try (var stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith("." + PlaylistNames.FILE_EXTENSION))
                    .forEach(path -> loadFile(path, SERVER_OWNER));
        } catch (IOException e) {
            logger.log(Level.WARNING, "TofeMusic: failed to scan playlists directory: " + directory, e);
        }
        Path players = directory.resolve("players");
        if (Files.isDirectory(players)) {
            try (var owners = Files.list(players)) {
                owners.filter(Files::isDirectory).forEach(ownerDir -> {
                    UUID owner;
                    try {
                        owner = UUID.fromString(ownerDir.getFileName().toString());
                    } catch (IllegalArgumentException e) {
                        logger.warning("TofeMusic: skipping non-player playlist folder "
                                + ownerDir.getFileName());
                        return;
                    }
                    try (var stream = Files.list(ownerDir)) {
                        stream.filter(Files::isRegularFile)
                                .filter(path -> path.getFileName().toString()
                                        .endsWith("." + PlaylistNames.FILE_EXTENSION))
                                .forEach(path -> loadFile(path, owner));
                    } catch (IOException e) {
                        logger.log(Level.WARNING, "TofeMusic: failed to scan playlists for " + owner, e);
                    }
                });
            } catch (IOException e) {
                logger.log(Level.WARNING, "TofeMusic: failed to scan players playlist directory", e);
            }
        }
        logger.info("TofeMusic: loaded " + playlists.size() + " playlist(s) from " + directory);
    }

    private void loadFile(Path path, UUID owner) {
        String fileName = path.getFileName().toString();
        try {
            String content = Files.readString(path, StandardCharsets.UTF_8);
            Playlist playlist = PlaylistYaml.deserialize(content);
            Key key = new Key(owner, keyOf(playlist.getName()));
            if (playlists.putIfAbsent(key, playlist) != null) {
                logger.warning("TofeMusic: duplicate playlist name '" + playlist.getName()
                        + "' for owner " + owner + " while loading " + fileName + "; skipping");
                reserved.add(path);
                return;
            }
            files.put(key, path);
            logger.info("TofeMusic: loaded playlist '" + playlist.getName() + "' (" + playlist.size()
                    + " songs) for " + (SERVER_OWNER.equals(owner) ? "server" : owner) + " from " + fileName);
        } catch (IOException | RuntimeException e) {
            String reason = e.getMessage() == null ? e.toString() : e.getMessage();
            damaged.put(path, reason);
            logger.log(Level.SEVERE, "TofeMusic: skipping unreadable playlist file " + fileName + ": " + reason
                    + ". The file is kept unchanged and its name stays reserved; fix or move it, then restart.");
        }
    }

    // ------------------------------------------------------------------
    // Owner-aware API
    // ------------------------------------------------------------------

    public Optional<Playlist> get(UUID owner, String name) {
        Playlist playlist = playlists.get(new Key(owner(owner), keyOf(name)));
        return playlist == null ? Optional.empty() : Optional.of(playlist);
    }

    public boolean contains(UUID owner, String name) {
        return playlists.containsKey(new Key(owner(owner), keyOf(name)));
    }

    public List<Playlist> all(UUID owner) {
        List<Playlist> result = new ArrayList<>();
        for (Map.Entry<Key, Playlist> entry : playlists.entrySet()) {
            if (entry.getKey().owner().equals(owner(owner))) {
                result.add(entry.getValue());
            }
        }
        result.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return result;
    }

    public int size(UUID owner) {
        int count = 0;
        for (Key key : playlists.keySet()) {
            if (key.owner().equals(owner(owner))) {
                count++;
            }
        }
        return count;
    }

    public synchronized boolean createIfAbsent(UUID owner, Playlist playlist) {
        return create(owner, playlist) == CreateOutcome.CREATED;
    }

    /**
     * Creates a playlist unless the name is taken, or the file that name maps
     * to exists but could not be read (it is never replaced automatically).
     */
    public synchronized CreateOutcome create(UUID owner, Playlist playlist) {
        UUID scoped = owner(owner);
        Key key = new Key(scoped, keyOf(playlist.getName()));
        if (playlists.containsKey(key)) {
            return CreateOutcome.EXISTS;
        }
        if (isBlockedByDamagedFile(scoped, playlist.getName())) {
            return CreateOutcome.DAMAGED_FILE;
        }
        playlists.put(key, playlist);
        Path file = allocateFile(scoped, playlist.getName());
        files.put(key, file);
        scheduleSave(playlist, file, PlayerDataCache.WriteMode.CREATE_NEW);
        return CreateOutcome.CREATED;
    }

    /** True when the file a name maps to was found at load time but could not be read. */
    public boolean isBlockedByDamagedFile(UUID owner, String name) {
        return damaged.containsKey(naturalFile(owner(owner), name));
    }

    /** The unreadable playlist files found at load time, with the reason. */
    public Map<Path, String> damagedFiles() {
        return Map.copyOf(damaged);
    }

    public synchronized void save(UUID owner, Playlist playlist) {
        UUID scoped = owner(owner);
        Key key = new Key(scoped, keyOf(playlist.getName()));
        playlists.put(key, playlist);
        Path existing = files.get(key);
        Path file = existing != null ? existing : allocateFile(scoped, playlist.getName());
        files.put(key, file);
        scheduleSave(playlist, file, existing != null ? PlayerDataCache.WriteMode.REPLACE
                : PlayerDataCache.WriteMode.CREATE_NEW);
    }

    public synchronized Optional<Playlist> delete(UUID owner, String name) {
        UUID scoped = owner(owner);
        Key key = new Key(scoped, keyOf(name));
        Playlist removed = playlists.remove(key);
        Path file = files.remove(key);
        if (removed != null && file != null) {
            ioExecutor.execute(() -> deleteFile(file));
        }
        return removed == null ? Optional.empty() : Optional.of(removed);
    }

    /**
     * Renames a stored playlist: moves it to the new key, rewrites it under a
     * new file when needed, and deletes the old file. No-op (and false) when
     * the source does not exist.
     */
    public synchronized boolean rename(UUID owner, String from, Playlist renamed) {
        UUID scoped = owner(owner);
        Key oldKey = new Key(scoped, keyOf(from));
        Key newKey = new Key(scoped, keyOf(renamed.getName()));
        if (playlists.remove(oldKey) == null) {
            return false;
        }
        Path oldFile = files.remove(oldKey);
        playlists.put(newKey, renamed);
        Path mapped = files.get(newKey);
        Path newFile = mapped != null ? mapped : allocateFile(scoped, renamed.getName());
        files.put(newKey, newFile);
        if (oldFile != null && !oldFile.equals(newFile)) {
            ioExecutor.execute(() -> deleteFile(oldFile));
        }
        scheduleSave(renamed, newFile, mapped != null ? PlayerDataCache.WriteMode.REPLACE
                : PlayerDataCache.WriteMode.CREATE_NEW);
        return true;
    }

    // ------------------------------------------------------------------
    // Legacy server-scoped API
    // ------------------------------------------------------------------

    public Optional<Playlist> get(String name) {
        return get(SERVER_OWNER, name);
    }

    public boolean contains(String name) {
        return contains(SERVER_OWNER, name);
    }

    public List<Playlist> all() {
        return all(SERVER_OWNER);
    }

    public int size() {
        return size(SERVER_OWNER);
    }

    public boolean createIfAbsent(Playlist playlist) {
        return createIfAbsent(SERVER_OWNER, playlist);
    }

    public void save(Playlist playlist) {
        save(SERVER_OWNER, playlist);
    }

    public Optional<Playlist> delete(String name) {
        return delete(SERVER_OWNER, name);
    }

    public boolean rename(String from, Playlist renamed) {
        return rename(SERVER_OWNER, from, renamed);
    }

    // ------------------------------------------------------------------
    // I/O
    // ------------------------------------------------------------------

    /** Waits for all queued writes to land. Called on disable. */
    public void flush() {
        PlayerFiles.flush(ioExecutor, logger, "playlists");
    }

    /** Lets queued writes land (up to 10 s), then stops the I/O thread. */
    public void shutdown() {
        PlayerFiles.shutdown(ioExecutor, logger, "playlists");
    }

    /** How many playlist writes failed since startup. */
    public long failedWrites() {
        return failedWrites.get();
    }

    private void scheduleSave(Playlist playlist, Path file, PlayerDataCache.WriteMode mode) {
        String content = PlaylistYaml.serialize(playlist);
        try {
            ioExecutor.execute(() -> {
                PlayerDataCache.WriteOutcome outcome = PlayerFiles.write(file.getParent(), file, content, mode,
                        logger, "playlist");
                if (outcome != PlayerDataCache.WriteOutcome.WRITTEN) {
                    failedWrites.incrementAndGet();
                    logger.severe("TofeMusic: playlist '" + playlist.getName() + "' was not saved ("
                            + outcome + "); the change exists in memory only");
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            failedWrites.incrementAndGet();
            logger.severe("TofeMusic: playlist '" + playlist.getName() + "' was not saved: storage is shut down");
        }
    }

    private void deleteFile(Path target) {
        try {
            Files.deleteIfExists(target);
        } catch (IOException e) {
            logger.log(Level.WARNING, "TofeMusic: failed to delete playlist file " + target, e);
        }
    }

    private Path directoryFor(UUID owner) {
        return SERVER_OWNER.equals(owner) ? directory : directory.resolve("players").resolve(owner.toString());
    }

    private Path allocateFile(UUID owner, String name) {
        Path dir = directoryFor(owner);
        String base = PlaylistNames.toFileNameBase(name);
        if (base.isEmpty()) {
            base = "playlist";
        }
        String candidate = base + "." + PlaylistNames.FILE_EXTENSION;
        int suffix = 2;
        while (isFileUsed(owner, dir.resolve(candidate))) {
            candidate = base + "-" + suffix + "." + PlaylistNames.FILE_EXTENSION;
            suffix++;
        }
        return dir.resolve(candidate);
    }

    private Path naturalFile(UUID owner, String name) {
        String base = PlaylistNames.toFileNameBase(name);
        if (base.isEmpty()) {
            base = "playlist";
        }
        return directoryFor(owner).resolve(base + "." + PlaylistNames.FILE_EXTENSION);
    }

    private boolean isFileUsed(UUID owner, Path candidate) {
        if (reserved.contains(candidate) || damaged.containsKey(candidate)) {
            return true;
        }
        for (Map.Entry<Key, Path> entry : files.entrySet()) {
            if (entry.getKey().owner().equals(owner) && entry.getValue().equals(candidate)) {
                return true;
            }
        }
        // A file nobody owns (it appeared after startup) is never claimed.
        return Files.exists(candidate);
    }

    private static UUID owner(UUID owner) {
        return owner == null ? SERVER_OWNER : owner;
    }

    private static String keyOf(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }
}
