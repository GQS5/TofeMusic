package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Membership-driven session lifecycle: SYNC joining/sharing/stopping, ON_ENTRY
 * independence, playlist changes, region removal and stale async resolution.
 */
class GroupSessionManagerTest {

    private static final Logger LOGGER = Logger.getLogger("group-session-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final Map<String, List<String>> playlists = Map.of(
            "calm", List.of("song-a", "song-b"),
            "other", List.of("song-c"));
    private final AtomicReference<Function<String, CompletableFuture<List<String>>>> resolver =
            new AtomicReference<>(name -> CompletableFuture.completedFuture(
                    playlists.getOrDefault(name, List.of())));
    private final GroupSessionManager manager = new GroupSessionManager(engine,
            name -> resolver.get().apply(name), LOGGER);

    @BeforeEach
    void observe() {
        engine.observe(manager);
    }

    private GroupRegion region(String name, GroupPlaybackMode mode, String playlist) {
        return new GroupRegion(name, UUID.randomUUID(), RegionBounds.between(0, 0, 0, 9, 9, 9),
                mode, playlist, RepeatMode.NONE, 0);
    }

    // ------------------------------------------------------------------
    // SYNC
    // ------------------------------------------------------------------

    @Test
    void syncFirstEntrantStartsTheSharedSession() {
        GroupRegion region = region("arena", GroupPlaybackMode.SYNC, "calm");

        manager.playerMoved(alice, region);

        GroupStatus status = manager.status(region);
        assertTrue(status.sessionActive());
        assertEquals("song-a", status.currentSong());
        assertEquals(List.of(alice), status.participants());
        assertTrue(engine.sessions.containsKey(alice));
    }

    @Test
    void syncSecondEntrantJoinsTheSameTimeline() {
        GroupRegion region = region("arena", GroupPlaybackMode.SYNC, "calm");
        manager.playerMoved(alice, region);
        manager.playerMoved(bob, region);

        GroupStatus status = manager.status(region);
        assertEquals(2, status.participantCount());
        assertEquals("song-a", status.currentSong());
        assertEquals(1, engine.allPlaysOf(alice).size(), "alice was not restarted");
    }

    @Test
    void lastParticipantLeavingStopsTheSessionAndReEntryRestarts() {
        GroupRegion region = region("arena", GroupPlaybackMode.SYNC, "calm");
        manager.playerMoved(alice, region);
        manager.playerMoved(bob, region);

        manager.playerMoved(bob, null);
        assertTrue(manager.status(region).sessionActive(), "one listener remains");

        manager.playerMoved(alice, null);
        assertFalse(manager.status(region).sessionActive(),
                "the last participant leaving stops the shared session");
        assertTrue(engine.stopped.contains(alice));
        assertTrue(manager.regionOf(alice).isEmpty());

        engine.log.clear();
        manager.playerMoved(alice, region);
        assertEquals("song-a", manager.status(region).currentSong());
        assertEquals(0.0, engine.lastTickFor(alice), "a new session starts from the beginning");
    }

    @Test
    void aPlayerCanOnlyBeInOneRegionAtATime() {
        GroupRegion first = region("first", GroupPlaybackMode.SYNC, "calm");
        GroupRegion second = region("second", GroupPlaybackMode.SYNC, "calm");

        manager.playerMoved(alice, first);
        manager.playerMoved(alice, second);

        assertTrue(manager.status(first).participants().isEmpty(),
                "the previous region is exited completely");
        assertEquals(List.of(alice), manager.status(second).participants());
        assertEquals("second", manager.regionOf(alice).orElseThrow());
    }

    // ------------------------------------------------------------------
    // ON_ENTRY
    // ------------------------------------------------------------------

    @Test
    void onEntryGivesEveryPlayerAnIndependentTimeline() {
        GroupRegion region = region("arena", GroupPlaybackMode.ON_ENTRY, "calm");
        manager.playerMoved(alice, region);
        manager.playerMoved(bob, region);

        engine.finish(alice);

        assertEquals(2, manager.status(region).participantCount(),
                "the aggregate still reports both independent sessions");
        // Per player sessions stay independent.
        List<OnEntryPlayerSession> sessions = manager.onEntrySessions();
        assertEquals(2, sessions.size());
        String aliceSong = sessions.stream().filter(s -> s.participants().contains(alice))
                .findFirst().orElseThrow().currentSong();
        String bobSong = sessions.stream().filter(s -> s.participants().contains(bob))
                .findFirst().orElseThrow().currentSong();
        assertEquals("song-b", aliceSong);
        assertEquals("song-a", bobSong, "bob's timeline was not affected");
    }

