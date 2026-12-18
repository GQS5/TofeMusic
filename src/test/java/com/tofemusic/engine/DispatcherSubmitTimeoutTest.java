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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-16: a synchronous submit that times out is reported as failed, so the
 * task must not run afterwards (a "failed" play must not start later).
 */
@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class DispatcherSubmitTimeoutTest {

    private static final UUID PID = UUID.randomUUID();

    private PlaybackDispatcher dispatcher;
    private final Song song = TestSongs.syntheticSong("late", 400, 20.0);

    @BeforeEach
    void setUp() {
        Logger.getLogger("TofeMusic").setLevel(Level.OFF);
        dispatcher = new PlaybackDispatcher(new PlaybackEngine(new TestSongs.CountingNotePlayer()),
                new TestSongs.FakePlatform(), 1);
        dispatcher.start();
        dispatcher.submitTimeoutMillis = 100;
    }

    @AfterEach
    void tearDown() {
        Logger.getLogger("TofeMusic").setLevel(null);
        dispatcher.shutdown();
    }

    @Test
    void aPlayThatTimedOutNeverStartsLater() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch busy = new CountDownLatch(1);
        // Occupy the owner thread so the play below waits in the queue.
        dispatcher.submitAsync(() -> {
            busy.countDown();
            release.await(10, TimeUnit.SECONDS);
            return null;
        });
        assertTrue(busy.await(5, TimeUnit.SECONDS));

        Optional<PlaybackSession> result = dispatcher.play(PID, song, LoopPolicy.disabled());
        assertEquals(Optional.empty(), result, "the caller is told the play failed");

        release.countDown();
        // Let the owner thread drain everything queued behind the blocker.
        dispatcher.submitAsync(() -> null).get(5, TimeUnit.SECONDS);

        assertEquals(Optional.empty(), dispatcher.getSession(PID),
                "a play reported as failed must not start after the timeout");
    }
}
