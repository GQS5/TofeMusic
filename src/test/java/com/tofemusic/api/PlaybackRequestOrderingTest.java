package com.tofemusic.api;

import com.tofemusic.engine.PlaybackDispatcher;
import com.tofemusic.engine.PlaybackEngine;
import com.tofemusic.engine.SongCache;
import com.tofemusic.engine.SongLibrary;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.Song;
import com.tofemusic.parser.SongParser;
import com.tofemusic.parser.nbs.NbsSongParser;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-03: playback requests for one player take effect in the order they were
 * made, even when an earlier request is still loading its song. A gated song
 * parser holds the "slow" song's load open, so every interleaving below is
 * deterministic: the earlier request always finishes loading last.
 *
 * <p>Only the pre-existing API surface is used here, so the same tests run
 * unchanged against the pre-fix code (where they fail).
 */
@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class PlaybackRequestOrderingTest {

    private static final Logger LOGGER = Logger.getLogger("TofeMusic-Test");
    private static final UUID PID = UUID.randomUUID();

    @TempDir
    Path songsDir;

    private final CountDownLatch gate = new CountDownLatch(1);
    private PlaybackDispatcher dispatcher;
    private SongLibrary library;
    private TofeMusicApi api;

    /** Parses ".gnbs" files as NBS, but only once the test opens the gate. */
    private final class GatedParser implements SongParser {
        private final NbsSongParser delegate = new NbsSongParser();

        @Override
        public String format() {
            return "gated-nbs";
        }

        @Override
        public Set<String> extensions() {
            return Set.of("gnbs");
        }

        @Override
        public Song parse(String songId, InputStream input) throws com.tofemusic.parser.ParserException {
            try {
                gate.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return delegate.parse(songId, input);
        }
    }

    @BeforeEach
    void setUp() throws IOException {
        writeSong("fast.nbs", "fast");
        writeSong("other.nbs", "other");
        writeSong("slow.gnbs", "slow");
        List<SongParser> parsers = new ArrayList<>();
        parsers.add(new NbsSongParser());
        parsers.add(new GatedParser());
        library = new SongLibrary(songsDir, new SongCache(100), parsers, LOGGER);
        // Pre-load the fast songs so their requests never queue behind the gate.
        assertTrue(library.load("fast").isPresent());
        assertTrue(library.load("other").isPresent());
        dispatcher = new PlaybackDispatcher(new PlaybackEngine(new TestSongs.CountingNotePlayer()),
                new TestSongs.FakePlatform(), 1);
        dispatcher.start();
        api = new TofeMusicApi(dispatcher, library);
    }

    @AfterEach
    void tearDown() {
        gate.countDown();
        api.shutdown();
    }

    private void writeSong(String file, String name) throws IOException {
        List<int[]> notes = new ArrayList<>();
        for (int t = 0; t < 400; t++) {
            notes.add(new int[]{t, 0, 0, 45});
        }
        try (OutputStream out = Files.newOutputStream(songsDir.resolve(file))) {
            TestSongs.writeNbs(out, new TestSongs.NbsSpec(400, 1, 10.0, name, "test", "test", "test",
                    false, 0, 0, notes));
        }
    }

    /** Lets the slow load finish and waits until its start attempt ran on the owner thread. */
    private void releaseAndSettle(CompletableFuture<?> slow) throws Exception {
        gate.countDown();
        slow.get(10, TimeUnit.SECONDS);
        dispatcher.submit(() -> null);
    }

    private Optional<String> playing() {
        return api.getSession(PID).map(PlaybackSession::getSong).map(Song::id);
    }

    @Test
    void laterPlayWinsOverEarlierSlowerPlay() throws Exception {
        CompletableFuture<PlaybackStartResult> slow = api.play(PID, "slow", true);
        PlaybackStartResult fast = api.play(PID, "fast", true).get(10, TimeUnit.SECONDS);
        assertTrue(fast instanceof PlaybackStartResult.Started, "fast start: " + fast);

        releaseAndSettle(slow);

        assertEquals(Optional.of("fast"), playing(),
                "the earlier request finished loading last but must not replace the newer song");
        assertFalse(slow.get() instanceof PlaybackStartResult.Started,
                "the superseded request must not report that it started");
    }

    @Test
    void stopCancelsAPlayStillLoading() throws Exception {
        CompletableFuture<PlaybackStartResult> slow = api.play(PID, "slow", true);
        api.stopAsync(PID).get(10, TimeUnit.SECONDS);

        releaseAndSettle(slow);

        assertEquals(Optional.empty(), playing(), "a stop must win over an older pending play");
    }

    @Test
    void playPlayStopLeavesSilence() throws Exception {
        CompletableFuture<PlaybackStartResult> slow = api.play(PID, "slow", true);
        api.play(PID, "fast", true).get(10, TimeUnit.SECONDS);
        api.stopAsync(PID).get(10, TimeUnit.SECONDS);

        releaseAndSettle(slow);

        assertEquals(Optional.empty(), playing(), "A, B, stop must end silent");
    }

    @Test
    void stopThenNewPlayStillStarts() throws Exception {
        api.play(PID, "fast", true).get(10, TimeUnit.SECONDS);
        api.stopAsync(PID).get(10, TimeUnit.SECONDS);
        CompletableFuture<PlaybackStartResult> slow = api.play(PID, "slow", true);

        releaseAndSettle(slow);

        assertTrue(slow.get() instanceof PlaybackStartResult.Started, "newest request starts: " + slow.get());
        assertEquals(Optional.of("slow"), playing());
    }

    @Test
    void rapidPlayStopSequenceEndsInTheLastRequestedState() throws Exception {
        CompletableFuture<PlaybackStartResult> slow = api.play(PID, "slow", true);
        for (int i = 0; i < 10; i++) {
            api.play(PID, i % 2 == 0 ? "fast" : "other", true).get(10, TimeUnit.SECONDS);
            api.stopAsync(PID).get(10, TimeUnit.SECONDS);
        }
        api.play(PID, "other", true).get(10, TimeUnit.SECONDS);

        releaseAndSettle(slow);

        assertEquals(Optional.of("other"), playing(), "only the last request decides the outcome");
    }

    @Test
    void stopAllCancelsPendingStarts() throws Exception {
        CompletableFuture<PlaybackStartResult> slow = api.play(PID, "slow", true);
        dispatcher.stopAll();

        releaseAndSettle(slow);

        assertEquals(Optional.empty(), playing(), "nothing may start after stopAll");
    }

    @Test
    void otherPlayersAreNotAffected() throws Exception {
        UUID other = UUID.randomUUID();
        CompletableFuture<PlaybackStartResult> slow = api.play(PID, "slow", true);
        api.play(other, "fast", true).get(10, TimeUnit.SECONDS);
        api.stopAsync(other).get(10, TimeUnit.SECONDS);

        releaseAndSettle(slow);

        assertEquals(Optional.of("slow"), playing(), "another player's stop must not cancel this start");
    }
}
