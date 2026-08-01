package com.tofemusic.stats;

import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Song;
import com.tofemusic.model.SongMetadata;
import com.tofemusic.model.TempoMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Event-driven tests for {@link PlayerStatsTracker}: play counting, most-played
 * calculation, listening-time accumulation, recent ordering, first-seen
 * tracking, pause/resume behavior, and snapshot immutability. A controllable
 * clock makes timing deterministic.
 */
class PlayerStatsTrackerTest {

    private static final Logger LOGGER = Logger.getLogger("TofeMusic-Test");
    private static final UUID PID = UUID.randomUUID();

    @TempDir
    Path tempDir;

    private final AtomicLong now = new AtomicLong(1_000_000L);
    private StatsStore store;
    private PlayerStatsTracker tracker;

    @AfterEach
    void tearDown() {
        if (store != null) {
            store.shutdown();
        }
    }

    private PlayerStatsTracker newTracker() {
        store = new StatsStore(tempDir.resolve("stats"), LOGGER);
        store.loadAll();
        tracker = new PlayerStatsTracker(store, now::get);
        return tracker;
    }

    private static PlaybackSession session(UUID playerId, Song song) {
        return new PlaybackSession(UUID.randomUUID(), playerId, song, LoopPolicy.disabled(),
                0, PlaybackState.PLAYING, 0, 0);
    }

    private static Song song(String id, String author) {
        return new Song(id, new SongMetadata("", author, "", "", 10, 4, false, 0, 0, 5),
                TempoMap.constant(10), 10, List.of(), List.of());
    }

    @Test
    void songPlayIncrementsCountAndMostPlayed() {
        newTracker();
        tracker.onStart(session(PID, song("alpha", "Zed")));
        tracker.onStart(session(PID, song("beta", "Ace")));
        tracker.onStart(session(PID, song("alpha", "Zed")));

        PlayerStats stats = tracker.getStats(PID);
        assertEquals(3, stats.songsPlayed());
        assertEquals("alpha", stats.mostPlayedSong());
        assertEquals(2, stats.mostPlayedSongCount());
    }

    @Test
    void mostPlayedTieBreaksAlphabetically() {
        newTracker();
        tracker.onStart(session(PID, song("bravo", "Zed")));
        tracker.onStart(session(PID, song("alpha", "Ace")));
        tracker.onStart(session(PID, song("bravo", "Zed")));
        tracker.onStart(session(PID, song("alpha", "Ace")));

        PlayerStats stats = tracker.getStats(PID);
        assertEquals("alpha", stats.mostPlayedSong(), "equal counts break alphabetically");
    }

    @Test
    void mostPlayedArtistIsRecordedFromMetadata() {
        newTracker();
        tracker.onStart(session(PID, song("a", "Zed")));
        tracker.onStart(session(PID, song("b", "Ace")));
        tracker.onStart(session(PID, song("c", "Zed")));

        PlayerStats stats = tracker.getStats(PID);
        assertEquals("Zed", stats.mostPlayedArtist());
    }

    @Test
    void listeningTimeAccumulatesBetweenStartAndStop() {
        newTracker();
        tracker.onStart(session(PID, song("alpha", "Zed")));
        now.set(now.get() + 12_000);
        tracker.onStop(session(PID, song("alpha", "Zed")));
        tracker.onStart(session(PID, song("beta", "Ace")));
        now.set(now.get() + 8_000);
        tracker.onFinish(session(PID, song("beta", "Ace")));

        assertEquals(20_000, tracker.getStats(PID).totalListeningMillis());
    }

    @Test
    void pauseFreezesListeningTimeAndResumeContinues() {
        newTracker();
        tracker.onStart(session(PID, song("alpha", "Zed")));
        now.set(now.get() + 10_000);
        tracker.onPause(session(PID, song("alpha", "Zed")));
        now.set(now.get() + 50_000); // paused: no accumulation
        tracker.onResume(session(PID, song("alpha", "Zed")));
        now.set(now.get() + 5_000);
        tracker.onStop(session(PID, song("alpha", "Zed")));

        PlayerStats stats = tracker.getStats(PID);
        assertEquals(15_000, stats.totalListeningMillis(), "paused time is excluded");
        assertEquals(PlaybackState.STOPPED, stats.currentPlayback().state());
    }

