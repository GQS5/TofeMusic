package com.tofemusic.modules.group;

import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SYNC timeline semantics, driven with a controllable clock and a fake engine:
 * one shared timeline, seek-on-join, last-exit stop and repeat rules.
 */
class SyncRegionSessionTest {

    private static final Logger LOGGER = Logger.getLogger("sync-session-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final AtomicLong clock = new AtomicLong(0);
    private final SyncRegionSession session = new SyncRegionSession("arena", RepeatMode.NONE,
            engine, LOGGER, clock::get);
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final List<String> songs = List.of("song-a", "song-b", "song-c");

    @Test
    void firstEntrantStartsTheTimeline() {
        session.enter(alice, songs);

        assertTrue(session.isActive());
        assertEquals("song-a", session.currentSong());
        assertEquals(List.of("song-a"), engine.lastSongFor(alice));
        assertEquals(0.0, engine.lastTickFor(alice));
        assertEquals(List.of(alice), session.participants());
    }

    @Test
    void aJoinerSeeksToTheCurrentPositionWithoutRestartingOthers() {
        session.enter(alice, songs);
        clock.addAndGet(1_000_000_000L); // one second at 20 tps = tick 20

        session.enter(bob, songs);

        assertEquals(20.0, engine.lastTickFor(bob), 1e-6,
                "the joiner starts at the shared position, not at zero");
        assertEquals(1, engine.allPlaysOf(alice).size(), "the existing listener is not restarted");
        assertEquals(2, session.participants().size());
    }

    @Test
    void oneParticipantLeavingKeepsTheSharedSessionRunning() {
        session.enter(alice, songs);
        session.enter(bob, songs);

        session.exit(bob);

        assertTrue(session.isActive(), "one listener remains");
        assertEquals(List.of(alice), session.participants());
        assertTrue(engine.stopped.contains(bob), "only the leaving player's audio stops");
        assertFalse(engine.stopped.contains(alice));
    }

    @Test
    void theLastParticipantLeavingStopsTheSessionCompletely() {
        session.enter(alice, songs);
        session.enter(bob, songs);

        session.exit(bob);
        session.exit(alice);

        assertFalse(session.isActive(), "no silent background playback");
        assertNull(session.currentSong(), "nothing is preserved");
        assertTrue(session.participants().isEmpty());
        assertTrue(engine.stopped.contains(alice));
        assertTrue(engine.stopped.contains(bob));
    }

    @Test
    void reEntryAfterStopStartsThePlaylistFromTheBeginning() {
        session.enter(alice, songs);
        finish(alice);
        session.exit(alice);

        engine.log.clear();
        session.enter(alice, songs);

        assertEquals("song-a", session.currentSong());
        assertEquals(0.0, engine.lastTickFor(alice), "a fresh session restarts from the beginning");
    }

    @Test
    void finishingASongAdvancesEveryParticipant() {
        session.enter(alice, songs);
        session.enter(bob, songs);

        finish(alice);

        assertEquals("song-b", session.currentSong());
        assertEquals(List.of("song-b"), engine.lastSongFor(bob), "everyone hears the same next song");
        assertEquals(0.0, engine.lastTickFor(bob));
    }

    @Test
    void aLateCallbackFromTheOldSongAdvancesOnlyOnce() {
        session.enter(alice, songs);
        session.enter(bob, songs);
        PlaybackSession aliceOld = engine.sessions.get(alice);
        PlaybackSession bobOld = engine.sessions.get(bob);

        engine.fireFinish(aliceOld);
        session.handleFinish(aliceOld.getId());
        session.handleFinish(bobOld.getId());

        assertEquals("song-b", session.currentSong(),
                "the second callback belongs to the replaced song and is ignored");
    }

    @Test
    void repeatOneReplaysTheSameSong() {
        session.setRepeat(RepeatMode.ONE);
        session.enter(alice, songs);

        finish(alice);
        assertEquals("song-a", session.currentSong());

        finish(alice);
        assertEquals("song-a", session.currentSong());
    }

    @Test
    void repeatAllWrapsThePlaylist() {
        session.setRepeat(RepeatMode.ALL);
        session.enter(alice, songs);

        finish(alice);
        finish(alice);
        finish(alice);

        assertEquals("song-a", session.currentSong(), "wraps to the first song");
    }

    @Test
    void repeatOffEndsAfterTheLastSong() {
        session.enter(alice, songs);

        finish(alice);
        finish(alice);
        finish(alice);

        assertFalse(session.isActive());
        assertNull(session.currentSong());
    }

    @Test
    void aNewPlaylistRestartsTheSharedTimeline() {
        session.enter(alice, songs);

        session.restart(List.of("song-c"));

        assertEquals("song-c", session.currentSong());
        assertEquals(List.of("song-c"), engine.lastSongFor(alice));
    }

    @Test
    void anEmptyPlaylistNeverStarts() {
        session.enter(alice, List.of());

        assertFalse(session.isActive());
        assertTrue(engine.allPlaysOf(alice).isEmpty());
    }

    @Test
    void skippingMovesEveryoneForward() {
        session.enter(alice, songs);
        session.enter(bob, songs);

        assertTrue(session.next());

        assertEquals("song-b", session.currentSong());
        assertEquals(List.of("song-b"), engine.lastSongFor(alice));
        assertEquals(List.of("song-b"), engine.lastSongFor(bob));

        assertTrue(session.previous());
        assertEquals("song-a", session.currentSong());
    }

    /** Simulates the engine finishing a player's song and the manager forwarding it. */
    private void finish(UUID playerId) {
        PlaybackSession finished = engine.sessions.get(playerId);
        engine.finish(playerId);
        if (finished != null) {
            session.handleFinish(finished.getId());
        }
    }
}