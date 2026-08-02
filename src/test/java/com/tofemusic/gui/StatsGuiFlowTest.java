package com.tofemusic.gui;

import com.tofemusic.api.CacheStats;
import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackListener;
import com.tofemusic.api.PlaybackStartResult;
import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistInfo;
import com.tofemusic.api.PlaylistListener;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.api.SongLoadResult;
import com.tofemusic.favorites.FavoritesAPI;
import com.tofemusic.gui.input.AnvilPrompt;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.render.IconFactory;
import com.tofemusic.gui.render.InventoryRenderer;
import com.tofemusic.gui.render.ItemActionMap;
import com.tofemusic.gui.view.ConfirmView;
import com.tofemusic.gui.view.CreatePlaylistView;
import com.tofemusic.gui.view.MainMenuView;
import com.tofemusic.gui.view.MenuView;
import com.tofemusic.gui.view.PlaylistBrowserView;
import com.tofemusic.gui.view.PlaylistEditorView;
import com.tofemusic.gui.view.PlaylistView;
import com.tofemusic.gui.view.SettingsView;
import com.tofemusic.gui.view.SongsView;
import com.tofemusic.gui.view.StatsData;
import com.tofemusic.gui.view.StatsView;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaylistSnapshot;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;
import com.tofemusic.model.SongMetadata;
import com.tofemusic.model.TempoMap;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.stats.PlayerStats;
import com.tofemusic.stats.StatsAPI;
import com.tofemusic.test.FakePlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless controller-flow tests for the Statistics GUI: Main Menu -> Statistics
 * navigation and back, stats snapshot provisioning (playlist count + live
 * session), and the ticker path refreshing only the live rows while preserving
 * the accumulated statistics.
 */
class StatsGuiFlowTest {

    private static final Messages MESSAGES = Messages.defaults();
    private static final GuiSettings SETTINGS = new GuiSettings(
            true, GuiOverlayStyle.ACTIONBAR, 5000, 24, false, 0xFF55FFFF, "accent");
    private static final PlatformScheduler DIRECT = new PlatformScheduler() {
        @Override
        public Task runRepeating(Runnable task, long periodTicks) {
            return () -> {
            };
        }

        @Override
        public void runOnMain(Runnable task) {
            task.run();
        }

        @Override
        public void runOnEntity(Entity entity, Runnable task) {
            task.run();
        }
    };

    private final FakePlayer fakePlayer = FakePlayer.of();
    private final FakeMusicAPI musicAPI = new FakeMusicAPI();
    private final FakePlaylistAPI playlistAPI = new FakePlaylistAPI();
    private final FakeStatsAPI statsAPI = new FakeStatsAPI();
    private final FakeAnvil anvil = new FakeAnvil();
    private final PlayerGui gui = new PlayerGui(fakePlayer.player());
    private final GuiController controller = newController();

    private GuiController newController() {
        Map<String, MenuView> views = new LinkedHashMap<>();
        views.put("main", new MainMenuView());
        views.put("songs", new SongsView());
        views.put("settings", new SettingsView());
        views.put("playlists", new PlaylistBrowserView());
        views.put("playlist", new PlaylistView());
        views.put("create-playlist", new CreatePlaylistView());
        views.put("playlist-editor", new PlaylistEditorView());
        views.put("confirm", new ConfirmView());
        views.put("stats", new StatsView());
        InventoryRenderer renderer = new InventoryRenderer(new IconFactory());
        return new GuiController(views, renderer, new ItemActionMap(), MESSAGES, SETTINGS, musicAPI,
                playlistAPI, DIRECT, anvil, new FakeFavoritesAPI(), statsAPI, new FakeSettingsAPI());
    }

    private void openStatsFromMain() {
        gui.stack().push("main");
        controller.handle(fakePlayer.player(), gui, new MenuAction.Open("stats"));
    }

    @Test
    void openStatsFromMainNavigatesAndBackReturnsToMain() {
        openStatsFromMain();
        assertEquals("stats", gui.view(), "Statistics card opens the stats view");

        StatsData data = gui.statsData();
        assertNotNull(data, "stats data is provisioned synchronously");
        assertEquals(2, data.playlistCount(), "playlist count mirrors PlaylistAPI.list()");
        assertEquals(7, data.stats().songsPlayed(), "accumulated stats come from StatsAPI");

        controller.handle(fakePlayer.player(), gui, new MenuAction.Back());
        assertEquals("main", gui.view(), "Back returns to the Main Menu");
    }

