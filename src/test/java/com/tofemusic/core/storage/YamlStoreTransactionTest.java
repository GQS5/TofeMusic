package com.tofemusic.core.storage;

import com.tofemusic.model.RepeatMode;
import com.tofemusic.modules.group.GroupPlaybackMode;
import com.tofemusic.modules.group.GroupRegion;
import com.tofemusic.modules.group.GroupRegionManager;
import com.tofemusic.modules.group.GroupResult;
import com.tofemusic.modules.group.RegionBounds;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R-04 regression: {@link YamlStore} updates are transactional and ordered. */
@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class YamlStoreTransactionTest {

    private static final Logger LOGGER = Logger.getLogger("yaml-store-transaction-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    /** Runs submitted tasks one at a time, when the test says so. */
    static final class ManualExecutor extends AbstractExecutorService {
        final Deque<Runnable> tasks = new ArrayDeque<>();

        @Override
        public void execute(Runnable command) {
            tasks.add(command);
        }

        void runNext() {
            tasks.poll().run();
        }

        void runAll() {
            while (!tasks.isEmpty()) {
                runNext();
            }
        }

        @Override
        public void shutdown() {
        }

        @Override
        public List<Runnable> shutdownNow() {
            return List.of();
        }

        @Override
        public boolean isShutdown() {
            return false;
        }

        @Override
        public boolean isTerminated() {
            return false;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return true;
        }
    }

    @TempDir
    Path dir;

    private final ManualExecutor io = new ManualExecutor();

    private Path file() {
        return dir.resolve("regions.yml");
    }

    private YamlStore loadedStore(String initialYaml) throws IOException {
        if (initialYaml != null) {
            Files.writeString(file(), initialYaml);
        }
        YamlStore store = new YamlStore(StorageDomain.REGIONS, file(), io, LOGGER);
        store.load();
        return store;
    }

    private void breakWrites() throws IOException {
        Files.createDirectories(dir.resolve("regions.yml.tmp"));
    }

    private void repairWrites() throws IOException {
        Files.delete(dir.resolve("regions.yml.tmp"));
    }

    private YamlConfiguration onDisk() {
        return YamlConfiguration.loadConfiguration(file().toFile());
    }

    @Test
    void aFailedChangeIsNotPersistedByTheNextWrite() throws IOException {
        YamlStore store = loadedStore("keep: 1\n");

        CompletableFuture<YamlStore.SaveResult> ghost = store.updateAsync(d -> d.set("ghost", true));
        breakWrites();
        io.runNext();
        repairWrites();
        CompletableFuture<YamlStore.SaveResult> real = store.updateAsync(d -> d.set("real", true));
        io.runAll();

        assertFalse(ghost.join().saved());
        assertTrue(real.join().saved());
        YamlConfiguration disk = onDisk();
        assertEquals(1, disk.getInt("keep"));
        assertTrue(disk.getBoolean("real"));
        assertFalse(disk.contains("ghost"), "a change reported as failed reached the file");
        assertFalse(store.data().contains("ghost"), "a failed change stayed in memory");
    }

    @Test
    void onlyTheFailedChangeIsUndoneWhenChangesInterleave() throws IOException {
        YamlStore store = loadedStore("keep: 1\n");

        CompletableFuture<YamlStore.SaveResult> a = store.updateAsync(d -> d.set("a", 1));
        CompletableFuture<YamlStore.SaveResult> b = store.updateAsync(d -> d.set("b", 2));
        CompletableFuture<YamlStore.SaveResult> c = store.updateAsync(d -> d.set("c", 3));
        io.runNext();
        breakWrites();
        io.runNext();
        repairWrites();
        io.runNext();

        assertTrue(a.join().saved());
        assertFalse(b.join().saved());
        assertTrue(c.join().saved());
        YamlConfiguration disk = onDisk();
        assertEquals(1, disk.getInt("a"));
        assertFalse(disk.contains("b"));
        assertEquals(3, disk.getInt("c"));
        assertEquals(disk.getValues(true), store.data().getValues(true), "memory equals the file");
    }

    @Test
    void anExistingFileCannotBeChangedBeforeItWasLoaded() throws IOException {
        Files.writeString(file(), "worlds:\n  a: calm\nfade: 2000\n");
        byte[] original = Files.readAllBytes(file());
        YamlStore store = new YamlStore(StorageDomain.DEFAULT_MUSIC, file(), io, LOGGER);

        CompletableFuture<YamlStore.SaveResult> early = store.updateAsync(d -> d.set("global", "x"));
        io.runAll();

        assertFalse(early.join().saved());
        assertTrue(java.util.Arrays.equals(original, Files.readAllBytes(file())));
    }

    @Test
    void concurrentWritersNeverLetAnOlderSnapshotWin() throws Exception {
        ExecutorService realIo = Executors.newSingleThreadExecutor();
        try {
            YamlStore store = new YamlStore(StorageDomain.REGIONS, file(), realIo, LOGGER);
            store.load();
            int threads = 6;
            int perThread = 40;
            ExecutorService writers = Executors.newFixedThreadPool(threads);
            CountDownLatch start = new CountDownLatch(1);
            List<CompletableFuture<YamlStore.SaveResult>> results = new java.util.concurrent.CopyOnWriteArrayList<>();
            for (int t = 0; t < threads; t++) {
                int thread = t;
                writers.execute(() -> {
                    try {
                        start.await();
                    } catch (InterruptedException e) {
                        return;
                    }
                    for (int i = 0; i < perThread; i++) {
                        int value = i;
                        results.add(store.updateAsync(d -> {
                            d.set("t" + thread, value);
                            d.set("counter", d.getInt("counter") + 1);
                        }));
                    }
                });
            }
            start.countDown();
            writers.shutdown();
            assertTrue(writers.awaitTermination(30, TimeUnit.SECONDS));
            CompletableFuture.allOf(results.toArray(CompletableFuture[]::new)).join();

            YamlConfiguration disk = onDisk();
            assertEquals(threads * perThread, disk.getInt("counter"));
            for (int t = 0; t < threads; t++) {
                assertEquals(perThread - 1, disk.getInt("t" + t));
            }
            assertEquals(disk.getValues(true), store.data().getValues(true));
        } finally {
            realIo.shutdownNow();
        }
    }

    // ------------------------------------------------------------------
    // Owners: undo only the failed change.
    // ------------------------------------------------------------------

    private static GroupRegion region(String name, UUID world, int x, String playlist) {
        return new GroupRegion(name, world, RegionBounds.between(x, 0, 0, x + 5, 5, 5),
                GroupPlaybackMode.SYNC, playlist, RepeatMode.NONE, 1L);
    }

    @Test
    void aFailedRegionUpdateDoesNotRevertANewerSuccessfulUpdate() throws IOException {
        YamlStore store = loadedStore(null);
        GroupRegionManager regions = new GroupRegionManager(10, 1_000_000, LOGGER);
        regions.attach(store);
        regions.applyLoaded(store.data());
        UUID world = UUID.randomUUID();
        regions.create(region("hall", world, 0, "p0"));
        io.runAll();

        CompletableFuture<GroupResult> first = regions.update(region("hall", world, 0, "p1"));
        CompletableFuture<GroupResult> second = regions.update(region("hall", world, 0, "p2"));
        breakWrites();
        io.runNext();
        repairWrites();
        io.runAll();

        assertInstanceOf(GroupResult.Rejected.class, first.join());
        assertInstanceOf(GroupResult.RegionSaved.class, second.join());
        assertEquals("p2", regions.find("hall").orElseThrow().playlist());
        assertEquals("p2", onDisk().getString("regions.hall.playlist"));
    }

    @Test
    void aFailedDeleteIsPutBackAndARestartStillHasTheRegion() throws IOException {
        YamlStore store = loadedStore(null);
        GroupRegionManager regions = new GroupRegionManager(10, 1_000_000, LOGGER);
        regions.attach(store);
        regions.applyLoaded(store.data());
        UUID world = UUID.randomUUID();
        regions.create(region("hall", world, 0, "p0"));
        regions.create(region("yard", world, 100, "p0"));
        io.runAll();

        CompletableFuture<GroupResult> delete = regions.delete("hall");
        breakWrites();
        io.runNext();
        repairWrites();
        // An unrelated later save must not delete the region from disk.
        regions.update(region("yard", world, 100, "p9"));
        io.runAll();

        assertInstanceOf(GroupResult.Rejected.class, delete.join());
        assertTrue(regions.find("hall").isPresent());
        YamlStore restarted = new YamlStore(StorageDomain.REGIONS, file(), io, LOGGER);
        restarted.load();
        assertTrue(restarted.data().contains("regions.hall"), "the region vanished after a restart");
        assertEquals("p9", restarted.data().getString("regions.yard.playlist"));
    }

    @Test
    void regionChangesAreRefusedUntilTheStoredRegionsAreLoaded() throws IOException {
        Files.writeString(file(), "regions: {}\n");
        YamlStore store = new YamlStore(StorageDomain.REGIONS, file(), io, LOGGER);
        GroupRegionManager regions = new GroupRegionManager(10, 1_000_000, LOGGER);
        regions.attach(store);

        GroupResult result = regions.create(region("hall", UUID.randomUUID(), 0, "p0")).join();

        GroupResult.Rejected rejected = assertInstanceOf(GroupResult.Rejected.class, result);
        assertEquals(GroupResult.Reason.NOT_READY, rejected.reason());
        assertTrue(regions.regions().isEmpty());
        assertNull(onDisk().getConfigurationSection("regions.hall"));
    }
}
