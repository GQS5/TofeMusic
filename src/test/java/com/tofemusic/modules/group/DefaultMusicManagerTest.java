package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.test.FakePlayer;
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Default Music driven by the authoritative Group membership and region
 * manager: region priority, world resolution, runtime reassignment, SYNC and
 * ON_ENTRY coexistence, disconnect and shutdown.
 */
class DefaultMusicManagerTest {

    private static final Logger LOGGER = Logger.getLogger("default-music-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final DefaultMusicTestSupport.ManualTransitionScheduler scheduler =
            new DefaultMusicTestSupport.ManualTransitionScheduler();
    private final GroupRegionManager regions = new GroupRegionManager(10, 100_000, LOGGER);
    private final Map<String, List<String>> playlistSongs = new HashMap<>(Map.of(
            "calm", List.of("song-a", "song-b"),
            "forest", List.of("song-c"),
            "empty", List.of()));
    private final PlaylistAPI playlists = DefaultMusicTestSupport.playlists(playlistSongs);
    private final GroupSessionManager sessions = new GroupSessionManager(engine,
            name -> CompletableFuture.completedFuture(
                    playlistSongs.getOrDefault(name, List.of())), LOGGER);
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID world = UUID.randomUUID();
    private final UUID otherWorld = UUID.randomUUID();
    private final List<org.bukkit.entity.Player> online = new ArrayList<>();
    private final List<String> problems = new ArrayList<>();

    private DefaultMusicManager manager;
    private GroupRegion arena;

    @BeforeEach
    void setUp() {
        manager = new DefaultMusicManager(engine, playlists, regions, sessions,
                DefaultMusicTestSupport.DIRECT, () -> online,
                new DefaultMusicConfig(1000L, RepeatMode.ALL), LOGGER, scheduler);
        manager.addListener(new DefaultMusicListener() {
            @Override
            public void onPlaybackProblem(UUID playerId, String message) {
                problems.add(message);
            }
        });
        sessions.setMembershipObserver(manager);
        sessions.setEntryGate(manager::prepareRegionStart);
        engine.observe(sessions);
        engine.observe(manager);
        arena = region("arena", world, GroupPlaybackMode.SYNC, "forest");
        regions.create(arena).join();
    }

    private GroupRegion region(String name, UUID worldId, GroupPlaybackMode mode, String playlist) {
        return new GroupRegion(name, worldId, RegionBounds.between(0, 0, 0, 9, 9, 9),
                mode, playlist, RepeatMode.ALL, 0L);
    }

    private void enter(UUID player, GroupRegion region) {
        sessions.playerMoved(player, region == null ? world : region.worldId(), region);
    }

    private void pump() {
        scheduler.runAll();
    }

    private String playing(UUID player) {
        var session = engine.sessions.get(player);
        return session == null ? null : session.getSong().id();
    }

    private long plays() {
        return engine.log.stream().filter(line -> line.startsWith("play:")).count();
    }

    // ------------------------------------------------------------------
    // Outside regions / world resolution
    // ------------------------------------------------------------------

    @Test
    void outsideARegionTheGlobalDefaultPlays() {
        manager.setGlobalPlaylist("calm").join();

        enter(alice, null);

        assertEquals("song-a", playing(alice));
        assertEquals(PlayerMusicSourceState.Kind.DEFAULT,
                manager.currentSource(alice).orElseThrow().kind());
    }

    @Test
    void noAssignmentMeansSilenceOutsideRegions() {
        enter(alice, null);

        assertNull(playing(alice));
    }

    @Test
    void worldAssignmentOverridesGlobalOnWorldChange() {
        manager.setGlobalPlaylist("calm").join();
        manager.setWorldPlaylist(otherWorld, "forest").join();
        enter(alice, null);
        assertEquals("song-a", playing(alice));

        sessions.playerMoved(alice, otherWorld, null);
        pump();

        assertEquals("song-c", playing(alice), "the world-specific default won");
    }

    @Test
    void worldWithoutAssignmentFallsBackToGlobal() {
        manager.setGlobalPlaylist("calm").join();
        manager.setWorldPlaylist(otherWorld, "forest").join();

        enter(alice, null);

        assertEquals("song-a", playing(alice));
    }

    @Test
    void aMissingWorldPlaylistFallsBackToGlobal() {
        org.bukkit.configuration.file.YamlConfiguration data = new org.bukkit.configuration.file.YamlConfiguration();
        data.set(DefaultMusicManager.ROOT + ".global", "calm");
        data.set(DefaultMusicManager.WORLDS_PATH + "." + world, "does-not-exist");
        manager.applyLoaded(data);

        enter(alice, null);
        pump();

        assertEquals("song-a", playing(alice));
        assertFalse(problems.isEmpty(), "the missing reference is reported");
    }

    @Test
    void aMissingPlaylistWithoutFallbackIsSilentAndReported() {
        org.bukkit.configuration.file.YamlConfiguration data = new org.bukkit.configuration.file.YamlConfiguration();
        data.set(DefaultMusicManager.WORLDS_PATH + "." + world, "does-not-exist");
        manager.applyLoaded(data);

        enter(alice, null);
        pump();

        assertNull(playing(alice));
        assertFalse(problems.isEmpty());
    }

    @Test
    void assignmentChangesDuringPlaybackTransitionTheSource() {
        online.add(FakePlayer.of(alice, world).player());
        manager.setGlobalPlaylist("calm").join();
        enter(alice, null);
        assertEquals("song-a", playing(alice));

        manager.setGlobalPlaylist("forest").join();
        pump();

        assertEquals("song-c", playing(alice));
    }

    @Test
    void removingTheAssignmentStopsTheDefault() {
        online.add(FakePlayer.of(alice, world).player());
        manager.setGlobalPlaylist("calm").join();
        enter(alice, null);

        manager.clearGlobalPlaylist().join();
        pump();

        assertNull(playing(alice));
        assertEquals(PlayerMusicSourceState.Kind.SILENT,
                manager.currentSource(alice).orElseThrow().kind());
    }

    // ------------------------------------------------------------------
    // Region priority
    // ------------------------------------------------------------------

    @Test
    void enteringARegionFadesDefaultOutBeforeRegionStarts() {
        manager.setGlobalPlaylist("calm").join();
        enter(alice, null);
        engine.fades.clear();

        enter(alice, arena);

        assertTrue(engine.fades.contains("out:" + alice));
        assertTrue(engine.sessions.containsKey(alice), "the default keeps playing during the fade");
        assertFalse(sessions.status(arena).sessionActive(), "the region waits for the fade");

        pump();

        assertTrue(sessions.status(arena).sessionActive());
        assertEquals("song-c", playing(alice), "the region playlist owns the source now");
        assertEquals(PlayerMusicSourceState.Kind.REGION,
                manager.currentSource(alice).orElseThrow().kind());
    }

    @Test
    void leavingARegionRestoresTheDefault() {
        manager.setGlobalPlaylist("calm").join();
        enter(alice, arena);
        pump();

        enter(alice, null);
        pump();

        assertEquals("song-a", playing(alice));
        assertEquals(PlayerMusicSourceState.Kind.DEFAULT,
                manager.currentSource(alice).orElseThrow().kind());
    }

    @Test
    void movingBetweenTwoRegionsDoesNotRestartTheDefault() {
        GroupRegion plaza = region("plaza", world, GroupPlaybackMode.SYNC, "calm");
        regions.create(plaza).join();
        enter(alice, arena);
        pump();
        long before = plays();

        enter(alice, plaza);
        pump();

        assertEquals(before + 1, plays(), "exactly the new region started; no default in between");
        assertTrue(sessions.status(plaza).sessionActive());
        assertNull(manager.currentSource(alice).orElseThrow().playlist());
    }

    @Test
    void aRegionWithoutAPlaylistKeepsTheDefaultRunning() {
        manager.setGlobalPlaylist("calm").join();
        GroupRegion quiet = region("quiet", world, GroupPlaybackMode.SYNC, null);
        regions.create(quiet).join();
        enter(alice, null);
        long before = plays();

        enter(alice, quiet);

        assertEquals("song-a", playing(alice));
        assertEquals(before, plays(), "no region session was started");
        assertEquals("quiet", sessions.regionOf(alice).orElseThrow());
    }

    @Test
    void aSilentRegionSuppressesTheDefault() {
        manager.setGlobalPlaylist("calm").join();
        GroupRegion vault = region("vault", world, GroupPlaybackMode.SYNC, null);
        regions.create(vault.withSilent(true)).join();
        enter(alice, null);

        enter(alice, vault.withSilent(true));
        pump();

        assertNull(playing(alice));
        assertEquals(PlayerMusicSourceState.Kind.SILENT,
                manager.currentSource(alice).orElseThrow().kind());
    }

    @Test
    void leavingASilentRegionResumesTheDefault() {
        manager.setGlobalPlaylist("calm").join();
        GroupRegion vault = region("vault", world, GroupPlaybackMode.SYNC, null);
        regions.create(vault.withSilent(true)).join();
        enter(alice, vault.withSilent(true));
        pump();

        enter(alice, null);
        pump();

        assertEquals("song-a", playing(alice));
    }

    // ------------------------------------------------------------------
    // Group modes
    // ------------------------------------------------------------------

    @Test
    void syncSecondEntrantJoinsTheExistingTimelineWithoutRestartingIt() {
        enter(alice, arena);
        long alicePlays = engine.allPlaysOf(alice).size();

        enter(bob, arena);

        assertEquals(alicePlays, engine.allPlaysOf(alice).size(), "alice was not restarted");
        assertEquals(1, engine.allPlaysOf(bob).size());
        assertEquals(2, sessions.status(arena).participantCount());
        assertEquals(0.0, engine.lastTickFor(bob), 1.0);
    }

    @Test
    void onEntryPlayersKeepIndependentTimelines() {
        GroupRegion stage = region("stage", world, GroupPlaybackMode.ON_ENTRY, "calm");
        regions.create(stage).join();
        enter(alice, stage);
        enter(bob, stage);

        engine.finish(alice);

        assertEquals("song-b", sessions.onEntrySessions().stream()
                .filter(session -> session.participants().contains(alice))
                .findFirst().orElseThrow().currentSong());
        assertEquals("song-a", sessions.onEntrySessions().stream()
                .filter(session -> session.participants().contains(bob))
                .findFirst().orElseThrow().currentSong(),
                "bob's independent timeline was untouched");
    }

    @Test
    void aRegionPlaylistChangeAtRuntimeRestartsTheRegionWithoutDefault() {
        enter(alice, arena);
        pump();
        GroupRegion updated = arena.withPlaylist("calm");
        regions.update(updated).join();
        long before = plays();

        sessions.regionUpdated(updated);
        manager.onRegionSaved(updated);
        pump();

        assertEquals(before + 1, plays(), "only the region restarted");
        assertEquals("calm", sessions.status(updated).playlist());
        assertTrue(sessions.status(updated).sessionActive());
    }

    // ------------------------------------------------------------------
    // Disconnect, shutdown, ownership
    // ------------------------------------------------------------------

    @Test
    void disconnectDuringATransitionCancelsThePendingStart() {
        online.add(FakePlayer.of(alice, world).player());
        manager.setGlobalPlaylist("calm").join();
        enter(alice, null);
        manager.setGlobalPlaylist("forest").join();
        assertTrue(scheduler.pending() > 0, "the fade is in flight");

        sessions.playerQuit(alice);
        pump();

        assertNull(playing(alice));
        assertTrue(manager.currentSource(alice).isEmpty(),
                "a disconnected player is no longer tracked");
        assertTrue(engine.stopped.contains(alice));
    }

    @Test
    void shutdownDuringATransitionLeavesNoSourceBehind() {
        online.add(FakePlayer.of(alice, world).player());
        manager.setGlobalPlaylist("calm").join();
        enter(alice, null);
        manager.setGlobalPlaylist("forest").join();
        assertTrue(scheduler.pending() > 0);

        manager.shutdown();
        pump();

        assertNull(playing(alice));
    }

    @Test
    void quitStopsTheDefaultSource() {
        manager.setGlobalPlaylist("calm").join();
        enter(alice, null);

        sessions.playerQuit(alice);

        assertNull(playing(alice));
        assertTrue(engine.stopped.contains(alice));
    }

    @Test
    void noPlayerEverOwnsTwoEngineSessionsAtOnce() {
        manager.setGlobalPlaylist("calm").join();
        enter(alice, null);
        enter(alice, arena);
        pump();
        enter(alice, null);
        pump();

        assertEquals(1, engine.sessions.size(), "the engine holds one session per player");
        assertNotNull(engine.sessions.get(alice));
        assertTrue(manager.currentSource(alice).isPresent());
    }

    @Test
    void leavingDuringTheFadeKeepsTheSameDefaultSource() {
        manager.setGlobalPlaylist("calm").join();
        enter(alice, null);
        UUID sessionBefore = engine.sessions.get(alice).getId();
        long playsBefore = plays();

        enter(alice, arena);
        enter(alice, null);
        pump();

        assertEquals(sessionBefore, engine.sessions.get(alice).getId(),
                "the default source was resumed, not restarted");
        assertEquals(playsBefore, plays());
        assertTrue(engine.fades.contains("cancel:" + alice));
    }

    @Test
    void playersInSeparateRegionsOwnSeparateSources() {
        GroupRegion plaza = region("plaza", world, GroupPlaybackMode.ON_ENTRY, "calm");
        regions.create(plaza).join();
        enter(alice, arena);
        enter(bob, plaza);
        UUID aliceSession = engine.sessions.get(alice).getId();
        UUID bobSession = engine.sessions.get(bob).getId();

        engine.finish(bob);

        assertEquals(aliceSession, engine.sessions.get(alice).getId(), "alice was untouched");
        assertEquals("song-b", engine.sessions.get(bob).getSong().id());
        assertNotEquals(bobSession, engine.sessions.get(bob).getId());
    }

    @Test
    void repeatModeAppliesToTheLiveDefaultSession() {
        manager.setGlobalPlaylist("calm").join();
        enter(alice, null);

        engine.finish(alice);

        assertEquals("song-b", playing(alice), "Repeat ALL advanced the playlist");
    }
}
