package com.tofemusic.engine;

import com.tofemusic.api.CacheStats;
import com.tofemusic.api.SongLoadResult;
import com.tofemusic.model.Song;
import com.tofemusic.parser.ParserException;
import com.tofemusic.parser.SongParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

public final class SongLibrary {

    /** Extensions that are always treated as file extensions, even without a registered parser. */
    private static final Set<String> BUILTIN_EXTENSIONS = Set.of("nbs");

    private final Path songsDirectory;
    private final SongCache cache;
    private final Map<String, SongParser> parsersByExtension = new HashMap<>();
    private final Logger logger;
    private final ExecutorService loaderExecutor;
    private final ConcurrentHashMap<String, CompletableFuture<SongLoadResult>> inflight = new ConcurrentHashMap<>();
    private volatile Map<String, Path> index = Map.of();

    public SongLibrary(Path songsDirectory, SongCache cache, List<SongParser> parsers, Logger logger) {
        this.songsDirectory = songsDirectory;
        this.cache = cache;
        this.logger = logger;
        this.loaderExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "TofeMusic-SongLoader");
            thread.setDaemon(true);
            return thread;
        });
        for (SongParser parser : parsers) {
            registerParser(parser);
        }
        rescan();
    }

    public void registerParser(SongParser parser) {
        for (String extension : parser.extensions()) {
            parsersByExtension.put(extension.toLowerCase(Locale.ROOT), parser);
        }
    }

    /**
     * Rebuilds the song index from disk and drops every parsed-song cache entry,
     * so the filesystem is authoritative again: songs added on disk become
     * available, songs removed no longer resolve, and edited songs are re-parsed
     * on the next load. Active playback sessions are unaffected — they keep their
     * own song references. Safe to call from any thread; the cache is
     * synchronized and inflight loads simply re-cache their freshly parsed song.
     */
    public void rescan() {
        Map<String, Path> newIndex = new HashMap<>();
        if (Files.isDirectory(songsDirectory)) {
            try (Stream<Path> stream = Files.list(songsDirectory)) {
                stream.filter(Files::isRegularFile)
                        .filter(this::hasParser)
                        .forEach(path -> newIndex.put(songIdFor(path), path));
            } catch (IOException e) {
                logger.log(Level.WARNING, "Failed to scan songs directory: " + songsDirectory, e);
            }
        }
        index = Map.copyOf(newIndex);
        cache.clear();
        logger.info("TofeMusic: indexed " + newIndex.size() + " song(s) from " + songsDirectory
                + "; parsed-song cache cleared");
    }

    /**
     * Asynchronously loads a song. Parsing happens on a dedicated loader thread
     * (never the calling thread) and concurrent requests for the same song are
     * deduplicated to a single parse via single-flight.
     */
    public CompletableFuture<SongLoadResult> loadAsync(String songName) {
        String songId = normalize(songName);
        Optional<Song> cached = cache.get(songId);
        if (cached.isPresent()) {
            return CompletableFuture.completedFuture(new SongLoadResult.Loaded(cached.get()));
        }
        CompletableFuture<SongLoadResult> load = inflight.computeIfAbsent(songId,
                id -> CompletableFuture.supplyAsync(() -> loadOnWorker(id), loaderExecutor));
        // Registered outside computeIfAbsent: a load that already finished runs
        // this inline, and removing the entry inside the mapping function would
        // fail with "Recursive update" and pin the entry forever (R-12).
        load.whenComplete((result, error) -> inflight.remove(songId, load));
        return load;
    }

    /**
     * Blocking load performed synchronously on the calling thread. Prefer
     * {@link #loadAsync(String)} so the caller thread is not blocked on I/O.
     */
    public Optional<Song> load(String songName) {
        String songId = normalize(songName);
        Optional<Song> cached = cache.get(songId);
        if (cached.isPresent()) {
            return cached;
        }
        SongLoadResult result = loadOnWorker(songId);
        return result instanceof SongLoadResult.Loaded(Song song) ? Optional.of(song) : Optional.empty();
    }

    private SongLoadResult loadOnWorker(String songId) {
        Path file = index.get(songId);
        if (file == null) {
            return new SongLoadResult.NotFound();
        }
        SongParser parser = parsersByExtension.get(extensionOf(file));
        if (parser == null) {
            return new SongLoadResult.NotFound();
        }
        long start = System.nanoTime();
        try (InputStream in = Files.newInputStream(file)) {
            Song song = parser.parse(songId, in);
            cache.put(songId, song);
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            logger.info("TofeMusic: loaded '" + songId + "' (" + song.noteCount() + " notes, "
                    + song.lengthTicks() + " ticks) in " + elapsedMs + " ms");
            return new SongLoadResult.Loaded(song);
        } catch (IOException | ParserException e) {
            String message = e.getMessage() == null ? e.toString() : e.getMessage();
            logger.log(Level.WARNING, "TofeMusic: failed to load song '" + songId + "': " + message, e);
            return new SongLoadResult.ParseFailed(songId, message);
        }
    }

    public Optional<Song> getCached(String songName) {
        return cache.get(normalize(songName));
    }

    public Collection<String> listSongs() {
        return Set.copyOf(index.keySet());
    }

    public boolean contains(String songName) {
        return index.containsKey(normalize(songName));
    }

    public int cachedSongCount() {
        return cache.size();
    }

    public CacheStats cacheStats() {
        return cache.stats();
    }

    public Path getSongsDirectory() {
        return songsDirectory;
    }

    public void shutdown() {
        loaderExecutor.shutdownNow();
    }

    private boolean hasParser(Path path) {
        return parsersByExtension.containsKey(extensionOf(path));
    }

    private String songIdFor(Path path) {
        return normalize(fileNameWithoutExtension(path));
    }

    private String fileNameWithoutExtension(Path path) {
        String fileName = path.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? fileName : fileName.substring(0, dot);
    }

    private String extensionOf(Path path) {
        String fileName = path.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String normalize(String songName) {
        String name = songName == null ? "" : songName.trim().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        // Strip only extensions that are real song formats (registered parsers
        // plus the built-in NBS), so a dot inside a name ("Mr. Sandman") stays.
        if (dot > 0) {
            String extension = name.substring(dot + 1);
            if (parsersByExtension.containsKey(extension) || BUILTIN_EXTENSIONS.contains(extension)) {
                name = name.substring(0, dot);
            }
        }
        return name;
    }
}