    @Test
    void onFinishFinalizesOnceAndStopDoesNotDoubleCount() {
        newTracker();
        tracker.onStart(session(PID, song("alpha", "Zed")));
        now.set(now.get() + 7_000);
        tracker.onFinish(session(PID, song("alpha", "Zed")));
        tracker.onStop(session(PID, song("alpha", "Zed")));

        assertEquals(7_000, tracker.getStats(PID).totalListeningMillis());
    }

    @Test
    void recentlyPlayedKeepsNewestFirstAndDedupes() {
        newTracker();
        tracker.onStart(session(PID, song("alpha", "Zed")));
        tracker.onStart(session(PID, song("beta", "Ace")));
        tracker.onStart(session(PID, song("gamma", "Bee")));
        assertEquals(List.of("gamma", "beta", "alpha"), tracker.getStats(PID).recentlyPlayed());

        tracker.onStart(session(PID, song("alpha", "Zed")));
        assertEquals(List.of("alpha", "gamma", "beta"), tracker.getStats(PID).recentlyPlayed());
    }

    @Test
    void recentlyPlayedIsCapped() {
        newTracker();
        for (int i = 0; i < PlayerStats.RECENT_CAP + 5; i++) {
            tracker.onStart(session(PID, song("song-" + i, "Zed")));
        }
        List<String> recent = tracker.getStats(PID).recentlyPlayed();
        assertEquals(PlayerStats.RECENT_CAP, recent.size());
        assertEquals("song-" + (PlayerStats.RECENT_CAP + 4), recent.get(0), "newest first");
    }

    @Test
    void firstSeenKeepsTheOriginalTimestamp() {
        newTracker();
        long first = now.get();
        tracker.onStart(session(PID, song("alpha", "Zed")));
        now.set(now.get() + 60_000);
        tracker.onStart(session(PID, song("alpha", "Zed")));

        Map<String, Long> firstSeen = tracker.getStats(PID).firstSeen();
        assertEquals(first, firstSeen.get("alpha"));
    }

    @Test
    void snapshotReflectsCurrentPlayback() {
        newTracker();
        tracker.onStart(session(PID, song("alpha", "Zed")));
        PlayerStats.CurrentPlayback current = tracker.getStats(PID).currentPlayback();
        assertEquals("alpha", current.songId());
        assertEquals("Zed", current.artist());
        assertEquals(PlaybackState.PLAYING, current.state());
    }

    @Test
    void emptyPlayerHasZeroedSnapshot() {
        newTracker();
        PlayerStats stats = tracker.getStats(UUID.randomUUID());
        assertEquals(0, stats.songsPlayed());
        assertEquals(0, stats.totalListeningMillis());
        assertNull(stats.mostPlayedSong());
        assertNull(stats.mostPlayedArtist());
        assertTrue(stats.recentlyPlayed().isEmpty());
        assertTrue(stats.firstSeen().isEmpty());
        assertFalse(stats.currentPlayback().isActive());
    }

    @Test
    void nullPlayerReturnsEmptySnapshot() {
        newTracker();
        assertEquals(PlayerStats.empty(), tracker.getStats(null));
    }

    @Test
    void snapshotsAreImmutable() {
        newTracker();
        tracker.onStart(session(PID, song("alpha", "Zed")));
        PlayerStats stats = tracker.getStats(PID);
        assertThrows(UnsupportedOperationException.class, () -> stats.recentlyPlayed().add("x"));
        assertThrows(UnsupportedOperationException.class, () -> stats.firstSeen().put("x", 1L));
    }

    @Test
    void persistQueuesAWriteButIsNonBlocking() {
        newTracker();
        tracker.onStart(session(PID, song("alpha", "Zed")));
        store.flush();
        assertTrue(java.nio.file.Files.isRegularFile(tempDir.resolve("stats").resolve(PID + ".yml")));
    }
}