    @Test
    void statsSnapshotCarriesTheLiveSession() {
        musicAPI.session = session(100); // positionSeconds = 100 / 10 = 10
        openStatsFromMain();

        StatsData data = gui.statsData();
        assertNotNull(data);
        assertEquals("bad-apple", data.currentSongId());
        assertEquals("Zun", data.currentArtist());
        assertEquals(PlaybackState.PLAYING, data.state());
        assertEquals(10.0, data.positionSeconds());
        assertEquals(100.0, data.lengthSeconds());
    }

    @Test
    void tickRefreshUpdatesOnlyLiveFields() {
        musicAPI.session = session(100); // positionSeconds = 10
        openStatsFromMain();
        StatsData initial = gui.statsData();
        assertNotNull(initial);
        assertEquals(10.0, initial.positionSeconds());

        musicAPI.session = session(500); // positionSeconds = 50
        controller.refreshStatsLive(fakePlayer.player(), gui);

        StatsData refreshed = gui.statsData();
        assertEquals(50.0, refreshed.positionSeconds(), "ticker refreshes the live position");
        assertEquals(7, refreshed.stats().songsPlayed(), "accumulated statistics are preserved");
        assertEquals(2, refreshed.playlistCount(), "playlist count is preserved between ticks");
    }

    @Test
    void tickDoesNothingWhenStatsViewIsClosed() {
        openStatsFromMain();
        gui.setView("main");
        StatsData before = gui.statsData();
        musicAPI.session = session(500);
        controller.refreshStatsLive(fakePlayer.player(), gui);
        assertEquals(before, gui.statsData(), "no refresh when the stats view is not open");
    }

    @Test
    void tickRefreshDoesNotBlockOnSessionRead() {
        musicAPI.session = session(100);
        openStatsFromMain();
        StatsData initial = gui.statsData();
        assertNotNull(initial);
        assertEquals(10.0, initial.positionSeconds());

        CompletableFuture<Optional<PlaybackSession>> pending = new CompletableFuture<>();
        musicAPI.asyncSession = pending;
        controller.refreshStatsLive(fakePlayer.player(), gui);
        assertEquals(initial, gui.statsData(), "no refresh while the async session read is pending");

        musicAPI.asyncSession = null;
        pending.complete(Optional.of(session(500)));
        StatsData refreshed = gui.statsData();
        assertEquals(50.0, refreshed.positionSeconds(), "refresh lands once the session snapshot resolves");
        assertEquals(7, refreshed.stats().songsPlayed(), "accumulated statistics still preserved");
    }

    private static PlaybackSession session(double positionTicks) {
        Song song = new Song("bad-apple",
                new SongMetadata("", "Zun", "", "", 10, 4, false, 0, 0, 5),
                TempoMap.constant(10), 1000, List.of(), List.of());
        return new PlaybackSession(UUID.randomUUID(), UUID.randomUUID(), song, LoopPolicy.disabled(),
                0, PlaybackState.PLAYING, positionTicks, 0);
    }

    // ------------------------------------------------------------------
    // Test doubles
    // ------------------------------------------------------------------

    private static final class FakeStatsAPI implements StatsAPI {

        private final PlayerStats stats = new PlayerStats(1_000_000L, 7, "bad-apple", 3, "Zun",
                List.of("bad-apple"), Map.of("bad-apple", 1000L), PlayerStats.CurrentPlayback.none());

        @Override
        public PlayerStats getStats(UUID playerId) {
            return stats;
        }

        @Override
        public PlayerStats getSnapshot(UUID playerId) {
            return stats;
        }
    }

    private static final class FakePlaylistAPI implements PlaylistAPI {

        @Override
        public CompletableFuture<PlaylistResult> list() {
            return CompletableFuture.completedFuture(new PlaylistResult.Listed(List.of(
                    new PlaylistInfo("Roadtrip", 3, PlaylistRepeat.NONE, false),
                    new PlaylistInfo("Night", 1, PlaylistRepeat.NONE, false))));
        }

        @Override
        public CompletableFuture<PlaylistResult> create(String name) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> delete(String name) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> rename(String from, String to) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> addSong(String name, String songId) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> removeSong(String name, int position) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> clear(String name) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> setSongs(String name, List<String> orderedIds) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> setRepeat(String name, PlaylistRepeat repeat) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> setShuffle(String name, boolean shuffle) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public List<String> playlistNames() {
            return List.of();
        }

        @Override
        public CompletableFuture<PlaylistResult> show(String name) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> getActive(UUID playerId) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> start(UUID playerId, String name) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> stop(UUID playerId) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> pause(UUID playerId) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> resume(UUID playerId) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> next(UUID playerId) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> previous(UUID playerId) {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public void addListener(PlaylistListener listener) {
        }

        @Override
        public void removeListener(PlaylistListener listener) {
        }
    }

    private static final class FakeMusicAPI implements MusicAPI {

