package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.TofeMusicApi;
import com.tofemusic.core.engine.NativeMusicEngineService;
import com.tofemusic.engine.PlaybackDispatcher;
import com.tofemusic.engine.PlaybackEngine;
import com.tofemusic.engine.SongCache;
import com.tofemusic.engine.SongLibrary;
import com.tofemusic.favorites.FavoritesAPI;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.modules.individual.IndividualPlaybackManager;
import com.tofemusic.modules.individual.IndividualResult;
import com.tofemusic.parser.nbs.NbsSongParser;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.stats.StatsAPI;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Phase 9 cross-system paths on the real playback stack: NBS files on disk,
 * the song library, the dispatcher with its request tickets, the public
 * MusicAPI implementation and the native engine service, with the Group,
 * Default Music and Individual modules on top. Only the Bukkit server is
 * absent; nothing here replaces live Paper/Folia verification.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class CrossSystemIntegrationTest {

    private static final Logger LOGGER = Logger.getLogger("cross-system-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    @TempDir
    Path songsDir;

    private final UUID world = UUID.randomUUID();
    private final UUID alice = UUID.randomUUID();
    private final DefaultMusicTestSupport.ManualTransitionScheduler transitions =
            new DefaultMusicTestSupport.ManualTransitionScheduler();
    private final Map<String, List<String>> playlistSongs = new HashMap<>(Map.of(
            "calm", List.of("song-a", "song-b"),
            "forest", List.of("song-c")));
    private PlaybackDispatcher dispatcher;
    private TofeMusicApi api;
    private NativeMusicEngineService engine;
    private GroupRegionManager regions;
    private GroupSessionManager sessions;
    private DefaultMusicManager defaults;
    private IndividualPlaybackManager individual;

    @BeforeEach
    void setUp() throws IOException {
        for (String name : List.of("song-a", "song-b", "song-c", "solo-1", "solo-2")) {
            List<int[]> notes = new ArrayList<>();
            for (int t = 0; t < 40; t++) {
                notes.add(new int[]{t, 0, 0, 45});
            }
            try (OutputStream out = Files.newOutputStream(songsDir.resolve(name + ".nbs"))) {
                TestSongs.writeNbs(out, new TestSongs.NbsSpec(40, 1, 10.0, name, "test", "test", "test",
                        false, 0, 0, notes));
            }
        }
        SongLibrary library = new SongLibrary(songsDir, new SongCache(10), List.of(new NbsSongParser()), LOGGER);
        SettingsAPI settings = proxy(SettingsAPI.class, Map.of(
                "getSettings", args -> PlayerSettings.defaults(),
                "getSnapshot", args -> PlayerSettings.defaults()));
        dispatcher = new PlaybackDispatcher(new PlaybackEngine(new TestSongs.CountingNotePlayer(), settings),
                new TestSongs.FakePlatform(), 1);
        dispatcher.start();
        api = new TofeMusicApi(dispatcher, library);
        engine = new NativeMusicEngineService(api);

        PlaylistAPI playlists = DefaultMusicTestSupport.playlists(playlistSongs);
        regions = new GroupRegionManager(10, 100_000, LOGGER);
        sessions = new GroupSessionManager(engine,
                name -> CompletableFuture.completedFuture(playlistSongs.getOrDefault(name, List.of())), LOGGER);
        defaults = new DefaultMusicManager(engine, playlists, regions, sessions,
                DefaultMusicTestSupport.DIRECT, () -> new ArrayList<org.bukkit.entity.Player>(),
                new DefaultMusicConfig(0L, RepeatMode.ALL), LOGGER, transitions);
        sessions.setMembershipObserver(defaults);
        sessions.setEntryGate(defaults::prepareRegionStart);
        engine.observe(sessions);
        engine.observe(defaults);

        individual = new IndividualPlaybackManager(engine, settings,
                proxy(FavoritesAPI.class, Map.of()), proxy(StatsAPI.class, Map.of("getStats", args -> new com.tofemusic.stats.PlayerStats(0, 0, null, 0, null,
                        List.of(), Map.of(), com.tofemusic.stats.PlayerStats.CurrentPlayback.none()))), playlists, LOGGER);
        engine.observe(individual);
    }

    @AfterEach
    void tearDown() {

        sessions.shutdown();
        api.shutdown();
    }

    private GroupRegion region(String name, GroupPlaybackMode mode, String playlist, int x) {
        return new GroupRegion(name, world, RegionBounds.between(x, 0, 0, x + 9, 9, 9), mode, playlist,
                RepeatMode.ALL, 0L);
    }

    private Optional<String> playing(UUID player) {
        return api.getSession(player).map(PlaybackSession::getSong).map(song -> song.id());
    }

    private void await(String what, BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            transitions.runAll();
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(10);
        }
        fail(what);
    }

    private void awaitPlaying(UUID player, String song) throws InterruptedException {
        await(player + " should hear " + song + " but hears " + playing(player),
                () -> playing(player).equals(Optional.of(song)));
    }

    /** Lets every queued engine task and transition finish. */
    private void settle() throws Exception {
        for (int i = 0; i < 5; i++) {
            transitions.runAll();
            dispatcher.submitAsync(() -> null).get(5, TimeUnit.SECONDS);
            Thread.sleep(20);
        }
    }

    @Test
    void defaultMusicHandsOverToARegionAndTakesBackOnExit() throws Exception {
        GroupRegion arena = region("arena", GroupPlaybackMode.SYNC, "calm", 0);
        regions.create(arena).join();
        defaults.setGlobalPlaylist("forest").join();
        sessions.playerMoved(alice, world, null);
        defaults.requestTransition(alice);
        awaitPlaying(alice, "song-c");

        sessions.playerMoved(alice, world, arena);
        awaitPlaying(alice, "song-a");

        sessions.playerMoved(alice, world, null);
        awaitPlaying(alice, "song-c");
    }

    @Test
    void deletingTheRegionOnTheRealStackRestoresDefaultMusic() throws Exception {
        GroupRegion arena = region("arena", GroupPlaybackMode.ON_ENTRY, "calm", 0);
        regions.create(arena).join();
        defaults.setGlobalPlaylist("forest").join();
        sessions.playerMoved(alice, world, arena);
        awaitPlaying(alice, "song-a");

        regions.delete("arena").join();
        sessions.regionRemoved("arena");

        awaitPlaying(alice, "song-c");
    }

    @Test
    void aMissingSongFileIsSkippedByIndividualPlayback() throws Exception {
        assertEquals(new IndividualResult.Playing("solo-1"), individual.play(alice, "solo-1").join());
        individual.enqueue(alice, "ghost").join();
        individual.enqueue(alice, "solo-2").join();

        individual.next(alice).join();

        awaitPlaying(alice, "solo-2");
        assertEquals("solo-2", individual.status(alice).orElseThrow().currentSong());
    }

    @Test
    void quickRegionHopsEndOnTheLastRegionsMusic() throws Exception {
        GroupRegion north = region("north", GroupPlaybackMode.SYNC, "calm", 0);
        GroupRegion south = region("south", GroupPlaybackMode.SYNC, "forest", 100);
        regions.create(north).join();
        regions.create(south).join();

        for (int i = 0; i < 20; i++) {
            sessions.playerMoved(alice, world, i % 2 == 0 ? north : south);
        }
        sessions.playerMoved(alice, world, north);

        awaitPlaying(alice, "song-a");
        settle();
        assertEquals(Optional.of("song-a"), playing(alice), "a stale start must not win after the hops settle");
        assertEquals(Optional.of("north"), sessions.regionOf(alice));
    }

    @Test
    void manyPlayersMovingConcurrentlyEndInAConsistentState() throws Exception {
        GroupRegion north = region("north", GroupPlaybackMode.SYNC, "calm", 0);
        GroupRegion south = region("south", GroupPlaybackMode.ON_ENTRY, "forest", 100);
        regions.create(north).join();
        regions.create(south).join();
        int players = 24;
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            ids.add(UUID.randomUUID());
        }
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch go = new CountDownLatch(1);
        List<CompletableFuture<Void>> runs = new ArrayList<>();
        for (int p = 0; p < players; p++) {
            UUID id = ids.get(p);
            int seed = p;
            runs.add(CompletableFuture.runAsync(() -> {
                try {
                    go.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int step = 0; step < 15; step++) {
                    int choice = (seed + step) % 3;
                    sessions.playerMoved(id, world, choice == 0 ? north : choice == 1 ? south : null);
                }
            }, pool));
        }
        go.countDown();
        CompletableFuture.allOf(runs.toArray(CompletableFuture[]::new)).get(30, TimeUnit.SECONDS);
        pool.shutdown();
        settle();

        // Every player ends where their last move put them, hearing exactly that
        // region's music (or nothing outside any region with no default set).
        for (int p = 0; p < players; p++) {
            UUID id = ids.get(p);
            int last = (p + 14) % 3;
            Optional<String> expectedRegion = last == 0 ? Optional.of("north")
                    : last == 1 ? Optional.of("south") : Optional.empty();
            Optional<String> expectedSong = last == 0 ? Optional.of("song-a")
                    : last == 1 ? Optional.of("song-c") : Optional.empty();
            assertEquals(expectedRegion, sessions.regionOf(id), "membership of player " + p);
            String reason = "playback of player " + p;
            await(reason + ": expected " + expectedSong + " but was " + playing(id),
                    () -> playing(id).equals(expectedSong));
        }
        assertTrue(sessions.status(north).sessionActive());
    }

    @Test
    void aQuitReleasesPlaybackAndRequestState() throws Exception {
        GroupRegion arena = region("arena", GroupPlaybackMode.SYNC, "calm", 0);
        regions.create(arena).join();
        sessions.playerMoved(alice, world, arena);
        awaitPlaying(alice, "song-a");

        sessions.playerQuit(alice);
        api.stopAsync(alice).thenRun(() -> api.releaseRequests(alice)).get(5, TimeUnit.SECONDS);
        settle();

        assertEquals(Optional.empty(), playing(alice));
        assertEquals(Optional.empty(), sessions.regionOf(alice));
        assertEquals(0L, api.currentRequest(alice), "the quit released the player's request ticket");
        assertTrue(!sessions.status(arena).sessionActive(), "the last participant left, so the region is idle");
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, Map<String, java.util.function.Function<Object[], Object>> answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (target, method, args) -> {
                    var answer = answers.get(method.getName());
                    if (answer != null) {
                        return answer.apply(args);
                    }
                    Class<?> returns = method.getReturnType();
                    if (returns == boolean.class) {
                        return false;
                    }
                    if (returns == int.class || returns == long.class || returns == double.class) {
                        return returns == int.class ? 0 : returns == long.class ? 0L : 0.0;
                    }
                    if (CompletableFuture.class.isAssignableFrom(returns)) {
                        return CompletableFuture.completedFuture(null);
                    }
                    if (returns == Optional.class) {
                        return Optional.empty();
                    }
                    if (List.class.isAssignableFrom(returns)) {
                        return List.of();
                    }
                    if (java.util.Set.class.isAssignableFrom(returns)) {
                        return java.util.Set.of();
                    }
                    return null;
                }));
    }
}