    @Test
    void onEntryExitOnlyStopsThatPlayersSession() {
        GroupRegion region = region("arena", GroupPlaybackMode.ON_ENTRY, "calm");
        manager.playerMoved(alice, region);
        manager.playerMoved(bob, region);
        int alicePlays = engine.allPlaysOf(alice).size();

        manager.playerMoved(bob, null);

        assertTrue(engine.stopped.contains(bob));
        assertFalse(engine.stopped.contains(alice));
        assertEquals(alicePlays, engine.allPlaysOf(alice).size());
        assertEquals(1, manager.onEntrySessions().size());
    }

    @Test
    void onEntryReEntryStartsAFreshSession() {
        GroupRegion region = region("arena", GroupPlaybackMode.ON_ENTRY, "calm");
        manager.playerMoved(alice, region);
        engine.finish(alice);
        manager.playerMoved(alice, null);

        manager.playerMoved(alice, region);

        OnEntryPlayerSession session = manager.onEntrySessions().get(0);
        assertEquals("song-a", session.currentSong(), "re-entry starts the playlist again");
    }

    // ------------------------------------------------------------------
    // Region changes
    // ------------------------------------------------------------------

    @Test
    void deletingARegionStopsEverythingItOwned() {
        GroupRegion region = region("arena", GroupPlaybackMode.SYNC, "calm");
        manager.playerMoved(alice, region);
        manager.playerMoved(bob, region);

        manager.regionRemoved("arena");

        assertFalse(manager.status(region).sessionActive());
        assertTrue(engine.stopped.contains(alice));
        assertTrue(engine.stopped.contains(bob));
        assertTrue(manager.regionOf(alice).isEmpty());
    }

    @Test
    void reassigningThePlaylistRestartsTheRegion() {
        GroupRegion region = region("arena", GroupPlaybackMode.SYNC, "calm");
        manager.playerMoved(alice, region);

        manager.regionUpdated(region.withPlaylist("other"));

        assertEquals("song-c", manager.status(region).currentSong());
    }

    @Test
    void aResolutionThatCompletesAfterTheExitIsIgnored() {
        GroupRegion region = region("arena", GroupPlaybackMode.SYNC, "calm");
        CompletableFuture<List<String>> pending = new CompletableFuture<>();
        resolver.set(name -> pending);

        manager.playerMoved(alice, region);
        manager.playerMoved(alice, null);
        pending.complete(List.of("song-a"));

        assertTrue(engine.allPlaysOf(alice).isEmpty(), "no session may start after the exit");
        assertTrue(manager.regionOf(alice).isEmpty());
    }

    @Test
    void aPlaylistResolutionFailureLeavesThePlayerWithoutAudio() {
        GroupRegion region = region("arena", GroupPlaybackMode.SYNC, "missing");
        resolver.set(name -> CompletableFuture.failedFuture(new IllegalStateException("disk")));

        manager.playerMoved(alice, region);

        assertTrue(engine.allPlaysOf(alice).isEmpty());
        assertFalse(manager.status(region).sessionActive());
    }

    @Test
    void shutdownStopsEverySessionAndClearsMembership() {
        GroupRegion sync = region("arena", GroupPlaybackMode.SYNC, "calm");
        GroupRegion entry = region("plaza", GroupPlaybackMode.ON_ENTRY, "calm");
        manager.playerMoved(alice, sync);
        manager.playerMoved(bob, entry);

        manager.shutdown();

        assertTrue(engine.sessions.isEmpty(), "every Group-owned engine session is stopped");
        assertTrue(manager.regionOf(alice).isEmpty());
        assertTrue(manager.regionOf(bob).isEmpty());
        assertTrue(manager.onEntrySessions().isEmpty());
    }

    @Test
    void repeatAppliesToLiveSessions() {
        GroupRegion region = region("arena", GroupPlaybackMode.SYNC, "calm");
        manager.playerMoved(alice, region);

        manager.setRepeat("arena", RepeatMode.ONE);
        engine.finish(alice);

        assertEquals("song-a", manager.status(region).currentSong(),
                "repeat one keeps the same song");
    }

    @Test
    void aRegionWithoutAPlaylistStaysSilent() {
        GroupRegion region = region("empty", GroupPlaybackMode.SYNC, null);
        manager.playerMoved(alice, region);

        assertFalse(manager.status(region).sessionActive());
        assertTrue(engine.allPlaysOf(alice).isEmpty());
    }
}
