package com.tofemusic.stats;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R-01 regression: statistics on disk are never replaced by an empty record. */
class StatsDataIntegrityTest {

    private static final Logger LOGGER = Logger.getLogger("TofeMusic-Test");

    @TempDir
    Path tempDir;

    private final List<StatsStore> stores = new ArrayList<>();

    @AfterEach
    void tearDown() {
        stores.forEach(StatsStore::shutdown);
    }

    private Path dir() {
        return tempDir.resolve("stats");
    }

    private StatsStore open() {
        StatsStore store = new StatsStore(dir(), LOGGER);
        stores.add(store);
        store.loadAll();
        return store;
    }

    private void seed(UUID playerId, int plays) {
        StatsStore seed = new StatsStore(dir(), LOGGER);
        seed.loadAll();
        for (int i = 0; i < plays; i++) {
            seed.update(playerId, data -> data.recordSongStart("song", "artist", 1_000L));
        }
        seed.shutdown();
    }

    private int playsOnDisk(UUID playerId) {
        StatsStore store = open();
        PlayerStatsData data = store.get(playerId);
        assertNotNull(data, "no stats on disk");
        return data.songsPlayed();
    }

    @Test
    void songStartAfterQuitAddsToTheFileInsteadOfReplacingIt() {
        UUID playerId = UUID.randomUUID();
        seed(playerId, 3);
        StatsStore store = open();
        store.preload(playerId);
        store.flush();
        store.unload(playerId); // the player quits

        // An orphaned engine session reports its start after the quit.
        store.update(playerId, data -> data.recordSongStart("late", "artist", 2_000L));
        store.flush();
        store.flush();

        assertEquals(4, playsOnDisk(playerId));
    }

    @Test
    void quitDuringLoadKeepsTheRecord() {
        UUID playerId = UUID.randomUUID();
        seed(playerId, 2);
        StatsStore store = open();
        store.unload(playerId);
        store.preload(playerId);   // rejoin starts a load...
        store.unload(playerId);    // ...and the player quits before it lands
        store.update(playerId, data -> data.recordSongStart("late", "artist", 2_000L));
        store.flush();
        store.flush();

        assertEquals(3, playsOnDisk(playerId));
    }

    @Test
    void concurrentUpdatesAreAllPersisted() throws InterruptedException {
        UUID playerId = UUID.randomUUID();
        StatsStore store = open();
        int threads = 8;
        int perThread = 50;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        for (int t = 0; t < threads; t++) {
            pool.execute(() -> {
                try {
                    start.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int i = 0; i < perThread; i++) {
                    store.update(playerId, data -> data.recordSongStart("s", "a", 1L));
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));
        store.flush();

        assertEquals(threads * perThread, store.get(playerId).songsPlayed());
        assertEquals(threads * perThread, playsOnDisk(playerId));
    }
}
