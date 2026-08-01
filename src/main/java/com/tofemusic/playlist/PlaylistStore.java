package com.tofemusic.playlist;

import com.tofemusic.model.Playlist;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Persistence for playlists. Files live in {@code playlists/<name>.yml} under
 * the plugin data folder. All filesystem I/O happens on a single daemon I/O
 * thread ({@code TofeMusic-PlaylistIO}) so neither the plugin main thread nor
 * the playback owner thread ever blocks on disk. Writes are atomic (temp file +
 * {@code ATOMIC_MOVE}) and queued in order, so a crash cannot leave a torn
 * file. In-memory state is the read source of truth and is always updated
 * synchronously before a write is queued.
 */
public final class PlaylistStore {

    private final Path directory;
    private final ExecutorService ioExecutor;
    private final Logger logger;
    private final Map<String, Playlist> playlists = new ConcurrentHashMap<>();
    private final Map<String, String> nameToFile = new ConcurrentHashMap<>();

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
        Map<String, String> loaded = new HashMap<>();
        try (var stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith("." + PlaylistNames.FILE_EXTENSION))
                    .forEach(path -> loadFile(path, loaded));
        } catch (IOException e) {
            logger.log(Level.WARNING, "TofeMusic: failed to scan playlists directory: " + directory, e);
        }
        nameToFile.putAll(loaded);
        logger.info("TofeMusic: loaded " + playlists.size() + " playlist(s) from " + directory);
    }

    private void loadFile(Path path, Map<String, String> loaded) {
        String fileName = path.getFileName().toString();
        try {
            String content = Files.readString(path, StandardCharsets.UTF_8);
            Playlist playlist = PlaylistYaml.deserialize(content);
            String key = keyOf(playlist.getName());
            if (playlists.putIfAbsent(key, playlist) != null) {
                logger.warning("TofeMusic: duplicate playlist name '" + playlist.getName()
                        + "' while loading " + fileName + "; skipping");
                return;
            }
            loaded.put(key, fileName);
            logger.info("TofeMusic: loaded playlist '" + playlist.getName() + "' (" + playlist.size()
                    + " songs) from " + fileName);
        } catch (PlaylistFormatException | IOException e) {
            logger.log(Level.WARNING, "TofeMusic: skipping unreadable playlist file " + fileName + ": "
                    + (e.getMessage() == null ? e : e.getMessage()));
        }
    }

    public Optional<Playlist> get(String name) {
        Playlist playlist = playlists.get(keyOf(name));
        return playlist == null ? Optional.empty() : Optional.of(playlist);
    }

    public boolean contains(String name) {
        return playlists.containsKey(keyOf(name));
    }

    public List<Playlist> all() {
        List<Playlist> result = new ArrayList<>(playlists.values());
        result.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return result;
    }

    public int size() {
        return playlists.size();
    }

    /** Inserts only if no playlist with the same (case-insensitive) name exists. */
    public synchronized boolean createIfAbsent(Playlist playlist) {
        String key = keyOf(playlist.getName());
        if (playlists.containsKey(key)) {
            return false;
        }
        playlists.put(key, playlist);
        nameToFile.put(key, allocateFileName(playlist.getName()));
        scheduleSave(playlist);
        return true;
    }

    /** Replaces the stored playlist, assigning a file on first save. */
    public synchronized void save(Playlist playlist) {
        String key = keyOf(playlist.getName());
        playlists.put(key, playlist);
        nameToFile.computeIfAbsent(key, ignored -> allocateFileName(playlist.getName()));
        scheduleSave(playlist);
    }

    public synchronized Optional<Playlist> delete(String name) {
        String key = keyOf(name);
        Playlist removed = playlists.remove(key);
        String fileName = nameToFile.remove(key);
        if (removed != null && fileName != null) {
            ioExecutor.execute(() -> deleteFile(directory.resolve(fileName)));
        }
        return removed == null ? Optional.empty() : Optional.of(removed);
    }

    /**
     * Renames a stored playlist: moves it to the new key, rewrites its file
     * under a new name, and deletes the old file. No-op (and false) when the
     * source does not exist.
     */
    public synchronized boolean rename(String from, Playlist renamed) {
        String oldKey = keyOf(from);
        String newKey = keyOf(renamed.getName());
        if (playlists.remove(oldKey) == null) {
            return false;
        }
        String oldFile = nameToFile.remove(oldKey);
        playlists.put(newKey, renamed);
        String newFile = allocateFileName(renamed.getName());
        nameToFile.put(newKey, newFile);
        if (oldFile != null && !oldFile.equals(newFile)) {
            ioExecutor.execute(() -> deleteFile(directory.resolve(oldFile)));
        }
        scheduleSave(renamed);
        return true;
    }

    /** Waits for all queued writes to land. Called on disable. */
    public void flush() {
        try {
            ioExecutor.submit(() -> null).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            logger.log(Level.WARNING, "TofeMusic: timed out flushing playlists", e);
        }
    }

    public void shutdown() {
        flush();
        ioExecutor.shutdownNow();
    }

    private void scheduleSave(Playlist playlist) {
        String fileName = nameToFile.get(keyOf(playlist.getName()));
        String content = PlaylistYaml.serialize(playlist);
        ioExecutor.execute(() -> writeFile(directory.resolve(fileName), content));
    }

    private void writeFile(Path target, String content) {
        try {
            Files.createDirectories(directory);
            Path temp = directory.resolve(target.getFileName() + ".tmp." + System.nanoTime());
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            logger.log(Level.WARNING, "TofeMusic: failed to save playlist file " + target, e);
        }
    }

    private void deleteFile(Path target) {
        try {
            Files.deleteIfExists(target);
        } catch (IOException e) {
            logger.log(Level.WARNING, "TofeMusic: failed to delete playlist file " + target, e);
        }
    }

    private String allocateFileName(String name) {
        String base = PlaylistNames.toFileNameBase(name);
        if (base.isEmpty()) {
            base = "playlist";
        }
        String candidate = base + "." + PlaylistNames.FILE_EXTENSION;
        if (!nameToFile.containsValue(candidate)) {
            return candidate;
        }
        int suffix = 2;
        while (nameToFile.containsValue(base + "-" + suffix + "." + PlaylistNames.FILE_EXTENSION)) {
            suffix++;
        }
        return base + "-" + suffix + "." + PlaylistNames.FILE_EXTENSION;
    }

    private static String keyOf(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }
}
