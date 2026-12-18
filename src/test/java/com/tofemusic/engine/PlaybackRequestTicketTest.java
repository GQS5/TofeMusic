package com.tofemusic.engine;

import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.Song;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-03: the dispatcher's per-player request tickets. The owner thread is
 * held on a latch so queued work runs only when the test allows it.
 */
@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class PlaybackRequestTicketTest {

    private static final UUID PID = UUID.randomUUID();

    private PlaybackDispatcher dispatcher;
    private final Song songA = TestSongs.syntheticSong("a", 400, 20.0);
    private final Song songB = TestSongs.syntheticSong("b", 400, 20.0);

    @BeforeEach
    void setUp() {
        dispatcher = new PlaybackDispatcher(new PlaybackEngine(new TestSongs.CountingNotePlayer()),
                new TestSongs.FakePlatform(), 1);
        dispatcher.start();
    }

    @AfterEach
    void tearDown() {
        dispatcher.shutdown();
    }

    private Optional<String> playing() {
        return dispatcher.getSession(PID).map(PlaybackSession::getSong).map(Song::id);
    }

    @Test
    void delayedConditionalStopSparesANewerSong() throws Exception {
        dispatcher.playAsync(PID, songA, LoopPolicy.disabled()).get(5, TimeUnit.SECONDS);
        long ticket = dispatcher.currentRequest(PID);

        dispatcher.playAsync(PID, songB, LoopPolicy.disabled()).get(5, TimeUnit.SECONDS);
        assertNull(dispatcher.stopIfCurrentAsync(PID, ticket).get(5, TimeUnit.SECONDS));

        assertEquals(Optional.of("b"), playing(), "the fade stop captured for A must not stop B");
    }

    @Test
    void delayedConditionalStopStopsWhenNothingNewerHappened() throws Exception {
        dispatcher.playAsync(PID, songA, LoopPolicy.disabled()).get(5, TimeUnit.SECONDS);
        long ticket = dispatcher.currentRequest(PID);

        assertNotNull(dispatcher.stopIfCurrentAsync(PID, ticket).get(5, TimeUnit.SECONDS));
        assertEquals(Optional.empty(), playing());
    }

    @Test
    void sessionStopIgnoresANewerSession() throws Exception {
        PlaybackSession a = dispatcher.playAsync(PID, songA, LoopPolicy.disabled()).get(5, TimeUnit.SECONDS);
        dispatcher.playAsync(PID, songB, LoopPolicy.disabled()).get(5, TimeUnit.SECONDS);

        assertNull(dispatcher.stopSessionAsync(PID, a.getId()).get(5, TimeUnit.SECONDS));
        assertEquals(Optional.of("b"), playing(), "stopping the stale session id must not stop B");
    }

    @Test
    void queuedStartIsSupersededByALaterStop() throws Exception {
        CountDownLatch hold = new CountDownLatch(1);
        dispatcher.execute(() -> {
            try {
                hold.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        long ticket = dispatcher.beginRequest(PID);
        CompletableFuture<PlaybackDispatcher.StartResult> start =
                dispatcher.playTicketAsync(PID, songA, LoopPolicy.disabled(), 0.0, ticket);
        CompletableFuture<PlaybackSession> stop = dispatcher.stopAsync(PID);
        hold.countDown();

        assertTrue(start.get(5, TimeUnit.SECONDS).superseded(), "the stop was requested later");
        stop.get(5, TimeUnit.SECONDS);
        assertEquals(Optional.empty(), playing());
    }

    @Test
    void forgottenPlayerHasNoCurrentTicketAndPendingStartsStayObsolete() throws Exception {
        long ticket = dispatcher.beginRequest(PID);
        dispatcher.forget(PID);

        assertEquals(0L, dispatcher.currentRequest(PID));
        assertTrue(dispatcher.playTicketAsync(PID, songA, LoopPolicy.disabled(), 0.0, ticket)
                .get(5, TimeUnit.SECONDS).superseded());
        assertEquals(Optional.empty(), playing());
    }

    @Test
    void stopsDoNotRegisterTicketsForUnknownPlayers() throws Exception {
        UUID stranger = UUID.randomUUID();
        dispatcher.stopAsync(stranger).get(5, TimeUnit.SECONDS);
        assertEquals(0L, dispatcher.currentRequest(stranger), "a stop alone must not grow the ticket table");

        long first = dispatcher.beginRequest(PID);
        dispatcher.stopAsync(PID).get(5, TimeUnit.SECONDS);
        assertNotEquals(first, dispatcher.currentRequest(PID), "a stop invalidates an existing ticket");
    }
}
