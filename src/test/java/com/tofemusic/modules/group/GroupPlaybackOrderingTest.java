package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-03 for the Group and Default Music sources: a source that ends while its
 * engine start is still pending must stop at once, so its stop cannot land
 * after (and silence) the music of the source that replaced it.
 *
 * <p>The fake engine holds starts pending and applies the engine's ordering
 * rule: a later play or stop for the player makes an older pending start
 * obsolete.
 */
class GroupPlaybackOrderingTest {

    private static final Logger LOGGER = Logger.getLogger("group-ordering-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final UUID alice = UUID.randomUUID();
    private final Map<String, List<String>> playlists = Map.of(
            "calm", List.of("song-a", "song-b"),
            "other", List.of("song-c"));
    private final GroupSessionManager manager = new GroupSessionManager(engine,
            name -> CompletableFuture.completedFuture(playlists.getOrDefault(name, List.of())), LOGGER);

    @BeforeEach
    void observe() {
        engine.observe(manager);
    }

    private GroupRegion region(String name, GroupPlaybackMode mode, String playlist) {
        return new GroupRegion(name, UUID.randomUUID(), RegionBounds.between(0, 0, 0, 9, 9, 9),
                mode, playlist, RepeatMode.NONE, 0);
    }

    private String playing(UUID playerId) {
        return engine.sessions.containsKey(playerId) ? engine.sessions.get(playerId).getSong().id() : null;
    }

    @Test
    void syncRegionChangeWhileTheFirstStartIsPendingKeepsTheNewRegionPlaying() {
        GroupRegion first = region("arena", GroupPlaybackMode.SYNC, "calm");
        GroupRegion second = region("garden", GroupPlaybackMode.SYNC, "other");
        engine.deferStarts();

        manager.playerMoved(alice, first);
        manager.playerMoved(alice, second);
        engine.releaseStarts();

        assertEquals("song-c", playing(alice), "the region the player is in must be heard: " + engine.log);
        assertEquals("song-c", manager.status(second).currentSong());
    }

    @Test
    void onEntryRegionChangeWhileTheFirstStartIsPendingKeepsTheNewRegionPlaying() {
        GroupRegion first = region("arena", GroupPlaybackMode.ON_ENTRY, "calm");
        GroupRegion second = region("garden", GroupPlaybackMode.ON_ENTRY, "other");
        engine.deferStarts();

        manager.playerMoved(alice, first);
        manager.playerMoved(alice, second);
        engine.releaseStarts();

        assertEquals("song-c", playing(alice), "the region the player is in must be heard: " + engine.log);
    }

    @Test
    void leavingWhileTheStartIsPendingEndsSilent() {
        GroupRegion arena = region("arena", GroupPlaybackMode.SYNC, "calm");
        engine.deferStarts();

        manager.playerMoved(alice, arena);
        manager.playerMoved(alice, (GroupRegion) null);
        engine.releaseStarts();

        assertEquals(null, playing(alice), "no music after leaving: " + engine.log);
    }

    @Test
    void shutdownStopsParticipantsWhoseStartIsStillPending() {
        GroupRegion arena = region("arena", GroupPlaybackMode.SYNC, "calm");
        engine.deferStarts();

        manager.playerMoved(alice, arena);
        manager.shutdown();
        engine.releaseStarts();

        assertEquals(null, playing(alice), "nothing may start after the module shut down: " + engine.log);
    }

    @Test
    void defaultSourceStoppedWhilePendingDoesNotSilenceTheNextSource() {
        List<DefaultPlaybackSession> ended = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        DefaultPlaybackSession fallback = new DefaultPlaybackSession(alice, "calm",
                List.of("song-a", "song-b"), RepeatMode.ALL, engine, null, problems::add, ended::add);
        engine.deferStarts();
        fallback.start();

        CompletableFuture<Void> stopped = fallback.stop();
        assertTrue(stopped.isDone(), "stopping a default source must not wait for its pending start");
        // The replacing source (a region) starts right after the default stopped.
        engine.playAt(alice, "song-c", com.tofemusic.core.engine.MusicEngineService.PlaybackOptions.once(), 0.0);
        engine.releaseStarts();

        assertEquals("song-c", playing(alice), "the replacing source must stay audible: " + engine.log);
        assertFalse(fallback.isActive());
        assertTrue(problems.isEmpty(), "a superseded start is not a playback problem: " + problems);
    }
}
