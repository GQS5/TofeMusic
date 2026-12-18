package com.tofemusic.storage;

import com.tofemusic.storage.PlayerDataCache.LoadResult;
import com.tofemusic.storage.PlayerDataCache.LoadState;
import com.tofemusic.storage.PlayerDataCache.MutationStatus;
import com.tofemusic.storage.PlayerDataCache.PersistenceFailure;
import com.tofemusic.storage.PlayerDataCache.WriteMode;
import com.tofemusic.storage.PlayerDataCache.WriteOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-01 regression: load states, deferral, quarantine, retries and failure
 * reporting of the per-player cache, driven by a manually stepped executor.
 */
class PlayerDataCacheTest {

    /** Runs queued tasks only when told to. */
    static final class ManualExecutor implements Executor {
        final Deque<Runnable> tasks = new ArrayDeque<>();
        boolean closed;

        @Override
        public void execute(Runnable command) {
            if (closed) {
                throw new RejectedExecutionException("closed");
            }
            tasks.add(command);
        }

        void runAll() {
            while (!tasks.isEmpty()) {
                tasks.poll().run();
            }
        }
    }

    /** An in-memory "disk" of integer values with scripted read results. */
    static final class Disk {
        final Map<UUID, Integer> files = new HashMap<>();
        final Deque<LoadResult<Integer>> scripted = new ArrayDeque<>();
        final List<String> writes = new ArrayList<>();

        LoadResult<Integer> read(UUID id) {
            if (!scripted.isEmpty()) {
                return scripted.poll();
            }
            Integer value = files.get(id);
            return value == null ? new LoadResult.NotFound<>() : new LoadResult.Found<>(value);
        }
    }

    private final ManualExecutor io = new ManualExecutor();
    private final Disk disk = new Disk();
    private final List<PersistenceFailure> failures = new ArrayList<>();
    private PlayerDataCache<Integer> cache;

    private PlayerDataCache<Integer> newCache() {
        cache = new PlayerDataCache<>(io, disk::read, () -> 0, (id, value, ticket) -> io.execute(() -> cache.runWrite(id, ticket, mode -> {
            disk.writes.add(mode + ":" + value);
            disk.files.put(id, value);
            return WriteOutcome.WRITTEN;
        })));
        cache.setFailureListener(failures::add);
        return cache;
    }

    @Test
    void mutationOfAnUnloadedEntryIsAppliedToTheDiskValue() {
        UUID id = UUID.randomUUID();
        disk.files.put(id, 40);
        newCache();

        PlayerDataCache.MutationResult<Integer> result = cache.mutateResult(id, v -> v + 1);
        assertEquals(MutationStatus.DEFERRED, result.status());
        assertEquals(LoadState.LOADING, cache.state(id));
        io.runAll();

        assertEquals(41, disk.files.get(id));
        assertEquals(LoadState.LOADED, cache.state(id));
    }

    @Test
    void corruptFileRejectsMutationsAndIsNeverWritten() {
        UUID id = UUID.randomUUID();
        disk.files.put(id, 7);
        disk.scripted.add(new LoadResult.Corrupt<>("bad yaml"));
        newCache();

        cache.mutate(id, v -> v + 1);
        io.runAll();
        assertEquals(LoadState.CORRUPT, cache.state(id));
        assertEquals(MutationStatus.REJECTED, cache.mutateResult(id, v -> v + 1).status());
        io.runAll();

        assertEquals(7, disk.files.get(id));
        assertTrue(disk.writes.isEmpty());
        assertTrue(failures.stream().anyMatch(f -> f.kind() == PersistenceFailure.Kind.LOAD_CORRUPT));
        assertTrue(failures.stream().anyMatch(f -> f.kind() == PersistenceFailure.Kind.MUTATION_REJECTED));
    }

    @Test
    void transientReadFailureIsRetriedAndTheChangeLandsOnTheRealValue() {
        UUID id = UUID.randomUUID();
        disk.files.put(id, 10);
        disk.scripted.add(new LoadResult.Failed<>("locked"));
        newCache();

        cache.mutate(id, v -> v * 2);
        io.runAll();

        assertEquals(20, disk.files.get(id));
        assertEquals(LoadState.LOADED, cache.state(id));
    }

    @Test
    void persistentReadFailureDropsTheChangeExplicitlyAndKeepsTheFile() {
        UUID id = UUID.randomUUID();
        disk.files.put(id, 10);
        for (int i = 0; i < 3; i++) {
            disk.scripted.add(new LoadResult.Failed<>("locked"));
        }
        newCache();

        cache.mutate(id, v -> v * 2);
        io.runAll();

        assertEquals(10, disk.files.get(id));
        assertTrue(disk.writes.isEmpty());
        assertEquals(LoadState.LOAD_FAILED, cache.state(id));
        assertTrue(failures.stream().anyMatch(f -> f.kind() == PersistenceFailure.Kind.MUTATION_REJECTED));

        // A later access retries the read and succeeds.
        cache.mutate(id, v -> v + 1);
        io.runAll();
        assertEquals(11, disk.files.get(id));
    }

    @Test
    void readsNeverStoreDefaults() {
        UUID id = UUID.randomUUID();
        disk.files.put(id, 99);
        newCache();

        assertEquals(0, cache.getOrDefault(id, 0));
        assertFalse(cache.contains(id));
        cache.preload(id);
        io.runAll();
        assertEquals(99, cache.peek(id));
    }

