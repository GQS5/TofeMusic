package com.tofemusic.modules.individual;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.core.engine.MusicEngineService;
import com.tofemusic.favorites.FavoritesAPI;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaylistSnapshot;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.stats.PlayerStats;
import com.tofemusic.stats.StatsAPI;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Individual playback semantics: independent sessions, replacement, queue
 * ordering, repeat modes, history navigation, completion, cancellation,
 * preferences and the typed API results.
 */
class IndividualPlaybackManagerTest {

    private static final Logger LOGGER = Logger.getLogger("individual-manager-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final FakeEngine engine = new FakeEngine();
    private final AtomicReference<PlayerSettings> settings =
            new AtomicReference<>(PlayerSettings.defaults());
    private final Set<String> favorites = new HashSet<>();
    private final PlayerStats stats = new PlayerStats(123_000, 7, "bad-apple", 3, "Zun",
            List.of("bad-apple"), Map.of(), PlayerStats.CurrentPlayback.none());
    private final Map<String, PlaylistSnapshot> playlists = new HashMap<>();
    private final IndividualPlaybackManager manager = newManager();

    private IndividualPlaybackManager newManager() {
        IndividualPlaybackManager created = new IndividualPlaybackManager(
                engine, settingsApi(), favoritesApi(), statsApi(), playlistsApi(), LOGGER);
        engine.observe(created);
        return created;
    }

    // ------------------------------------------------------------------
    // Session lifecycle
    // ------------------------------------------------------------------

    @Test
    void playStartsASessionAndReportsIt() {
        IndividualResult result = manager.play(alice, "song-a").join();

        assertEquals(new IndividualResult.Playing("song-a"), result);
        assertEquals(List.of("song-a"), engine.started);
        IndividualStatus status = manager.status(alice).orElseThrow();
        assertEquals("song-a", status.currentSong());
        assertEquals(PlaybackState.PLAYING, status.state());
        assertTrue(status.isActive());
    }

    @Test
    void playReplacesThePreviousSession() {
        manager.play(alice, "song-a").join();
        manager.enqueue(alice, "extra").join();

        IndividualResult result = manager.play(alice, "song-b").join();

        assertEquals(new IndividualResult.Playing("song-b"), result);
        assertEquals("song-b", manager.status(alice).orElseThrow().currentSong());
        assertTrue(manager.queue(alice).isEmpty(), "a new track resets the queue");
        assertEquals(List.of("song-a", "song-b"), engine.started);
    }

    @Test
    void sessionsAreIndependentPerPlayer() {
        manager.play(alice, "song-a").join();
        manager.play(bob, "song-b").join();
        manager.enqueue(alice, "a-next").join();

        engine.finish(alice);

        assertEquals("a-next", manager.status(alice).orElseThrow().currentSong());
        assertEquals("song-b", manager.status(bob).orElseThrow().currentSong(),
                "finishing one player's song never touches another player's session");
        assertTrue(manager.queue(bob).isEmpty());
    }

    @Test
    void aStaleStartCallbackCannotTouchAReplacementSession() {
        engine.deferPlay();
        CompletableFuture<IndividualResult> first = manager.play(alice, "song-a");
        CompletableFuture<IndividualResult> second = manager.play(alice, "song-b");

        engine.completePending();
        assertEquals(new IndividualResult.Rejected(IndividualResult.Reason.REPLACED, "song-a"),
                first.join(), "the superseded start reports honestly");
        assertEquals(new IndividualResult.Playing("song-b"), second.join());
        assertEquals("song-b", manager.status(alice).orElseThrow().currentSong());
    }

    @Test
    void unknownSongsAreRejectedExplicitly() {
        engine.unknown.add("ghost");

        IndividualResult result = manager.play(alice, "ghost").join();

        assertInstanceOf(IndividualResult.Rejected.class, result);
        assertEquals(IndividualResult.Reason.UNKNOWN_SONG,
                ((IndividualResult.Rejected) result).reason());
        assertNull(manager.status(alice).orElseThrow().currentSong());
        assertEquals("unknown song", manager.status(alice).orElseThrow().lastError());
    }

    @Test
    void invalidArgumentsAreRejected() {
        assertEquals(IndividualResult.Reason.INVALID_ARGUMENT,
                ((IndividualResult.Rejected) manager.play(alice, " ").join()).reason());
        assertEquals(IndividualResult.Reason.INVALID_ARGUMENT,
                ((IndividualResult.Rejected) manager.play(null, "song-a").join()).reason());
    }

    // ------------------------------------------------------------------
    // Queue
    // ------------------------------------------------------------------

    @Test
    void enqueueAppendsInOrder() {
        manager.play(alice, "song-a").join();

        assertEquals(new IndividualResult.Queued("song-b", 1), manager.enqueue(alice, "song-b").join());
        assertEquals(new IndividualResult.Queued("song-c", 2), manager.enqueue(alice, "song-c").join());
        assertEquals(List.of("song-b", "song-c"), manager.queue(alice));
    }

    @Test
    void enqueueWithoutASessionStartsTheSong() {
        IndividualResult result = manager.enqueue(alice, "song-a").join();
        assertEquals(new IndividualResult.Playing("song-a"), result);
    }

    @Test
    void finishingASongAdvancesToTheNextQueuedOne() {
        manager.play(alice, "song-a").join();
        manager.enqueue(alice, "song-b").join();

        engine.finish(alice);

        assertEquals("song-b", manager.status(alice).orElseThrow().currentSong());
        assertTrue(manager.queue(alice).isEmpty());
        assertEquals(List.of("song-a", "song-b"), engine.started);
    }

    @Test
    void finishingTheLastSongEndsTheSession() {
        manager.play(alice, "song-a").join();

        engine.finish(alice);

        IndividualStatus status = manager.status(alice).orElseThrow();
        assertNull(status.currentSong());
        assertEquals(PlaybackState.STOPPED, status.state());
        assertEquals(1, engine.started.size(), "nothing new was started");
    }

    @Test
    void aForeignFinishDoesNotAdvanceTheQueue() {
        manager.play(alice, "song-a").join();
        manager.enqueue(alice, "song-b").join();

        engine.finishForeign(alice);

        assertEquals("song-a", manager.status(alice).orElseThrow().currentSong(),
                "a finish event from another owner's session is ignored");
        assertEquals(List.of("song-b"), manager.queue(alice));
    }

    @Test
    void removeAndClearQueue() {
        manager.play(alice, "song-a").join();
        manager.enqueue(alice, "song-b").join();
        manager.enqueue(alice, "song-c").join();

        assertEquals(new IndividualResult.Removed("song-b", 1),
                manager.removeFromQueue(alice, 1).join());
        assertEquals(List.of("song-c"), manager.queue(alice));
        assertEquals(IndividualResult.Reason.INVALID_ARGUMENT,
                ((IndividualResult.Rejected) manager.removeFromQueue(alice, 9).join()).reason());

        assertEquals(new IndividualResult.Cleared(1), manager.clearQueue(alice).join());
        assertTrue(manager.queue(alice).isEmpty());
        assertEquals("song-a", manager.status(alice).orElseThrow().currentSong(),
                "clearing the queue keeps the current song");
    }

    // ------------------------------------------------------------------
    // Repeat and navigation
    // ------------------------------------------------------------------

    @Test
    void repeatAllWrapsTheWholeSession() {
        manager.setRepeat(alice, RepeatMode.ALL);
        manager.play(alice, "song-a").join();
        manager.enqueue(alice, "song-b").join();

        engine.finish(alice);
        engine.finish(alice);

        assertEquals("song-a", manager.status(alice).orElseThrow().currentSong());
        assertEquals(List.of("song-a", "song-b", "song-a"), engine.started);
    }

    @Test
    void repeatOneReplaysTheSameSong() {
        manager.setRepeat(alice, RepeatMode.ONE);
        manager.play(alice, "song-a").join();

        engine.finish(alice);

        assertEquals("song-a", manager.status(alice).orElseThrow().currentSong());
        assertEquals(List.of("song-a", "song-a"), engine.started);
    }

    @Test
    void repeatOffDoesNotWrap() {
        manager.setRepeat(alice, RepeatMode.NONE);
        manager.play(alice, "song-a").join();

        engine.finish(alice);
        engine.finish(alice);

        assertNull(manager.status(alice).orElseThrow().currentSong());
    }

    @Test
    void nextWalksTheWholeQueueAndStopsAtTheEnd() {
        manager.play(alice, "song-a").join();
        manager.enqueue(alice, "song-b").join();
        manager.enqueue(alice, "song-c").join();

        assertEquals(new IndividualResult.Playing("song-b"), manager.next(alice).join());
        assertEquals(new IndividualResult.Playing("song-c"), manager.next(alice).join());
        assertEquals(IndividualResult.Reason.EMPTY_QUEUE,
                ((IndividualResult.Rejected) manager.next(alice).join()).reason());

        assertEquals(new IndividualResult.Playing("song-c"), manager.previous(alice).join(),
                "previous walks the history even after the queue ran out");
    }

    @Test
    void nextThenPreviousRoundTrips() {
        manager.play(alice, "song-a").join();
        manager.enqueue(alice, "song-b").join();
        manager.next(alice).join();

        IndividualResult back = manager.previous(alice).join();

        assertEquals(new IndividualResult.Playing("song-a"), back);
        assertEquals(List.of("song-b"), manager.queue(alice),
                "the song you left goes back to the front of the queue");
    }

    @Test
    void nextAtTheEndStopsTheCurrentSong() {
        manager.play(alice, "song-a").join();

        IndividualResult result = manager.next(alice).join();

        assertEquals(IndividualResult.Reason.EMPTY_QUEUE,
                ((IndividualResult.Rejected) result).reason());
        assertTrue(engine.stopped.contains(alice), "nothing to skip to: playback stops");
    }

    @Test
    void nextAndPreviousRequireASession() {
        assertEquals(IndividualResult.Reason.NO_SESSION,
                ((IndividualResult.Rejected) manager.next(bob).join()).reason());
        assertEquals(IndividualResult.Reason.NO_SESSION,
                ((IndividualResult.Rejected) manager.previous(bob).join()).reason());
    }

    // ------------------------------------------------------------------
    // Controls
    // ------------------------------------------------------------------

    @Test
    void stopClearsTheSessionAndCancelsTheEngine() {
        manager.play(alice, "song-a").join();

        assertEquals(new IndividualResult.Stopped(), manager.stop(alice).join());

        assertTrue(manager.status(alice).isEmpty(), "the session is forgotten");
        assertTrue(engine.stopped.contains(alice));
        assertEquals(IndividualResult.Reason.NOTHING_PLAYING,
                ((IndividualResult.Rejected) manager.stop(alice).join()).reason());
    }

    @Test
    void pauseAndResumeMapToTypedResults() {
        manager.play(alice, "song-a").join();

        assertEquals(new IndividualResult.Paused(), manager.pause(alice).join());
        assertEquals(PlaybackState.PAUSED, manager.status(alice).orElseThrow().state());

        assertEquals(new IndividualResult.Resumed(), manager.resume(alice).join());
        assertEquals(PlaybackState.PLAYING, manager.status(alice).orElseThrow().state());

        assertEquals(IndividualResult.Reason.NOTHING_PLAYING,
                ((IndividualResult.Rejected) manager.pause(bob).join()).reason());
    }

    @Test
    void fadingGoesThroughTheEngine() {
        manager.fadeIn(alice);
        manager.fadeOut(alice);

        assertEquals(List.of("in", "out"), engine.fades);
    }

    // ------------------------------------------------------------------
    // Preferences and shared storage
    // ------------------------------------------------------------------

    @Test
    void volumeAndSpeedAreNormalizedAndStored() {
        manager.setVolume(alice, 35);
        assertEquals(40, manager.volume(alice), "the settings model rounds to 10% steps");

        manager.setSpeed(alice, 1.4);
        assertEquals(1.5, manager.speed(alice), "the settings model snaps to an allowed speed");
    }

    @Test
    void repeatIsStoredInTheEngineAndPersisted() {
        assertEquals(RepeatMode.ALL, manager.setRepeat(alice, RepeatMode.ALL));

        assertEquals(RepeatMode.ALL, engine.repeat(alice));
        assertEquals(RepeatMode.ALL, settings.get().repeatMode(), "repeat is a persisted preference");
        assertEquals(RepeatMode.ALL, manager.repeat(alice));
    }

    @Test
    void aNewSessionRestoresThePersistedRepeatPreference() {
        settings.set(settings.get().withRepeat(RepeatMode.ONE));
        engine.repeats.clear();

        manager.play(alice, "song-a").join();

        assertEquals(RepeatMode.ONE, engine.repeat(alice));
    }

    @Test
    void favoritesAndStatisticsComeFromSharedStorage() {
        favorites.add("song-a");

        assertTrue(manager.favorites(alice).contains("song-a"));
        assertTrue(manager.status(alice).isEmpty(), "no session, no status");
        manager.play(alice, "song-a").join();
        assertTrue(manager.status(alice).orElseThrow().favorite());
        assertEquals(123_000, manager.status(alice).orElseThrow().listeningMillis());

        assertTrue(manager.toggleFavorite(alice, "song-b"), "new favorite");
        assertFalse(manager.toggleFavorite(alice, "song-b"), "toggled back off");
        assertEquals(stats, manager.statistics(alice));
    }

    // ------------------------------------------------------------------
    // Playlists
    // ------------------------------------------------------------------

    @Test
    void playingAPlaylistQueuesEverySongInOrder() {
        playlists.put("Roadtrip", snapshot(alice, "Roadtrip",
                List.of("song-a", "song-b", "song-c")));

        IndividualResult result = manager.playPlaylist(alice, "Roadtrip").join();

        assertEquals(new IndividualResult.Playing("song-a"), result);
        assertEquals(List.of("song-b", "song-c"), manager.queue(alice));
    }

    @Test
    void aMissingPlaylistIsReportedNotIgnored() {
        IndividualResult result = manager.playPlaylist(alice, "nope").join();

        assertEquals(IndividualResult.Reason.PLAYLIST_NOT_FOUND,
                ((IndividualResult.Rejected) result).reason());
    }

    @Test
    void anEmptyPlaylistIsReported() {
        playlists.put("Empty", snapshot(alice, "Empty", List.of()));

        IndividualResult result = manager.playPlaylist(alice, "Empty").join();

        assertEquals(IndividualResult.Reason.PLAYLIST_EMPTY,
                ((IndividualResult.Rejected) result).reason());
    }

    // ------------------------------------------------------------------
    // Doubles
    // ------------------------------------------------------------------

    private static PlaylistSnapshot snapshot(UUID playerId, String name, List<String> songs) {
        return new PlaylistSnapshot(playerId, name, 0, songs,
                songs.isEmpty() ? null : songs.get(0), PlaylistRepeat.NONE, false,
                PlaybackState.STOPPED, 0);
    }

    private SettingsAPI settingsApi() {
        return proxy(SettingsAPI.class, (method, args) -> switch (method) {
            case "getSettings", "getSnapshot" -> settings.get();
            case "next" -> settings.updateAndGet(current -> current.next((SettingKey) args[1]));
            case "previous" -> settings.updateAndGet(current -> current.previous((SettingKey) args[1]));
            case "update" -> settings.updateAndGet(current ->
                    ((UnaryOperator<PlayerSettings>) args[1]).apply(current));
            default -> defaultValue(method);
        });
    }

    private FavoritesAPI favoritesApi() {
        return proxy(FavoritesAPI.class, (method, args) -> switch (method) {
            case "isFavorite" -> favorites.contains((String) args[1]);
            case "add" -> favorites.add((String) args[1]);
            case "remove" -> favorites.remove((String) args[1]);
            case "toggle" -> favorites.contains((String) args[1])
                    ? !favorites.remove((String) args[1])
                    : favorites.add((String) args[1]);
            case "list" -> Set.copyOf(favorites);
            case "count" -> favorites.size();
            default -> defaultValue(method);
        });
    }

    private StatsAPI statsApi() {
        return proxy(StatsAPI.class, (method, args) -> stats);
    }

    private com.tofemusic.api.PlaylistAPI playlistsApi() {
        playlistsProxy = proxy(com.tofemusic.api.PlaylistAPI.class, (method, args) -> switch (method) {
            case "forPlayer" -> playlistsProxy;
            case "show" -> {
                PlaylistSnapshot found = playlists.get((String) args[0]);
                yield CompletableFuture.completedFuture(found == null
                        ? new com.tofemusic.api.PlaylistResult.NotFound((String) args[0])
                        : new com.tofemusic.api.PlaylistResult.Shown(found));
            }
            case "stop" -> CompletableFuture.completedFuture(new com.tofemusic.api.PlaylistResult.NoActive());
            case "playlistNames" -> List.copyOf(playlists.keySet());
            default -> defaultValue(method);
        });
        return playlistsProxy;
    }

    private com.tofemusic.api.PlaylistAPI playlistsProxy;

    private static <T> T proxy(Class<T> type, MethodHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    Object result = handler.handle(method.getName(), args);
                    if (result == null && method.getReturnType().isPrimitive()) {
                        return primitiveDefault(method.getReturnType());
                    }
                    return result;
                }));
    }

    private interface MethodHandler {
        Object handle(String method, Object[] args);
    }

    private static Object defaultValue(String method) {
        return null;
    }

    private static Object primitiveDefault(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == double.class) {
            return 0.0;
        }
        if (type == float.class) {
            return 0.0f;
        }
        return null;
    }

    // ------------------------------------------------------------------
    // R-03: request ordering and module shutdown
    // ------------------------------------------------------------------

    @Test
    void previousWithoutHistoryDoesNotOrphanAPendingStart() {
        engine.deferPlay();
        CompletableFuture<IndividualResult> start = manager.play(alice, "song-a");

        assertEquals(new IndividualResult.Rejected(IndividualResult.Reason.EMPTY_QUEUE, "previous"),
                manager.previous(alice).join());
        engine.completePending();

        assertEquals(new IndividualResult.Playing("song-a"), start.join(),
                "a refused Previous must not disown the song that is starting");
        UUID engineSession = engine.sessions.get(alice).getId();
        manager.enqueue(alice, "song-b").join();
        engine.finish(alice);
        assertNotEquals(engineSession, engine.sessions.get(alice).getId());
        assertEquals("song-b", manager.status(alice).orElseThrow().currentSong(),
                "the owned session still advances its queue when it finishes");
    }

    @Test
    void noPlaybackStartsAfterTheModuleStopped() {
        manager.play(alice, "song-a").join();
        manager.stopAll();
        engine.started.clear();

        IndividualResult result = manager.play(alice, "song-b").join();

        assertTrue(result instanceof IndividualResult.Rejected, "refused after shutdown: " + result);
        assertTrue(engine.started.isEmpty(), "nothing reached the engine after shutdown");
        assertTrue(engine.sessions.isEmpty());
    }

    @Test
    void aStaleStartNeverStopsTheReplacementSession() {
        engine.deferPlay();
        CompletableFuture<IndividualResult> first = manager.play(alice, "song-a");
        CompletableFuture<IndividualResult> second = manager.play(alice, "song-b");
        engine.completePending();

        first.join();
        assertEquals(new IndividualResult.Playing("song-b"), second.join());
        assertEquals("song-b", engine.sessions.get(alice).getSong().id(),
                "the stale receipt may only stop its own engine session");
    }

    // ------------------------------------------------------------------
    // P2: R-18 broken tracks, R-19 long Repeat ALL cycles, R-20 queue races
    // ------------------------------------------------------------------

    @Test
    void aBrokenQueuedSongIsSkippedInsteadOfEndingTheSession() {
        engine.unknown.add("broken");
        manager.play(alice, "song-a").join();
        manager.enqueue(alice, "broken").join();
        manager.enqueue(alice, "song-c").join();

        engine.finish(alice);

        assertEquals("song-c", manager.status(alice).orElseThrow().currentSong(),
                "the session continues with the next playable song");
        assertEquals("song-c", engine.sessions.get(alice).getSong().id());
    }

    @Test
    void aQueueOfOnlyBrokenSongsEndsInsteadOfLooping() {
        settings.set(PlayerSettings.defaults().withRepeat(RepeatMode.ALL));
        engine.unknown.add("broken-1");
        engine.unknown.add("broken-2");
        manager.play(alice, "song-a").join();
        manager.enqueue(alice, "broken-1").join();
        manager.enqueue(alice, "broken-2").join();
        engine.unknown.add("song-a");

        engine.finish(alice);

        assertTrue(engine.sessions.isEmpty(), "nothing playable is left, so nothing plays");
    }

    @Test
    void repeatAllKeepsEverySongOfALongCycle() {
        settings.set(PlayerSettings.defaults().withRepeat(RepeatMode.ALL));
        manager.play(alice, "s0").join();
        for (int i = 1; i < 70; i++) {
            manager.enqueue(alice, "s" + i).join();
        }
        for (int i = 0; i < 70; i++) {
            engine.finish(alice);
        }

        assertEquals("s0", manager.status(alice).orElseThrow().currentSong(),
                "after 70 songs the cycle starts again at its first song");
        assertEquals(69, manager.queue(alice).size(), "no song of the cycle was lost");
        assertEquals(new IndividualResult.Playing("s69"), manager.previous(alice).join(),
                "Previous still walks back across the wrap");
    }

    @Test
    void removingByPositionChecksTheSongInTheSameStep() {
        manager.play(alice, "song-a").join();
        manager.enqueue(alice, "song-b").join();
        manager.enqueue(alice, "song-c").join();

        IndividualResult stale = manager.removeFromQueue(alice, 1, "song-c").join();

        assertTrue(stale instanceof IndividualResult.Rejected, "position 1 is no longer song-c: " + stale);
        assertEquals(List.of("song-b", "song-c"), manager.queue(alice));
        assertEquals(new IndividualResult.Removed("song-b", 1), manager.removeFromQueue(alice, 1, "song-b").join());
    }

    /** A MusicEngineService double that behaves like the real engine's session map. */
    static final class FakeEngine implements MusicEngineService {

        final List<String> started = new ArrayList<>();
        final List<UUID> stopped = new ArrayList<>();
        final List<String> fades = new ArrayList<>();
        final Set<String> unknown = new HashSet<>();
        final Map<UUID, RepeatMode> repeats = new HashMap<>();
        final List<PlaybackListener> listeners = new ArrayList<>();
        final Map<UUID, PlaybackSession> sessions = new HashMap<>();
        Collection<String> songs = List.of("song-a", "song-b", "song-c");

        private boolean defer;
        private final List<Pending> pending = new ArrayList<>();

        private record Pending(CompletableFuture<Receipt> future, Receipt receipt) {
        }

        void deferPlay() {
            defer = true;
        }

        void completePending() {
            defer = false;
            List<Pending> copy = new ArrayList<>(pending);
            pending.clear();
            for (Pending entry : copy) {
                entry.future().complete(entry.receipt());
            }
        }

        void finish(UUID playerId) {
            PlaybackSession session = sessions.remove(playerId);
            if (session != null) {
                for (PlaybackListener listener : List.copyOf(listeners)) {
                    listener.onFinish(session);
                }
            }
        }

        void finishForeign(UUID playerId) {
            PlaybackSession foreign = new PlaybackSession(UUID.randomUUID(), playerId,
                    TestSongs.syntheticSong("foreign", 10, 10.0), LoopPolicy.disabled(), 0,
                    PlaybackState.PLAYING, 0, 0);
            for (PlaybackListener listener : List.copyOf(listeners)) {
                listener.onFinish(foreign);
            }
        }

        @Override
        public CompletableFuture<Receipt> play(UUID playerId, String songId, PlaybackOptions options) {
            if (unknown.contains(songId)) {
                return CompletableFuture.completedFuture(new Rejected(songId, "unknown song"));
            }
            PlaybackSession previous = sessions.get(playerId);
            if (previous != null) {
                for (PlaybackListener listener : List.copyOf(listeners)) {
                    listener.onStop(previous);
                }
            }
            PlaybackSession session = new PlaybackSession(UUID.randomUUID(), playerId,
                    TestSongs.syntheticSong(songId, 10, 10.0), LoopPolicy.disabled(), 0,
                    PlaybackState.PLAYING, 0, 0);
            sessions.put(playerId, session);
            started.add(songId);
            for (PlaybackListener listener : List.copyOf(listeners)) {
                listener.onStart(session);
            }
            Receipt receipt = new Started(songId, session.getId());
            if (!defer) {
                return CompletableFuture.completedFuture(receipt);
            }
            CompletableFuture<Receipt> future = new CompletableFuture<>();
            pending.add(new Pending(future, receipt));
            return future;
        }

        final List<UUID> sessionStops = new ArrayList<>();

        @Override
        public CompletableFuture<Boolean> stopSession(UUID playerId, UUID sessionId) {
            sessionStops.add(sessionId);
            PlaybackSession current = sessions.get(playerId);
            if (current == null || !current.getId().equals(sessionId)) {
                return CompletableFuture.completedFuture(false);
            }
            return stop(playerId);
        }

        @Override
        public CompletableFuture<Boolean> stop(UUID playerId) {
            PlaybackSession session = sessions.remove(playerId);
            stopped.add(playerId);
            if (session != null) {
                for (PlaybackListener listener : List.copyOf(listeners)) {
                    listener.onStop(session);
                }
            }
            return CompletableFuture.completedFuture(session != null);
        }

        @Override
        public CompletableFuture<Boolean> pause(UUID playerId) {
            PlaybackSession session = sessions.get(playerId);
            if (session == null) {
                return CompletableFuture.completedFuture(false);
            }
            for (PlaybackListener listener : List.copyOf(listeners)) {
                listener.onPause(session);
            }
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Boolean> resume(UUID playerId) {
            PlaybackSession session = sessions.get(playerId);
            if (session == null) {
                return CompletableFuture.completedFuture(false);
            }
            for (PlaybackListener listener : List.copyOf(listeners)) {
                listener.onResume(session);
            }
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Optional<Status>> status(UUID playerId) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        @Override
        public AutoCloseable observe(PlaybackListener listener) {
            listeners.add(listener);
            return () -> listeners.remove(listener);
        }

        @Override
        public RepeatMode repeat(UUID playerId) {
            return repeats.getOrDefault(playerId, RepeatMode.NONE);
        }

        @Override
        public RepeatMode setRepeat(UUID playerId, RepeatMode mode) {
            if (mode == null || mode == RepeatMode.NONE) {
                repeats.remove(playerId);
                return RepeatMode.NONE;
            }
            repeats.put(playerId, mode);
            return mode;
        }

        @Override
        public Collection<String> songIds() {
            return songs;
        }

        @Override
        public void fadeIn(UUID playerId) {
            fades.add("in");
        }

        @Override
        public void fadeOut(UUID playerId) {
            fades.add("out");
        }

        @Override
        public void cancelFade(UUID playerId) {
        }

        @Override
        public Snapshot snapshot() {
            return new Snapshot(sessions.size(), 0, 0);
        }
    }
}
