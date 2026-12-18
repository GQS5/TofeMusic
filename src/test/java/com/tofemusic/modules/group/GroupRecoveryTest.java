package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-18: a region track that cannot play is skipped instead of leaving the
 * region "active" on a dead song. R-22: deleting a region lets its members
 * leave through the normal path, so Default Music takes over.
 */
class GroupRecoveryTest {

    private static final Logger LOGGER = Logger.getLogger("group-recovery-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final DefaultMusicTestSupport.ManualTransitionScheduler scheduler =
            new DefaultMusicTestSupport.ManualTransitionScheduler();
    private final GroupRegionManager regions = new GroupRegionManager(10, 100_000, LOGGER);
    private final Map<String, List<String>> playlistSongs = new HashMap<>(Map.of(
            "calm", List.of("song-a", "song-b"),
            "forest", List.of("song-c")));
    private final PlaylistAPI playlists = DefaultMusicTestSupport.playlists(playlistSongs);
    private final GroupSessionManager sessions = new GroupSessionManager(engine,
            name -> CompletableFuture.completedFuture(playlistSongs.getOrDefault(name, List.of())), LOGGER);
    private final UUID world = UUID.randomUUID();
    private final UUID alice = UUID.randomUUID();
    private DefaultMusicManager defaults;

    @BeforeEach
    void setUp() {
        defaults = new DefaultMusicManager(engine, playlists, regions, sessions,
                DefaultMusicTestSupport.DIRECT, () -> new ArrayList<org.bukkit.entity.Player>(),
                new DefaultMusicConfig(0L, RepeatMode.ALL), LOGGER, scheduler);
        sessions.setMembershipObserver(defaults);
        sessions.setEntryGate(defaults::prepareRegionStart);
        engine.observe(sessions);
        engine.observe(defaults);
    }

    private GroupRegion region(GroupPlaybackMode mode, String playlist, RepeatMode repeat) {
        return new GroupRegion("arena", world, RegionBounds.between(0, 0, 0, 9, 9, 9), mode, playlist, repeat, 0L);
    }

    private String playing() {
        scheduler.runAll();
        var session = engine.sessions.get(alice);
        return session == null ? null : session.getSong().id();
    }

    @Test
    void aSyncRegionSkipsATrackThatCannotPlay() {
        engine.unknown.add("song-a");
        GroupRegion arena = region(GroupPlaybackMode.SYNC, "calm", RepeatMode.ALL);
        regions.create(arena).join();

        sessions.playerMoved(alice, world, arena);

        assertEquals("song-b", playing(), "the region moves on to its next playable song");
        assertEquals("song-b", sessions.status(arena).currentSong());
    }

    @Test
    void anOnEntryRegionSkipsATrackThatCannotPlay() {
        engine.unknown.add("song-a");
        GroupRegion arena = region(GroupPlaybackMode.ON_ENTRY, "calm", RepeatMode.ALL);
        regions.create(arena).join();

        sessions.playerMoved(alice, world, arena);

        assertEquals("song-b", playing());
    }

    @Test
    void aRegionOfOnlyBrokenTracksEndsInsteadOfLooping() {
        engine.unknown.add("song-a");
        engine.unknown.add("song-b");
        GroupRegion arena = region(GroupPlaybackMode.SYNC, "calm", RepeatMode.ALL);
        regions.create(arena).join();

        sessions.playerMoved(alice, world, arena);

        assertNull(playing());
        assertFalse(sessions.status(arena).sessionActive(), "a dead region is not reported as playing");
    }

    @Test
    void deletingARegionHandsItsMembersToDefaultMusic() {
        defaults.setGlobalPlaylist("forest").join();
        GroupRegion arena = region(GroupPlaybackMode.SYNC, "calm", RepeatMode.ALL);
        regions.create(arena).join();
        sessions.playerMoved(alice, world, arena);
        assertEquals("song-a", playing());

        regions.delete("arena").join();
        sessions.regionRemoved("arena");

        assertTrue(sessions.regionOf(alice).isEmpty());
        assertEquals("song-c", playing(), "the default playlist takes over after the region is gone");
    }
}
