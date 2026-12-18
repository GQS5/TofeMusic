package com.tofemusic.core.storage;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * One central YAML file handle: loads off the server thread, writes atomically
 * (temp file + move) and never overwrites a file it could not parse. A corrupt
 * file keeps its bytes on disk and its last good in-memory data; saving is
 * refused until a later load succeeds.
 */
public final class YamlStore {

    private final StorageDomain domain;
    private final Path file;
    private final ExecutorService io;
    private final Logger logger;
    private final Object lock = new Object();

    private YamlConfiguration data = new YamlConfiguration();
    /** The content of the file as last read or successfully written. */
    private YamlConfiguration durable = new YamlConfiguration();
    /** Changes applied to {@link #data} whose writes have not succeeded yet. */
    private final java.util.List<PendingChange> pendingChanges = new java.util.ArrayList<>();
    private boolean loaded;
    private boolean corrupt;
    private Throwable lastError;

    YamlStore(StorageDomain domain, Path file, ExecutorService io, Logger logger) {
        this.domain = domain;
        this.file = file;
        this.io = io;
        this.logger = logger;
    }

    public StorageDomain domain() {
        return domain;
    }

    public Path file() {
        return file;
    }

    /** True after a failed load: the file was left untouched and saving is refused. */
    public boolean isCorrupt() {
        synchronized (lock) {
            return corrupt;
        }
    }

    public boolean isLoaded() {
        synchronized (lock) {
            return loaded;
        }
    }

    public Optional<Throwable> lastError() {
        synchronized (lock) {
            return Optional.ofNullable(lastError);
        }
    }

    /**
     * The live configuration. Mutating it is the owner's job; call
     * {@link #saveAsync()} to snapshot and persist it.
     */
    public YamlConfiguration data() {
        synchronized (lock) {
            return data;
        }
    }

    /** Loads the file on the calling thread (never the server thread in production). */
    public LoadResult load() {
        synchronized (lock) {
            if (!Files.exists(file)) {
                data = new YamlConfiguration();
                durable = new YamlConfiguration();
                pendingChanges.clear();
                loaded = true;
                corrupt = false;
                lastError = null;
                return LoadResult.missing();
            }
            try {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                YamlConfiguration parsed = new YamlConfiguration();
                if (!text.isBlank()) {
                    parsed.loadFromString(text);
                }
                data = parsed;
                durable = copy(parsed);
                pendingChanges.clear();
                loaded = true;
                corrupt = false;
                lastError = null;
                return LoadResult.loaded();
            } catch (IOException | InvalidConfigurationException | RuntimeException e) {
                // Keep the previous data and the file: an empty config must never
                // replace a good file just because one read failed.
                corrupt = true;
                lastError = e;
                logger.log(Level.SEVERE, "TofeMusic: could not read " + file
                        + " - the file is left untouched and will not be overwritten", e);
                return LoadResult.failed(e);
            }
        }
    }

    public CompletableFuture<LoadResult> loadAsync() {
        return CompletableFuture.supplyAsync(this::load, io);
    }

    /**
     * Applies a change transactionally:
     * <ul>
     *   <li>refused while the file is corrupt, and refused while an existing
     *       file was not loaded yet, so a change can never be computed against
     *       empty data and replace the file;</li>
     *   <li>the write is queued inside the store lock, so writes reach the I/O
     *       thread in the order the changes were made and an older snapshot can
     *       never replace a newer one;</li>
     *   <li>each write persists the last durable state plus the changes queued
     *       up to and including this one, built when the write runs;</li>
     *   <li>a failed write removes only its own change, from the durable
     *       baseline and from the live data: a later write never persists a
     *       change that was reported as failed, and concurrent successful
     *       changes are kept.</li>
     * </ul>
     */
    public CompletableFuture<SaveResult> updateAsync(
            java.util.function.Consumer<YamlConfiguration> mutation) {
        java.util.Objects.requireNonNull(mutation, "mutation");
        synchronized (lock) {
            if (corrupt) {
                return CompletableFuture.completedFuture(SaveResult.refused(file,
                        new IllegalStateException("Refusing to overwrite the unreadable file " + file)));
            }
            if (unloadedFileExistsLocked()) {
                return CompletableFuture.completedFuture(SaveResult.refused(file,
                        new IllegalStateException("Refusing to change " + file + " before it was loaded")));
            }
            mutation.accept(data);
            PendingChange change = new PendingChange(mutation, new CompletableFuture<>());
            pendingChanges.add(change);
            submitLocked(() -> writeChange(change), change.result());
            return change.result();
        }
    }

