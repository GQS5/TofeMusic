package com.tofemusic.stats;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Persistence tests for {@link StatsStore}: per-player round trips, atomic
 * writes, malformed-file tolerance, and player independence.
 */
class StatsStoreTest {

    private static final Logger LOGGER = Logger.getLogger("TofeMusic-Test");

    @TempDir
    Path tempDir;

    private StatsStore store;

    @AfterEach
    void tearDown() {
        if (store != null) {
            store.shutdown();
        }
    }

    private Path statsDir() {
        return tempDir.resolve("stats");
    }

    private StatsStore newStore() {
        store = new StatsStore(statsDir(), LOGGER);
        store.loadAll();
        return store;
    }

    private void seed(StatsStore store, UUID playerId, String song, String artist, long start, long stop) {
        PlayerStatsData data = store.getOrCreate(playerId);
        data.recordSongStart(song, artist, start);
        data.stop(stop);
        store.save(playerId);
    }

    @Test
    void roundTripPersistsAndReloadsAllFields() throws IOException {
        UUID playerId = UUID.randomUUID();
        StatsStore store = newStore();
        seed(store, playerId, "bad-apple", "Zun", 1000, 3000);
        seed(store, playerId, "bad-apple", "Zun", 3000, 4000);
        seed(store, playerId, "summer-breeze", "Zed", 4000, 6000);
        store.flush();

        assertTrue(Files.isRegularFile(statsDir().resolve(playerId + ".yml")));

        StatsStore reloaded = newStore();
        PlayerStats stats = reloaded.get(playerId).snapshot();
        assertEquals(3, stats.songsPlayed());
        assertEquals(5000, stats.totalListeningMillis());
        assertEquals("bad-apple", stats.mostPlayedSong());
        assertEquals(2, stats.mostPlayedSongCount());
        assertEquals(List.of("summer-breeze", "bad-apple"), stats.recentlyPlayed());
        assertEquals(1000L, stats.firstSeen().get("bad-apple"));
        assertEquals("Zun", stats.mostPlayedArtist());
    }

    @Test
    void playersAreStoredIndependently() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        StatsStore store = newStore();
        seed(store, a, "alpha", "Ace", 1000, 2000);
        seed(store, b, "beta", "Bee", 1000, 4000);
        store.flush();

        assertEquals(1, store.get(a).snapshot().songsPlayed());
        assertEquals(1, store.get(b).snapshot().songsPlayed());
        assertEquals("alpha", store.get(a).snapshot().mostPlayedSong());
        assertEquals("beta", store.get(b).snapshot().mostPlayedSong());
        assertEquals(1000, store.get(a).snapshot().totalListeningMillis());
        assertEquals(3000, store.get(b).snapshot().totalListeningMillis());
    }

    @Test
    void atomicWritesLeaveNoTempFilesBehind() throws IOException {
        UUID playerId = UUID.randomUUID();
        StatsStore store = newStore();
        seed(store, playerId, "alpha", "Ace", 1000, 2000);
        store.flush();

        try (var stream = Files.list(statsDir())) {
            assertFalse(stream.anyMatch(p -> p.getFileName().toString().contains(".tmp.")),
                    "no leftover temp files after an atomic write");
        }
    }

    @Test
    void malformedFileIsSkippedWithoutThrowing() throws IOException {
        Files.createDirectories(statsDir());
        Files.writeString(statsDir().resolve(UUID.randomUUID() + ".yml"), "listening-ms: not-a-number\n");
        StatsStore store = newStore();
        assertEquals(0, store.size());
    }

    @Test
    void nonUuidFileIsSkippedWithoutThrowing() throws IOException {
        Files.createDirectories(statsDir());
        Files.writeString(statsDir().resolve("notes.txt"), "not stats");
        newStore();
    }

    @Test
    void unknownPlayerHasNoRecordedStats() {
        StatsStore store = newStore();
        assertFalse(store.contains(UUID.randomUUID()));
        assertNull(store.get(UUID.randomUUID()));
    }

    @Test
    void saveWithNoRecordedPlayerIsNoop() {
        StatsStore store = newStore();
        store.save(UUID.randomUUID());
        store.flush();
    }
}