    @Test
    void scannedDirectoryConfirmsANewPlayerAndWritesCreateNew() {
        UUID id = UUID.randomUUID();
        newCache();
        cache.markScanned();

        assertEquals(MutationStatus.APPLIED, cache.mutateResult(id, v -> v + 5).status());
        io.runAll();

        assertEquals(List.of("CREATE_NEW:5"), disk.writes);
        cache.mutate(id, v -> v + 1);
        io.runAll();
        assertEquals("REPLACE:6", disk.writes.get(1));
    }

    @Test
    void scannedFileIsReadBeforeAChange() {
        UUID id = UUID.randomUUID();
        disk.files.put(id, 50);
        newCache();
        cache.markCorrupt(UUID.randomUUID(), "other");
        cache.putLoaded(id, 50);
        cache.markScanned();
        cache.unload(id);

        assertEquals(MutationStatus.DEFERRED, cache.mutateResult(id, v -> v + 1).status());
        io.runAll();
        assertEquals(51, disk.files.get(id));
        // The player is offline: the on-demand entry is not kept in memory.
        assertFalse(cache.contains(id));
    }

    @Test
    void writesReachTheSaverInMutationOrder() {
        UUID id = UUID.randomUUID();
        newCache();
        cache.putLoaded(id, 0);
        for (int i = 1; i <= 5; i++) {
            int value = i;
            cache.mutate(id, v -> value);
        }
        io.runAll();
        assertEquals(5, disk.files.get(id));
        assertEquals(List.of("REPLACE:1", "REPLACE:2", "REPLACE:3", "REPLACE:4", "REPLACE:5"), disk.writes);
    }

    @Test
    void failedWriteIsReportedAndRetriedBeforeEviction() {
        UUID id = UUID.randomUUID();
        List<WriteMode> attempts = new ArrayList<>();
        boolean[] fail = {true};
        cache = new PlayerDataCache<>(io, disk::read, () -> 0, (pid, value, ticket) -> io.execute(() -> cache.runWrite(pid, ticket, mode -> {
            attempts.add(mode);
            if (fail[0]) {
                return WriteOutcome.FAILED;
            }
            disk.files.put(pid, value);
            return WriteOutcome.WRITTEN;
        })));
        cache.setFailureListener(failures::add);
        cache.putLoaded(id, 1);

        cache.mutate(id, v -> 2);
        io.runAll();
        assertEquals(1, failures.size());
        assertEquals(PersistenceFailure.Kind.WRITE_FAILED, failures.get(0).kind());
        assertEquals(1, cache.failureCount());

        fail[0] = false;
        cache.unload(id);
        io.runAll();
        assertEquals(2, disk.files.get(id));
        assertEquals(2, attempts.size());
    }

    @Test
    void writeAfterShutdownIsReportedNotSilentlyLost() {
        UUID id = UUID.randomUUID();
        newCache();
        cache.putLoaded(id, 1);
        io.closed = true;

        cache.mutate(id, v -> 2);

        assertEquals(1, failures.size());
        assertEquals(PersistenceFailure.Kind.WRITE_REJECTED, failures.get(0).kind());
    }

    @Test
    void createNewConflictKeepsTheForeignFileAndRereadsIt() {
        UUID id = UUID.randomUUID();
        cache = new PlayerDataCache<>(io, disk::read, () -> 0, (pid, value, ticket) -> io.execute(() ->
                cache.runWrite(pid, ticket, mode -> WriteOutcome.CONFLICT)));
        cache.setFailureListener(failures::add);
        cache.markScanned();

        cache.mutate(id, v -> 3);
        disk.files.put(id, 80); // an admin copied a file in meanwhile
        io.runAll();

        assertEquals(PersistenceFailure.Kind.WRITE_CONFLICT, failures.get(0).kind());
        assertNull(cache.peek(id));
        cache.preload(id);
        io.runAll();
        assertEquals(80, cache.peek(id));
    }

    @Test
    void realFilesStoreDistinguishesMissingCorruptAndUnreadable(@TempDir Path dir) throws IOException {
        Path missing = dir.resolve("missing.yml");
        Path corrupt = dir.resolve("corrupt.yml");
        Path folder = dir.resolve("folder.yml");
        Files.writeString(corrupt, "x");
        Files.createDirectories(folder);
        PlayerFiles.Parser<Integer> parser = content -> {
            throw new PlayerFiles.FormatProblem("bad", null);
        };

        assertTrue(PlayerFiles.read(missing, parser) instanceof LoadResult.NotFound);
        assertTrue(PlayerFiles.read(corrupt, parser) instanceof LoadResult.Corrupt);
        assertTrue(PlayerFiles.read(folder, parser) instanceof LoadResult.Corrupt);
    }

    @Test
    void createNewWriteNeverReplacesAnExistingFile(@TempDir Path dir) throws IOException {
        Path target = dir.resolve("p.yml");
        Files.writeString(target, "original");
        Logger logger = Logger.getLogger("TofeMusic-Test");

        assertEquals(WriteOutcome.CONFLICT,
                PlayerFiles.write(dir, target, "new", WriteMode.CREATE_NEW, logger, "test"));
        assertEquals("original", Files.readString(target));
        assertEquals(WriteOutcome.WRITTEN,
                PlayerFiles.write(dir, target, "new", WriteMode.REPLACE, logger, "test"));
        assertEquals("new", Files.readString(target));
        try (var files = Files.list(dir)) {
            assertEquals(1, files.count(), "temp files must not leak");
        }
    }
}