    /**
     * Snapshots the live data and writes it on the I/O thread. Refused while the
     * file is corrupt, and while an existing file was not loaded yet.
     */
    public CompletableFuture<SaveResult> saveAsync() {
        synchronized (lock) {
            if (corrupt) {
                return CompletableFuture.completedFuture(SaveResult.refused(file,
                        new IllegalStateException("Refusing to overwrite the unreadable file " + file)));
            }
            if (unloadedFileExistsLocked()) {
                return CompletableFuture.completedFuture(SaveResult.refused(file,
                        new IllegalStateException("Refusing to save " + file + " before it was loaded")));
            }
            String snapshot = data.saveToString();
            CompletableFuture<SaveResult> result = new CompletableFuture<>();
            submitLocked(() -> result.complete(writeFullSnapshot(snapshot)), result);
            return result;
        }
    }

    /** Must hold the lock. Queues the task; a refused task fails its future. */
    private void submitLocked(Runnable task, CompletableFuture<SaveResult> result) {
        try {
            io.execute(task);
        } catch (java.util.concurrent.RejectedExecutionException e) {
            result.complete(SaveResult.failed(file, e));
            for (PendingChange change : pendingChanges) {
                if (change.result() == result) {
                    pendingChanges.remove(change);
                    rebuildLiveLocked();
                    break;
                }
            }
        }
    }

    /** Runs on the I/O thread, in submission order. */
    private void writeChange(PendingChange change) {
        String snapshot;
        synchronized (lock) {
            if (!pendingChanges.contains(change)) {
                return;
            }
            YamlConfiguration next = copy(durable);
            for (PendingChange queued : pendingChanges) {
                queued.mutation().accept(next);
                if (queued == change) {
                    break;
                }
            }
            snapshot = next.saveToString();
        }
        SaveResult result = write(snapshot);
        synchronized (lock) {
            int index = pendingChanges.indexOf(change);
            if (result.saved()) {
                // Everything up to this change is now durable.
                for (int i = 0; i <= index; i++) {
                    pendingChanges.remove(0);
                }
                durable = parse(snapshot);
            } else {
                pendingChanges.remove(change);
                rebuildLiveLocked();
            }
        }
        change.result().complete(result);
    }

    private SaveResult writeFullSnapshot(String snapshot) {
        SaveResult result = write(snapshot);
        if (result.saved()) {
            synchronized (lock) {
                durable = parse(snapshot);
            }
        }
        return result;
    }

    /**
     * Must hold the lock. True when the file was never loaded but exists: a
     * write now would replace content this store has never seen.
     */
    private boolean unloadedFileExistsLocked() {
        return !loaded && Files.exists(file);
    }

    /** Must hold the lock. Live data = durable state + the changes still queued. */
    private void rebuildLiveLocked() {
        YamlConfiguration next = copy(durable);
        for (PendingChange queued : pendingChanges) {
            queued.mutation().accept(next);
        }
        data = next;
    }

    private static YamlConfiguration copy(YamlConfiguration source) {
        return parse(source.saveToString());
    }

    private static YamlConfiguration parse(String yaml) {
        YamlConfiguration parsed = new YamlConfiguration();
        try {
            parsed.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            throw new IllegalStateException("YAML produced by this store did not parse", e);
        }
        return parsed;
    }

    private record PendingChange(java.util.function.Consumer<YamlConfiguration> mutation,
                                 CompletableFuture<SaveResult> result) {
    }

    private SaveResult write(String yaml) {
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            try {
                Files.writeString(temp, yaml, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                        StandardOpenOption.WRITE);
                AtomicFiles.replace(temp, file);
            } finally {
                // Never leave a stale temporary file behind after a failed write
                // (only a regular file: something else at that path is not ours).
                try {
                    if (Files.isRegularFile(temp, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                        Files.deleteIfExists(temp);
                    }
                } catch (IOException ignored) {
                    // The write result already reports what matters.
                }
            }
            synchronized (lock) {
                lastError = null;
            }
            return SaveResult.saved(file);
        } catch (IOException | RuntimeException e) {
            synchronized (lock) {
                lastError = e;
            }
            logger.log(Level.SEVERE, "TofeMusic: could not write " + file, e);
            return SaveResult.failed(file, e);
        }
    }

    /** Outcome of a load. */
    public record LoadResult(Kind kind, Throwable cause) {

        public enum Kind {
            LOADED,
            MISSING,
            FAILED
        }

        static LoadResult loaded() {
            return new LoadResult(Kind.LOADED, null);
        }

        static LoadResult missing() {
            return new LoadResult(Kind.MISSING, null);
        }

        static LoadResult failed(Throwable cause) {
            return new LoadResult(Kind.FAILED, cause);
        }

        public boolean isFailure() {
            return kind == Kind.FAILED;
        }
    }

    /** Outcome of a save. */
    public record SaveResult(boolean saved, Path file, Throwable cause) {

        static SaveResult saved(Path file) {
            return new SaveResult(true, file, null);
        }

        static SaveResult failed(Path file, Throwable cause) {
            return new SaveResult(false, file, cause);
        }

        static SaveResult refused(Path file, Throwable cause) {
            return new SaveResult(false, file, cause);
        }
    }
}
