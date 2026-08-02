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
import com.tofemusic.messages.Messages;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Render-token safety: the async provisioning callbacks (playlist show /
 * active session) must not touch the rendered page once the render token has
 * moved on, so a stale response can never overwrite a newer menu.
 */
class RenderTokenSafetyTest {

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
    private final DeferredPlaylistAPI playlistAPI = new DeferredPlaylistAPI();
    private final MusicAPI musicAPI = new NoSessionMusicAPI();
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
        InventoryRenderer renderer = new InventoryRenderer(new IconFactory());
        return new GuiController(views, renderer, new ItemActionMap(), MESSAGES, SETTINGS, musicAPI,
                playlistAPI, DIRECT, anvil, new FakeFavoritesAPI(), new FakeStatsAPI(), new FakeSettingsAPI());
    }

    private void openPlaylistView() {
        gui.stack().push("main");
        gui.stack().push("playlists");
        controller.handle(fakePlayer.player(), gui, new MenuAction.OpenPlaylist("Roadtrip"));
        assertEquals("playlist", gui.view(), "playlist view opens with a loading page");
    }

    @Test
    void staleTokenBlocksTheAsyncCompletionFromRendering() {
        openPlaylistView();
        assertEquals(com.tofemusic.gui.menu.PageState.LOADING, gui.currentPage().state());

        playlistAPI.completeShow(new PlaylistResult.Shown(playlistSnapshot()));
        assertTrue(!playlistAPI.activeFuture().isDone(), "active lookup starts on completion of show");

        gui.invalidateRender();

        playlistAPI.completeActive(new PlaylistResult.NoActive());
        assertEquals(com.tofemusic.gui.menu.PageState.LOADING, gui.currentPage().state(),
                "a stale render token must leave the current page untouched");
    }

    @Test
    void freshTokenRendersThePlaylistContentWhenBothFuturesComplete() {
        openPlaylistView();

        playlistAPI.completeShow(new PlaylistResult.Shown(playlistSnapshot()));
        playlistAPI.completeActive(new PlaylistResult.NoActive());

        assertNotEquals(com.tofemusic.gui.menu.PageState.LOADING, gui.currentPage().state(),
                "with a live token the provisioning completion replaces the loading page");
        assertEquals("playlist", gui.currentPage().id());
    }

    @Test
    void staleTokenBlocksThePlaylistBrowserCompletion() {
        gui.stack().push("main");
        controller.handle(fakePlayer.player(), gui, new MenuAction.OpenPlaylists());
        assertEquals(com.tofemusic.gui.menu.PageState.LOADING, gui.currentPage().state());

        playlistAPI.completeList(new PlaylistResult.Listed(List.of(
                new PlaylistInfo("Roadtrip", 3, PlaylistRepeat.NONE, false))));
        assertTrue(!playlistAPI.activeFuture().isDone());

        gui.invalidateRender();

        playlistAPI.completeActive(new PlaylistResult.NoActive());
        assertEquals(com.tofemusic.gui.menu.PageState.LOADING, gui.currentPage().state(),
                "stale browser completion must not overwrite the page");
    }

    private com.tofemusic.model.PlaylistSnapshot playlistSnapshot() {
        return new com.tofemusic.model.PlaylistSnapshot(UUID.randomUUID(), "Roadtrip", -1, List.of(), null,
                PlaylistRepeat.NONE, false, PlaybackState.STOPPED, 0.0);
    }

    private static final class DeferredPlaylistAPI implements PlaylistAPI {

        private CompletableFuture<PlaylistResult> show;
        private CompletableFuture<PlaylistResult> active;
        private CompletableFuture<PlaylistResult> list;

        void completeShow(PlaylistResult result) {
            show.complete(result);
        }

        void completeActive(PlaylistResult result) {
            active.complete(result);
        }

        void completeList(PlaylistResult result) {
            list.complete(result);
        }

        CompletableFuture<PlaylistResult> activeFuture() {
            return active;
        }

        @Override
        public CompletableFuture<PlaylistResult> list() {
            list = new CompletableFuture<>();
            return list;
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
            show = new CompletableFuture<>();
            return show;
        }

        @Override
        public CompletableFuture<PlaylistResult> getActive(UUID playerId) {
            active = new CompletableFuture<>();
            return active;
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

    private static final class NoSessionMusicAPI implements MusicAPI {

        @Override
        public Optional<PlaybackSession> getSession(UUID playerId) {
            return Optional.empty();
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
            return List.of();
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

    private static final class FakeStatsAPI implements StatsAPI {

        @Override
        public PlayerStats getStats(UUID playerId) {
            return PlayerStats.empty();
        }

        @Override
        public PlayerStats getSnapshot(UUID playerId) {
            return PlayerStats.empty();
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
