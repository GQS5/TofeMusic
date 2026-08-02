package com.tofemusic.engine;

import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Song;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards against a re-entrant deadlock: a callback running on the playback
 * owner thread must be able to make a blocking {@link PlaybackDispatcher#submit}
 * call (e.g. the playlist coordinator reading session state from a
 * {@code pauseAsync}/{@code resumeAsync} continuation) without waiting on
 * itself and hitting the {@code SUBMIT_TIMEOUT_SECONDS} timeout.
 */
class PlaybackDispatcherReentrantSubmitTest {

    private static final UUID PID = UUID.randomUUID();

    @Test
    void blockingSubmitFromOwnerThreadCompletesInline() throws Exception {
        TestSongs.FakePlatform platform = new TestSongs.FakePlatform();
        TestSongs.CountingNotePlayer player = new TestSongs.CountingNotePlayer();
        PlaybackEngine engine = new PlaybackEngine(player);
        PlaybackDispatcher dispatcher = new PlaybackDispatcher(engine, platform, 1);
        dispatcher.start();
        try {
            Song song = TestSongs.syntheticSong("reentrant", 10, 10.0);
            engine.play(PID, song, LoopPolicy.disabled());

            // A continuation that runs on the owner thread (pauseAsync completes
            // there) then makes a blocking submit() to read the session.
            CompletableFuture<PlaybackSession> session = dispatcher.pauseAsync(PID)
                    .thenCompose(ignored -> CompletableFuture.completedFuture(
                            dispatcher.submit(() -> engine.getSession(PID).orElse(null))));

            PlaybackSession snapshot = session.get(3, TimeUnit.SECONDS);
            assertNotNull(snapshot, "owner-thread submit must not deadlock against the 5s timeout");
            assertEquals(PlaybackState.PAUSED, snapshot.getState());

            // Playback still ticks afterwards.
            dispatcher.advance(0.1);
            Optional<PlaybackSession> current = dispatcher.submit(() -> engine.getSession(PID));
            assertTrue(current.isPresent());
        } finally {
            dispatcher.shutdown();
        }
    }

    @Test
    void repeatedReentrantReadsStayConsistent() throws Exception {
        TestSongs.FakePlatform platform = new TestSongs.FakePlatform();
        TestSongs.CountingNotePlayer player = new TestSongs.CountingNotePlayer();
        PlaybackEngine engine = new PlaybackEngine(player);
        PlaybackDispatcher dispatcher = new PlaybackDispatcher(engine, platform, 1);
        dispatcher.start();
        try {
            Song song = TestSongs.syntheticSong("reentrant2", 10, 10.0);
            engine.play(PID, song, LoopPolicy.disabled());

            AtomicInteger reads = new AtomicInteger();
            for (int i = 0; i < 20; i++) {
                dispatcher.submitAsync(() -> {
                    // Runs on the owner thread; a nested blocking read must be inline.
                    Optional<PlaybackSession> session = dispatcher.submit(() -> engine.getSession(PID));
                    if (session.isPresent()) {
                        reads.incrementAndGet();
                    }
                    return session;
                }).join();
            }
            assertEquals(20, reads.get(), "every owner-thread read succeeded");
        } finally {
            dispatcher.shutdown();
        }
    }

    @Test
    void getSessionAsyncDoesNotBlockCallerWhileOwnerThreadBusy() throws Exception {
        TestSongs.FakePlatform platform = new TestSongs.FakePlatform();
        TestSongs.CountingNotePlayer player = new TestSongs.CountingNotePlayer();
        PlaybackEngine engine = new PlaybackEngine(player);
        PlaybackDispatcher dispatcher = new PlaybackDispatcher(engine, platform, 1);
        dispatcher.start();
        try {
            Song song = TestSongs.syntheticSong("async-read", 10, 10.0);
            engine.play(PID, song, LoopPolicy.disabled());

            // Occupy the owner thread for a while without blocking this thread,
            // so a blocking getSession() on the caller would stall.
            dispatcher.execute(() -> {
                try {
                    Thread.sleep(400);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            });

            long start = System.nanoTime();
            CompletableFuture<Optional<PlaybackSession>> future = dispatcher.getSessionAsync(PID);
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            assertTrue(elapsedMs < 200, "async read must not block the caller, took " + elapsedMs + " ms");

            Optional<PlaybackSession> snapshot = future.get(5, TimeUnit.SECONDS);
            assertTrue(snapshot.isPresent(), "async read eventually resolves the session");
            assertEquals(song.id(), snapshot.get().getSong().id());
        } finally {
            dispatcher.shutdown();
        }
    }
}
