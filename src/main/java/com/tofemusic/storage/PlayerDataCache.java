package com.tofemusic.storage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Evictable, write-through per-player data cache with explicit load states.
 *
 * <p>Every player id is in exactly one {@link LoadState}. The rules that keep
 * player data safe are:</p>
 * <ul>
 *   <li>Defaults are created only for a <em>confirmed</em> missing file: either
 *       the loader returned {@link LoadResult.NotFound}, or the startup
 *       directory scan ({@link #markScanned}) saw no file for the id and this
 *       cache has not written one since. The first write of such an entry is a
 *       {@link WriteMode#CREATE_NEW create-new} write, so a file that appeared
 *       behind the cache's back is never replaced.</li>
 *   <li>A {@link LoadState#CORRUPT corrupt} file is quarantined: mutations are
 *       rejected with a {@link PersistenceFailure} event and the file is never
 *       written. Rejoining (a new {@link #preload}) retries the read, so an
 *       admin can repair the file while the server runs.</li>
 *   <li>A {@link LoadState#LOAD_FAILED failed} read (I/O error, a transient
 *       lock) is retried; mutations issued meanwhile are queued behind the
 *       retry, and dropped with an explicit failure event only when the retries
 *       are exhausted.</li>
 *   <li>Mutations of an entry that is not in memory are queued behind a load
 *       of the file and applied to the disk value, never to defaults.</li>
 *   <li>Writes are handed to the saver inside the cache lock, so the saver's
 *       single I/O queue receives them in mutation order: a newer value is
 *       never overwritten by an older one.</li>
 *   <li>A failed or rejected write is reported through
 *       {@link #onWriteResult}; the entry is marked dirty and written again
 *       before it is evicted.</li>
 * </ul>
 *
 * <p>All disk reads run on the supplied I/O executor; the cache never performs
 * synchronous I/O on the calling (region/global) thread.</p>
 */
public final class PlayerDataCache<T> {

    /** Where a player's entry stands. */
    public enum LoadState {
        /** Not in memory and no load in flight. */
        ABSENT,
        /** A load is in flight; mutations queue behind it. */
        LOADING,
        /** In memory (read from disk, or defaults for a confirmed missing file). */
        LOADED,
        /** The file exists but cannot be parsed; it is quarantined. */
        CORRUPT,
        /** The file could not be read (I/O error); the read will be retried. */
        LOAD_FAILED
    }

    /** What the loader found on disk. */
    public sealed interface LoadResult<T> {
        /** The file was read. */
        record Found<T>(T value) implements LoadResult<T> {
            public Found {
                Objects.requireNonNull(value, "value");
            }
        }

        /** There is no file: defaults may be created. */
        record NotFound<T>() implements LoadResult<T> {
        }

        /** The file exists but is unparseable: it must not be overwritten. */
        record Corrupt<T>(String reason) implements LoadResult<T> {
        }

        /** The file could not be read: try again later, never overwrite. */
        record Failed<T>(String reason) implements LoadResult<T> {
        }

        static <T> LoadResult<T> found(T value) {
            return new Found<>(value);
        }

        static <T> LoadResult<T> notFound() {
            return new NotFound<>();
        }

        static <T> LoadResult<T> corrupt(String reason) {
            return new Corrupt<>(reason);
        }

        static <T> LoadResult<T> failed(String reason) {
            return new Failed<>(reason);
        }
    }

    /** How the saver must write the file. */
    public enum WriteMode {
        /** Replace the existing file. */
        REPLACE,
        /** The file is believed absent: fail rather than replace an existing file. */
        CREATE_NEW
    }

    /**
     * Persists one value. Called inside the cache lock, in mutation order. The
     * saver must queue the I/O and run it through {@link #runWrite}, which
     * resolves the final write mode when the write actually executes.
     */
    @FunctionalInterface
    public interface Saver<T> {
        void save(UUID playerId, T value, WriteTicket ticket);
    }

    /** Identifies one queued write: the mode requested and the id's write epoch. */
    public record WriteTicket(WriteMode mode, long epoch) {
    }

    /** The outcome of a write, reported by the saver once the I/O finished. */
    public enum WriteOutcome {
        WRITTEN,
        FAILED,
        /** The executor refused the write (shutdown). */
        REJECTED,
        /** A {@link WriteMode#CREATE_NEW} write found an existing file. */
        CONFLICT
    }

    /** An observable persistence problem. Never thrown; always reported. */
    public record PersistenceFailure(UUID playerId, Kind kind, String detail) {
        public enum Kind {
            LOAD_CORRUPT,
            LOAD_FAILED,
            /** A mutation was refused (quarantined entry, or retries exhausted). */
            MUTATION_REJECTED,
            WRITE_FAILED,
            WRITE_REJECTED,
            WRITE_CONFLICT
        }
    }

    /** What happened to one mutation. */
    public enum MutationStatus {
        /** Applied in memory and handed to the saver. */
        APPLIED,
        /** Queued behind a load; it will be applied to the disk value. */
        DEFERRED,
        /** Refused: the entry is quarantined. Nothing changed. */
        REJECTED
    }

    /** The result of {@link #mutateResult}. {@code value} is set only when applied. */
    public record MutationResult<T>(MutationStatus status, T value) {
        public boolean applied() {
            return status == MutationStatus.APPLIED;
        }
    }

    private static final int MAX_LOAD_ATTEMPTS = 3;

    private final Map<UUID, T> loaded = new ConcurrentHashMap<>();
    private final Set<UUID> loading = ConcurrentHashMap.newKeySet();
    private final Map<UUID, List<UnaryOperator<T>>> pending = new ConcurrentHashMap<>();
    private final Set<UUID> evictAfterLoad = ConcurrentHashMap.newKeySet();
    private final Map<UUID, String> corrupt = new ConcurrentHashMap<>();
    private final Map<UUID, String> failed = new ConcurrentHashMap<>();
    /** Ids whose file is known to exist (scan, successful read or write). */
    private final Set<UUID> knownOnDisk = ConcurrentHashMap.newKeySet();
    /** Ids created from defaults whose create-new write has not landed yet. */
    private final Set<UUID> assumedNew = ConcurrentHashMap.newKeySet();
    /** Ids whose last write did not land; written again before eviction. */
    private final Set<UUID> dirty = ConcurrentHashMap.newKeySet();
    /** Ids that were unloaded (player left): on-demand loads are evicted again. */
    private final Set<UUID> departed = ConcurrentHashMap.newKeySet();
    /** Bumped when queued writes for an id must be abandoned (create-new conflict). */
    private final Map<UUID, Long> writeEpochs = new ConcurrentHashMap<>();
    private final Object lock = new Object();
    private final AtomicLong failureCount = new AtomicLong();
    private volatile boolean scanned;
    private volatile Consumer<PersistenceFailure> failureListener = failure -> { };

    private final Executor ioExecutor;
    private final Function<UUID, LoadResult<T>> loader;
    private final Supplier<T> factory;
    private final Saver<T> saver;

    public PlayerDataCache(Executor ioExecutor, Function<UUID, LoadResult<T>> loader, Supplier<T> factory,
                           Saver<T> saver) {
        this.ioExecutor = Objects.requireNonNull(ioExecutor, "ioExecutor");
        this.loader = Objects.requireNonNull(loader, "loader");
        this.factory = Objects.requireNonNull(factory, "factory");
        this.saver = Objects.requireNonNull(saver, "saver");
    }

    /** Receives every persistence failure. The listener must not block. */
    public void setFailureListener(Consumer<PersistenceFailure> listener) {
        this.failureListener = listener == null ? failure -> { } : listener;
    }

    /** How many persistence failures were reported since creation. */
    public long failureCount() {
        return failureCount.get();
    }

    /** The in-memory value, or the fallback. Never triggers a load. */
    public T get(UUID playerId, T fallback) {
        if (playerId == null) {
            return fallback;
        }
        T value = loaded.get(playerId);
        return value != null ? value : fallback;
    }

    /**
     * The in-memory value, or {@code fallback} when there is none. The fallback
     * is never stored: a read can never create (and later persist) defaults.
     */
    public T getOrDefault(UUID playerId, T fallback) {
        return get(playerId, fallback);
    }

    /**
     * The in-memory value; for a confirmed new player (no file on record after
     * the startup scan) a fresh default entry is created in memory and
     * returned. In every other state the {@code fallback} is returned and
     * nothing is stored. Nothing is written until the next mutation.
     */
    public T getOrCreate(UUID playerId, T fallback) {
        if (playerId == null) {
            return fallback;
        }
        synchronized (lock) {
            T value = loaded.get(playerId);
            if (value != null) {
                return value;
            }
            if (loading.contains(playerId) || !confirmedNewLocked(playerId)) {
                return fallback;
            }
            T created = factory.get();
            if (!departed.contains(playerId)) {
                loaded.put(playerId, created);
            }
            return created;
        }
    }

    private boolean confirmedNewLocked(UUID playerId) {
        return scanned && !knownOnDisk.contains(playerId) && !corrupt.containsKey(playerId)
                && !failed.containsKey(playerId);
    }

    /** The in-memory value or null, without triggering a load. */
    public T peek(UUID playerId) {
        return playerId == null ? null : loaded.get(playerId);
    }

    public boolean contains(UUID playerId) {
        return playerId != null && loaded.containsKey(playerId);
    }

    public int size() {
        return loaded.size();
    }

    public boolean isLoading(UUID playerId) {
        return playerId != null && loading.contains(playerId);
    }

    /** The id's current state. */
    public LoadState state(UUID playerId) {
        if (playerId == null) {
            return LoadState.ABSENT;
        }
        synchronized (lock) {
            return stateLocked(playerId);
        }
    }

    private LoadState stateLocked(UUID playerId) {
        if (loading.contains(playerId)) {
            return LoadState.LOADING;
        }
        if (loaded.containsKey(playerId)) {
            return LoadState.LOADED;
        }
        if (corrupt.containsKey(playerId)) {
            return LoadState.CORRUPT;
        }
        if (failed.containsKey(playerId)) {
            return LoadState.LOAD_FAILED;
        }
        return LoadState.ABSENT;
    }

    /** Puts an already-deserialized value (startup bulk load). */
    public void putLoaded(UUID playerId, T value) {
        if (playerId != null && value != null) {
            synchronized (lock) {
                loaded.put(playerId, value);
                knownOnDisk.add(playerId);
                corrupt.remove(playerId);
                failed.remove(playerId);
            }
        }
    }

    /** Records a file that exists but could not be parsed (startup bulk load). */
    public void markCorrupt(UUID playerId, String reason) {
        if (playerId == null) {
            return;
        }
        synchronized (lock) {
            knownOnDisk.add(playerId);
            corrupt.put(playerId, reason == null ? "unparseable" : reason);
        }
        report(playerId, PersistenceFailure.Kind.LOAD_CORRUPT, reason);
    }

    /** Records a file that exists but could not be read (startup bulk load). */
    public void markLoadFailed(UUID playerId, String reason) {
        if (playerId == null) {
            return;
        }
        synchronized (lock) {
            knownOnDisk.add(playerId);
            failed.put(playerId, reason == null ? "unreadable" : reason);
        }
        report(playerId, PersistenceFailure.Kind.LOAD_FAILED, reason);
    }

    /**
     * Declares that the directory was scanned completely and every file found
     * was reported through {@link #putLoaded}, {@link #markCorrupt} or
     * {@link #markLoadFailed}. From now on an id with no file on record is a
     * confirmed new player, whose defaults may be created without a disk read.
     */
    public void markScanned() {
        scanned = true;
    }

    /**
     * Loads the player's data from disk if it is not in memory. Concurrent
     * calls coalesce into one load. A quarantined or failed entry is read
     * again, so a repaired file is picked up on rejoin.
     */
    public void preload(UUID playerId) {
        if (playerId == null) {
            return;
        }
        synchronized (lock) {
            departed.remove(playerId);
            evictAfterLoad.remove(playerId);
            if (loaded.containsKey(playerId) || loading.contains(playerId)) {
                return;
            }
            if (scanned && !knownOnDisk.contains(playerId) && !corrupt.containsKey(playerId)
                    && !failed.containsKey(playerId)) {
                // Confirmed new player: nothing to read.
                return;
            }
            beginLoadLocked(playerId);
        }
    }

    /** Must hold the lock. Marks the id loading and schedules the read. */
    private void beginLoadLocked(UUID playerId) {
        corrupt.remove(playerId);
        failed.remove(playerId);
        loading.add(playerId);
        scheduleLoad(playerId, 1);
    }

    private void scheduleLoad(UUID playerId, int attempt) {
        try {
            ioExecutor.execute(() -> finishLoad(playerId, attempt));
        } catch (RejectedExecutionException e) {
            synchronized (lock) {
                loading.remove(playerId);
                failed.put(playerId, "I/O executor closed");
                dropPendingLocked(playerId, "storage is shut down");
            }
        }
    }

    private void finishLoad(UUID playerId, int attempt) {
        try {
            completeLoad(playerId, attempt);
        } finally {
            flushReports();
        }
    }

    private void completeLoad(UUID playerId, int attempt) {
        LoadResult<T> result;
        try {
            result = loader.apply(playerId);
            if (result == null) {
                result = LoadResult.failed("loader returned null");
            }
        } catch (RuntimeException e) {
            result = LoadResult.failed(String.valueOf(e));
        }
        synchronized (lock) {
            if (!loading.contains(playerId)) {
                return;
            }
            T current;
            WriteMode mode;
            switch (result) {
                case LoadResult.Found<T> found -> {
                    current = found.value();
                    knownOnDisk.add(playerId);
                    mode = WriteMode.REPLACE;
                }
                case LoadResult.NotFound<T> ignored -> {
                    current = factory.get();
                    knownOnDisk.remove(playerId);
                    mode = WriteMode.CREATE_NEW;
                }
                case LoadResult.Corrupt<T> bad -> {
                    loading.remove(playerId);
                    knownOnDisk.add(playerId);
                    corrupt.put(playerId, bad.reason());
                    evictAfterLoad.remove(playerId);
                    dropPendingLocked(playerId, "file is corrupt: " + bad.reason());
                    reportLater(playerId, PersistenceFailure.Kind.LOAD_CORRUPT, bad.reason());
                    return;
                }
                case LoadResult.Failed<T> error -> {
                    if (attempt < MAX_LOAD_ATTEMPTS) {
                        scheduleLoad(playerId, attempt + 1);
                        return;
                    }
                    loading.remove(playerId);
                    knownOnDisk.add(playerId);
                    failed.put(playerId, error.reason());
                    evictAfterLoad.remove(playerId);
                    dropPendingLocked(playerId, "file could not be read: " + error.reason());
                    reportLater(playerId, PersistenceFailure.Kind.LOAD_FAILED, error.reason());
                    return;
                }
            }
            List<UnaryOperator<T>> operations = pending.remove(playerId);
            if (operations != null) {
                for (UnaryOperator<T> operation : operations) {
                    current = operation.apply(current);
                }
            }
            loaded.put(playerId, current);
            loading.remove(playerId);
            if (operations != null) {
                if (mode == WriteMode.CREATE_NEW) {
                    assumedNew.add(playerId);
                }
                saveLocked(playerId, current, mode);
            }
            if (evictAfterLoad.remove(playerId) || departed.contains(playerId)) {
                loaded.remove(playerId);
            }
        }
    }

    /**
     * Applies a mutation now when the value is loaded, or after the pending
     * load otherwise. Returns the new value, or null when the mutation was
     * queued or refused (the caller must not assume the change is visible).
     */
    public T mutate(UUID playerId, UnaryOperator<T> operation) {
        MutationResult<T> result = mutateResult(playerId, operation);
        return result.applied() ? result.value() : null;
    }

    /** Like {@link #mutate}, reporting whether the change was applied, queued or refused. */
    public MutationResult<T> mutateResult(UUID playerId, UnaryOperator<T> operation) {
        if (playerId == null || operation == null) {
            return new MutationResult<>(MutationStatus.REJECTED, null);
        }
        MutationResult<T> result;
        synchronized (lock) {
            result = mutateLocked(playerId, operation);
        }
        flushReports();
        return result;
    }

    private MutationResult<T> mutateLocked(UUID playerId, UnaryOperator<T> operation) {
        T current = loaded.get(playerId);
        if (current != null) {
            T updated = operation.apply(current);
            if (updated != current) {
                loaded.put(playerId, updated);
            }
            saveLocked(playerId, updated, modeFor(playerId));
            return new MutationResult<>(MutationStatus.APPLIED, updated);
        }
        if (loading.contains(playerId)) {
            pending.computeIfAbsent(playerId, ignored -> new ArrayList<>()).add(operation);
            return new MutationResult<>(MutationStatus.DEFERRED, null);
        }
        String quarantine = corrupt.get(playerId);
        if (quarantine != null) {
            reportLater(playerId, PersistenceFailure.Kind.MUTATION_REJECTED,
                    "file is corrupt and quarantined: " + quarantine);
            return new MutationResult<>(MutationStatus.REJECTED, null);
        }
        if (scanned && !knownOnDisk.contains(playerId) && !failed.containsKey(playerId)) {
            // Confirmed new player: defaults are the true starting point.
            T updated = operation.apply(factory.get());
            loaded.put(playerId, updated);
            assumedNew.add(playerId);
            saveLocked(playerId, updated, WriteMode.CREATE_NEW);
            if (departed.contains(playerId)) {
                loaded.remove(playerId);
            }
            return new MutationResult<>(MutationStatus.APPLIED, updated);
        }
        // The file exists (or might): read it first, then apply.
        pending.computeIfAbsent(playerId, ignored -> new ArrayList<>()).add(operation);
        beginLoadLocked(playerId);
        return new MutationResult<>(MutationStatus.DEFERRED, null);
    }

    /**
     * Directly replaces the value and persists it. This is an explicit
     * replacement chosen by the caller, so it is applied even when the file was
     * never read, except for a quarantined (corrupt) entry, which is refused.
     */
    public boolean put(UUID playerId, T value) {
        if (playerId == null || value == null) {
            return false;
        }
        synchronized (lock) {
            if (corrupt.containsKey(playerId)) {
                reportLater(playerId, PersistenceFailure.Kind.MUTATION_REJECTED,
                        "file is corrupt and quarantined: " + corrupt.get(playerId));
            } else if (loading.contains(playerId)) {
                pending.computeIfAbsent(playerId, ignored -> new ArrayList<>()).add(ignored -> value);
                return true;
            } else {
                failed.remove(playerId);
                WriteMode mode = modeFor(playerId);
                if (mode == WriteMode.CREATE_NEW) {
                    assumedNew.add(playerId);
                }
                loaded.put(playerId, value);
                saveLocked(playerId, value, mode);
                if (departed.contains(playerId)) {
                    loaded.remove(playerId);
                }
                return true;
            }
        }
        flushReports();
        return false;
    }

    private WriteMode modeFor(UUID playerId) {
        if (knownOnDisk.contains(playerId)) {
            return WriteMode.REPLACE;
        }
        if (assumedNew.contains(playerId) || scanned) {
            return WriteMode.CREATE_NEW;
        }
        return WriteMode.REPLACE;
    }

    /** Must hold the lock. */
    private void saveLocked(UUID playerId, T value, WriteMode mode) {
        try {
            saver.save(playerId, value, new WriteTicket(mode, writeEpochs.getOrDefault(playerId, 0L)));
        } catch (RejectedExecutionException e) {
            dirty.add(playerId);
            reportLater(playerId, PersistenceFailure.Kind.WRITE_REJECTED, "I/O executor closed");
        }
    }

    /**
     * Runs one queued write on the I/O thread. The write is skipped when a
     * create-new conflict made it obsolete, and a create-new write becomes a
     * replace once this cache's own create has landed. The outcome is reported
     * through {@link #onWriteResult}.
     */
    public void runWrite(UUID playerId, WriteTicket ticket, java.util.function.Function<WriteMode, WriteOutcome> io) {
        WriteMode mode;
        synchronized (lock) {
            if (ticket.epoch() != writeEpochs.getOrDefault(playerId, 0L)) {
                return;
            }
            mode = ticket.mode() == WriteMode.CREATE_NEW && knownOnDisk.contains(playerId)
                    ? WriteMode.REPLACE : ticket.mode();
        }
        onWriteResult(playerId, io.apply(mode), null);
    }

    /**
     * Reports how a write handed to the saver ended. Called by the saver on its
     * I/O thread once the file operation finished.
     */
    public void onWriteResult(UUID playerId, WriteOutcome outcome, String detail) {
        if (playerId == null || outcome == null) {
            return;
        }
        synchronized (lock) {
            switch (outcome) {
                case WRITTEN -> {
                    knownOnDisk.add(playerId);
                    assumedNew.remove(playerId);
                    dirty.remove(playerId);
                }
                case FAILED -> {
                    dirty.add(playerId);
                    reportLater(playerId, PersistenceFailure.Kind.WRITE_FAILED, detail);
                }
                case REJECTED -> {
                    dirty.add(playerId);
                    reportLater(playerId, PersistenceFailure.Kind.WRITE_REJECTED, detail);
                }
                case CONFLICT -> {
                    writeEpochs.merge(playerId, 1L, Long::sum);
                    // A file appeared that this cache never read: the in-memory
                    // value was built on a wrong assumption. Keep the file, drop
                    // the memory entry, and read the file on the next access.
                    knownOnDisk.add(playerId);
                    assumedNew.remove(playerId);
                    dirty.remove(playerId);
                    loaded.remove(playerId);
                    reportLater(playerId, PersistenceFailure.Kind.WRITE_CONFLICT, detail);
                }
            }
        }
        flushReports();
    }

    /** Drops the player's in-memory entry once pending work has landed. */
    public void unload(UUID playerId) {
        if (playerId == null) {
            return;
        }
        synchronized (lock) {
            departed.add(playerId);
            if (loading.contains(playerId)) {
                evictAfterLoad.add(playerId);
                return;
            }
            T value = loaded.remove(playerId);
            if (value != null && dirty.contains(playerId)) {
                // The last write did not land: try once more before forgetting.
                saveLocked(playerId, value, modeFor(playerId));
            }
            corrupt.remove(playerId);
            failed.remove(playerId);
        }
        flushReports();
    }

    /** A snapshot of the currently loaded player ids. */
    public List<UUID> loadedIds() {
        return new ArrayList<>(loaded.keySet());
    }

    // ------------------------------------------------------------------
    // Failure reporting. Reports are collected under the lock and delivered
    // after it is released, so a listener can never deadlock the cache.
    // ------------------------------------------------------------------

    private final ThreadLocal<List<PersistenceFailure>> deferredReports = ThreadLocal.withInitial(ArrayList::new);

    private void dropPendingLocked(UUID playerId, String reason) {
        List<UnaryOperator<T>> dropped = pending.remove(playerId);
        if (dropped != null && !dropped.isEmpty()) {
            reportLater(playerId, PersistenceFailure.Kind.MUTATION_REJECTED,
                    dropped.size() + " queued change(s) not applied: " + reason);
        }
    }

    private void reportLater(UUID playerId, PersistenceFailure.Kind kind, String detail) {
        deferredReports.get().add(new PersistenceFailure(playerId, kind, detail));
    }

    private void report(UUID playerId, PersistenceFailure.Kind kind, String detail) {
        reportLater(playerId, kind, detail);
        flushReports();
    }

    private void flushReports() {
        List<PersistenceFailure> reports = deferredReports.get();
        if (reports.isEmpty()) {
            return;
        }
        List<PersistenceFailure> copy = List.copyOf(reports);
        reports.clear();
        Consumer<PersistenceFailure> listener = failureListener;
        for (PersistenceFailure failure : copy) {
            failureCount.incrementAndGet();
            try {
                listener.accept(failure);
            } catch (RuntimeException ignored) {
                // A faulty listener must not break persistence.
            }
        }
    }
}
