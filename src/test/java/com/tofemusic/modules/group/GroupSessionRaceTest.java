package com.tofemusic.modules.group;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-07: Group membership and session races (S5-01, S5-02, S5-09), each forced
 * into its losing interleaving deterministically.
 */
@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class GroupSessionRaceTest {

    private static final Logger LOGGER = Logger.getLogger("group-race-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final Map<String, List<String>> playlists = Map.of("calm", List.of("song-a", "song-b"));
    /** Playlist lookups stay pending until the test completes them, off the player's lock. */
    private final AtomicReference<CompletableFuture<List<String>>> pendingLookup = new AtomicReference<>();
    private final GroupSessionManager manager = new GroupSessionManager(engine, name -> {
        CompletableFuture<List<String>> lookup = pendingLookup.get();
        return lookup != null ? lookup
                : CompletableFuture.completedFuture(playlists.getOrDefault(name, List.of()));
    }, LOGGER);

    @BeforeEach
    void observe() {
        engine.observe(manager);
    }

    private GroupRegion region(String name, GroupPlaybackMode mode) {
        return new GroupRegion(name, UUID.randomUUID(), RegionBounds.between(0, 0, 0, 9, 9, 9),
                mode, "calm", RepeatMode.ALL, 0);
    }

    /**
     * S5-01: the player leaves between the join's re-check and the session
     * start. The leave must not be able to run in that gap; once it runs, it
     * stops the session that was just started, so nothing keeps playing.
     */
    @Test
    void leaveBetweenTheJoinRecheckAndTheStartLeavesNoOrphanSession() throws Exception {
        GroupRegion arena = region("arena", GroupPlaybackMode.ON_ENTRY);
        CompletableFuture<List<String>> lookup = new CompletableFuture<>();
        pendingLookup.set(lookup);
        manager.playerMoved(alice, arena);

        Thread[] leaver = new Thread[1];
        manager.beforeRegionStart = () -> {
            // The player walks out exactly now, from their own region thread.
            leaver[0] = new Thread(() -> manager.playerMoved(alice, (GroupRegion) null));
            leaver[0].start();
            try {
                leaver[0].join(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        lookup.complete(playlists.get("calm"));
        leaver[0].join(5000);

        assertFalse(leaver[0].isAlive(), "the leave completed");
        assertTrue(manager.regionOf(alice).isEmpty());
        assertFalse(engine.sessions.containsKey(alice),
                "no region music may keep playing after the player left: " + engine.log);
        assertTrue(manager.status(arena).participants().isEmpty());
    }

    /** S5-02: once closed (empty), a SYNC session accepts nobody; a non-empty one never closes. */
    @Test
    void aClosedSyncSessionRefusesNewParticipants() {
        SyncRegionSession session = new SyncRegionSession("arena", RepeatMode.ALL, engine, LOGGER);
        session.enter(alice, List.of("song-a"));
        assertFalse(session.closeIfEmpty(), "a session with a participant stays open");
        session.exit(alice).join();
        assertTrue(session.closeIfEmpty());

        assertFalse(session.enter(bob, List.of("song-a")));

        assertTrue(session.participants().isEmpty(),
                "an entrant holding the closed instance must not start a second timeline");
        assertFalse(engine.sessions.containsKey(bob));
    }

    /**
     * S5-02: another player enters at the moment the last participant's exit
     * is being processed. The region must keep exactly one, routed, timeline.
     */
    @Test
    void anEntryRacingTheLastExitKeepsOneRoutedTimeline() {
        GroupRegion arena = region("arena", GroupPlaybackMode.SYNC);
        manager.playerMoved(alice, arena);
        AtomicBoolean once = new AtomicBoolean();
        manager.afterSyncExit = () -> {
            if (once.compareAndSet(false, true)) {
                manager.playerMoved(bob, arena);
            }
        };

        manager.playerMoved(alice, (GroupRegion) null);

        assertEquals(List.of(bob), manager.status(arena).participants(),
                "bob must be in the region's registered session");
        assertEquals("song-a", engine.sessions.get(bob).getSong().id());
        engine.finish(bob);
        assertEquals("song-b", engine.sessions.get(bob).getSong().id(),
                "finishes of bob's timeline must be routed");
    }

    /** S5-02 through the manager: re-entry after the last exit gets a working, routed session. */
    @Test
    void reEntryAfterTheLastExitUsesAFreshRoutedTimeline() {
        GroupRegion arena = region("arena", GroupPlaybackMode.SYNC);
        manager.playerMoved(alice, arena);
        manager.playerMoved(alice, (GroupRegion) null);
        manager.playerMoved(bob, arena);

        assertEquals(List.of(bob), manager.status(arena).participants());
        assertEquals("song-a", engine.sessions.get(bob).getSong().id());
        engine.finish(bob);
        assertEquals("song-b", engine.sessions.get(bob).getSong().id(),
                "finishes of the new timeline are routed to it");
    }

    /**
     * S5-09: a player who leaves while the region restarts after a
     * configuration change must not come back as a ghost participant.
     */
    @Test
    void regionUpdateDoesNotResurrectAPlayerWhoLeftDuringTheRestart() {
        GroupRegion arena = region("arena", GroupPlaybackMode.SYNC);
        manager.playerMoved(alice, arena);
        AtomicBoolean leftOnce = new AtomicBoolean();
        engine.observe(new PlaybackListener() {
            @Override
            public void onStop(PlaybackSession stopped) {
                if (stopped.getPlayerId().equals(alice) && leftOnce.compareAndSet(false, true)) {
                    manager.playerMoved(alice, (GroupRegion) null);
                }
            }
        });

        manager.regionUpdated(arena);

        assertTrue(manager.regionOf(alice).isEmpty(), "membership must stay empty");
        assertTrue(manager.status(arena).participants().isEmpty(), "no ghost participant");
        assertFalse(engine.sessions.containsKey(alice), "no background playback: " + engine.log);
    }
}