        PlaybackSession session;
        CompletableFuture<Optional<PlaybackSession>> asyncSession;

        @Override
        public Optional<PlaybackSession> getSession(UUID playerId) {
            return Optional.ofNullable(session);
        }

        @Override
        public CompletableFuture<Optional<PlaybackSession>> getSessionAsync(UUID playerId) {
            if (asyncSession != null) {
                return asyncSession;
            }
            return MusicAPI.super.getSessionAsync(playerId);
        }

        @Override
        public CompletableFuture<SongLoadResult> loadSong(String songName) {
            return CompletableFuture.completedFuture(new SongLoadResult.NotFound());
        }

        @Override
        public Optional<Song> getCachedSong(String songName) {
            return Optional.empty();
        }

        @Override
        public Collection<String> listSongs() {
            return List.of("bad-apple");
        }

        @Override
        public CompletableFuture<PlaybackStartResult> play(UUID playerId, String songName) {
            return CompletableFuture.completedFuture(new PlaybackStartResult.NotFound(songName));
        }

        @Override
        public CompletableFuture<PlaybackStartResult> play(UUID playerId, String songName, boolean loop) {
            return CompletableFuture.completedFuture(new PlaybackStartResult.NotFound(songName));
        }

        @Override
        public Optional<PlaybackSession> play(UUID playerId, Song song, LoopPolicy loopPolicy) {
            return Optional.empty();
        }

        @Override
        public CompletableFuture<PlaybackSession> playAsync(UUID playerId, Song song, LoopPolicy loopPolicy) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public boolean pause(UUID playerId) {
            return false;
        }

        @Override
        public boolean resume(UUID playerId) {
            return false;
        }

        @Override
        public boolean stop(UUID playerId) {
            return false;
        }

        @Override
        public CompletableFuture<Boolean> pauseAsync(UUID playerId) {
            return CompletableFuture.completedFuture(false);
        }

        @Override
        public CompletableFuture<Boolean> resumeAsync(UUID playerId) {
            return CompletableFuture.completedFuture(false);
        }

        @Override
        public CompletableFuture<Boolean> stopAsync(UUID playerId) {
            return CompletableFuture.completedFuture(false);
        }

        @Override
        public void stopAll() {
        }

        @Override
        public RepeatMode getRepeat(UUID playerId) {
            return RepeatMode.NONE;
        }

        @Override
        public RepeatMode setRepeat(UUID playerId, RepeatMode mode) {
            return mode;
        }

        @Override
        public RepeatMode cycleRepeat(UUID playerId) {
            return RepeatMode.NONE;
        }

        @Override
        public Set<UUID> getActivePlayers() {
            return Set.of();
        }

        @Override
        public int getActiveSessionCount() {
            return 0;
        }

        @Override
        public int getCachedSongCount() {
            return 0;
        }

        @Override
        public CacheStats getCacheStats() {
            return new CacheStats(0, 0, 0, 0, 0);
        }

        @Override
        public long getTotalNotesPlayed() {
            return 0;
        }

        @Override
        public void addListener(PlaybackListener listener) {
        }

        @Override
        public void removeListener(PlaybackListener listener) {
        }

        @Override
        public void reloadSongs() {
        }

        @Override
        public void shutdown() {
        }
    }

    private static final class FakeAnvil implements AnvilPrompt {

        @Override
        public void open(Player player, String title, String hint, java.util.function.Consumer<String> onSubmit,
                         Runnable onCancel) {
        }

        @Override
        public boolean isOpen(UUID playerId) {
            return false;
        }

        @Override
        public void close(UUID playerId) {
        }
    }

    private static final class FakeFavoritesAPI implements FavoritesAPI {

        @Override
        public boolean isFavorite(UUID playerId, String songId) {
            return false;
        }

        @Override
        public boolean add(UUID playerId, String songId) {
            return false;
        }

        @Override
        public boolean remove(UUID playerId, String songId) {
            return false;
        }

        @Override
        public boolean toggle(UUID playerId, String songId) {
            return false;
        }

        @Override
        public Set<String> list(UUID playerId) {
            return Set.of();
        }

        @Override
        public int count(UUID playerId) {
            return 0;
        }
    }

    private static final class FakeSettingsAPI implements SettingsAPI {

        @Override
        public PlayerSettings getSettings(UUID playerId) {
            return PlayerSettings.defaults();
        }

        @Override
        public PlayerSettings getSnapshot(UUID playerId) {
            return PlayerSettings.defaults();
        }

        @Override
        public PlayerSettings next(UUID playerId, SettingKey key) {
            return PlayerSettings.defaults();
        }

        @Override
        public PlayerSettings previous(UUID playerId, SettingKey key) {
            return PlayerSettings.defaults();
        }
    }
}
