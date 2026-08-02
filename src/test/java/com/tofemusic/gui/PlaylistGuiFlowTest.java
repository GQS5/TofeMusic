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
import com.tofemusic.model.Playlist;
import com.tofemusic.model.PlaylistEntry;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaylistSnapshot;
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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless controller-flow tests for the playlist GUI: the create wizard
 * (anvil name -> empty editor -> confirm -> one setSongs call), the rename
 * flow, editor cancel making no API call, and delete/clear confirmations.
 * Completed futures run synchronously, so a {@code handle} call fully renders
 * before the assertion, exactly like the real single-owner flow but on the
 * calling thread.
 */
class PlaylistGuiFlowTest {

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
    private final RecordingPlaylistAPI playlistAPI = new RecordingPlaylistAPI();
    private final FakeMusicAPI musicAPI = new FakeMusicAPI();
    private final FakeAnvil anvil = new FakeAnvil();
    private final FakeFavoritesAPI favoritesAPI = new FakeFavoritesAPI();
    private final StatsAPI statsAPI = new StatsAPI() {
        @Override
        public PlayerStats getStats(UUID playerId) {
            return PlayerStats.empty();
        }

        @Override
        public PlayerStats getSnapshot(UUID playerId) {
            return PlayerStats.empty();
        }
    };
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
                playlistAPI, DIRECT, anvil, favoritesAPI, statsAPI, new FakeSettingsAPI());
    }

    private void openBrowser() {
        gui.stack().push("main");
        controller.handle(fakePlayer.player(), gui, new MenuAction.OpenPlaylists());
    }

    private void openPlaylistView(String name) {
        openBrowser();
        controller.handle(fakePlayer.player(), gui, new MenuAction.OpenPlaylist(name));
    }

    @Test
    void createWizardSubmitsNameThenEditsThenConfirmsWithOneSetSongsCall() {
        openBrowser();
        assertEquals("playlists", gui.view());
        assertTrue(playlistAPI.infos().isEmpty(), "no playlists -> browser empty state");

        controller.handle(fakePlayer.player(), gui, new MenuAction.CreatePlaylist());
        assertEquals("create-playlist", gui.view());

        controller.handle(fakePlayer.player(), gui, new MenuAction.CreatePlaylist());
        assertTrue(anvil.openCount >= 1, "create screen primary opens the name prompt");
        assertTrue(anvil.titles().get(0).contains("Create"), "name prompt is the create title");

        anvil.submit("Roadtrip");
        assertTrue(playlistAPI.calls.contains("create:Roadtrip"));
        assertEquals("playlist-editor", gui.view());
        assertTrue(gui.editorCreateMode(), "editor is in create mode");
        assertTrue(gui.playlistSelection().isEmpty(), "create editor starts empty");

        controller.handle(fakePlayer.player(), gui, new MenuAction.SelectSongForPlaylist("song-1"));
        controller.handle(fakePlayer.player(), gui, new MenuAction.SelectSongForPlaylist("song-0"));
        controller.handle(fakePlayer.player(), gui, new MenuAction.SelectSongForPlaylist("song-1"));
        assertEquals(List.of("song-0"), gui.playlistSelection(),
                "toggle preserves selection order and removes on second click");

        controller.handle(fakePlayer.player(), gui, new MenuAction.Confirm());
        assertEquals("confirm", gui.view(), "editor confirm opens the save dialog");
        PlayerGui.PendingConfirm pending = gui.pendingConfirm();
        assertNotNull(pending);
        assertEquals(PlayerGui.ConfirmKind.SAVE_PLAYLIST, pending.kind());
        assertEquals("Roadtrip", pending.playlistName());
        assertEquals(1, pending.songCount());
        assertTrue(pending.createMode(), "save dialog reports create mode");

        controller.handle(fakePlayer.player(), gui, new MenuAction.Confirm());
        assertEquals(List.of("setSongs:Roadtrip:[song-0]"), playlistAPI.callsOf("setSongs"),
                "final confirm calls setSongs exactly once with the ordered selection");
        assertEquals("playlist", gui.view(), "after save the playlist view opens");
        assertEquals("Roadtrip", gui.playlistName());
    }

    @Test
    void createWizardRejectsBlankAndLimitNames() {
        openBrowser();
        controller.handle(fakePlayer.player(), gui, new MenuAction.CreatePlaylist());
        controller.handle(fakePlayer.player(), gui, new MenuAction.CreatePlaylist());
        anvil.submit("   ");
        assertTrue(playlistAPI.callsOf("create").isEmpty(), "blank name never reaches create()");
        assertTrue(anvil.openCount >= 2, "blank name returns to the prompt");
        assertTrue(fakePlayer.sentMessages().stream().anyMatch(m -> m.contains("empty")),
                "blank name shows the name-blank message");

        playlistAPI.limitHit = true;
        anvil.submit("Sixth");
        assertTrue(playlistAPI.calls.contains("create:Sixth"));
        assertTrue(fakePlayer.sentMessages().stream().anyMatch(m -> m.contains("maximum")),
                "limit hit shows the limit-reached message");
        assertEquals("playlists", gui.view(), "limit failure returns to the browser");
    }

    @Test
    void createWizardCancelFromEditorMakesNoApiCall() {
        openBrowser();
        controller.handle(fakePlayer.player(), gui, new MenuAction.CreatePlaylist());
        controller.handle(fakePlayer.player(), gui, new MenuAction.CreatePlaylist());
        anvil.submit("Roadtrip");
        assertEquals("playlist-editor", gui.view());

        controller.handle(fakePlayer.player(), gui, new MenuAction.SelectSongForPlaylist("song-0"));
        controller.handle(fakePlayer.player(), gui, new MenuAction.Cancel());
        assertEquals("create-playlist", gui.view(), "cancel from the editor returns to the wizard screen");
        assertTrue(playlistAPI.callsOf("setSongs").isEmpty(), "cancel never commits");
        assertTrue(playlistAPI.callsOf("delete").isEmpty(), "cancel never cleans up");
    }

    @Test
    void editPlaylistPrewritesSelectionFromCurrentSongs() {
        playlistAPI.playlists.put("Roadtrip", new ArrayList<>(List.of("song-0", "song-2")));
        openPlaylistView("Roadtrip");
        controller.handle(fakePlayer.player(), gui, new MenuAction.EditPlaylist("Roadtrip"));

        assertEquals("playlist-editor", gui.view());
        assertFalse(gui.editorCreateMode(), "editing an existing playlist is not create mode");
        assertEquals(List.of("song-0", "song-2"), gui.playlistSelection(),
                "existing playlist songs come preselected");
    }

    @Test
    void editorConfirmOverwritesWithOneSetSongsCall() {
        playlistAPI.playlists.put("Roadtrip", new ArrayList<>(List.of("song-0", "song-2")));
        openPlaylistView("Roadtrip");
        controller.handle(fakePlayer.player(), gui, new MenuAction.EditPlaylist("Roadtrip"));
        controller.handle(fakePlayer.player(), gui, new MenuAction.SelectSongForPlaylist("song-0"));
        controller.handle(fakePlayer.player(), gui, new MenuAction.SelectSongForPlaylist("song-1"));
        controller.handle(fakePlayer.player(), gui, new MenuAction.Confirm());
        assertEquals(PlayerGui.ConfirmKind.SAVE_PLAYLIST, gui.pendingConfirm().kind());
        assertFalse(gui.pendingConfirm().createMode(), "overwrite dialog is not create mode");

        controller.handle(fakePlayer.player(), gui, new MenuAction.Confirm());
        assertEquals(List.of("setSongs:Roadtrip:[song-2, song-1]"), playlistAPI.callsOf("setSongs"),
                "the overwritten selection is committed in one atomic call");
        assertEquals("playlist", gui.view());
    }

    @Test
    void deletePlaylistRequiresConfirmAndThenDeletesOnce() {
        playlistAPI.playlists.put("Roadtrip", new ArrayList<>(List.of("song-0")));
        openPlaylistView("Roadtrip");
        controller.handle(fakePlayer.player(), gui, new MenuAction.DeletePlaylist("Roadtrip"));

        assertEquals("confirm", gui.view(), "delete opens the confirm dialog first");
        assertEquals(PlayerGui.ConfirmKind.DELETE_PLAYLIST, gui.pendingConfirm().kind());
        assertTrue(playlistAPI.callsOf("delete").isEmpty(), "no delete before confirmation");

        controller.handle(fakePlayer.player(), gui, new MenuAction.Confirm());
        assertEquals(List.of("delete:Roadtrip"), playlistAPI.callsOf("delete"), "confirm deletes once");
        assertEquals("playlists", gui.view(), "after delete the browser reopens");
    }

    @Test
    void deleteConfirmCancelMakesNoApiCall() {
        playlistAPI.playlists.put("Roadtrip", new ArrayList<>(List.of("song-0")));
        openPlaylistView("Roadtrip");
        controller.handle(fakePlayer.player(), gui, new MenuAction.DeletePlaylist("Roadtrip"));
        assertEquals("confirm", gui.view());

        controller.handle(fakePlayer.player(), gui, new MenuAction.Cancel());
        assertEquals("playlist", gui.view(), "cancel returns to the playlist view");
        assertTrue(playlistAPI.callsOf("delete").isEmpty(), "cancel never deletes");
    }

    @Test
    void clearPlaylistRequiresConfirmAndClearsOnce() {
        playlistAPI.playlists.put("Roadtrip", new ArrayList<>(List.of("song-0")));
        openPlaylistView("Roadtrip");
        controller.handle(fakePlayer.player(), gui, new MenuAction.EditPlaylist("Roadtrip"));
        controller.handle(fakePlayer.player(), gui, new MenuAction.ClearPlaylist("Roadtrip"));
        assertEquals("confirm", gui.view());
        assertEquals(PlayerGui.ConfirmKind.CLEAR_PLAYLIST, gui.pendingConfirm().kind());

        controller.handle(fakePlayer.player(), gui, new MenuAction.Confirm());
        assertEquals(List.of("clear:Roadtrip"), playlistAPI.callsOf("clear"), "confirm clears once");
        assertEquals("playlist", gui.view(), "after clear the playlist view reopens");
    }

    @Test
    void renameFlowSubmitsNewNameAndSwitchesContext() {
        playlistAPI.playlists.put("Roadtrip", new ArrayList<>(List.of("song-0")));
        openPlaylistView("Roadtrip");
        controller.handle(fakePlayer.player(), gui, new MenuAction.RenamePlaylist("Roadtrip"));

        assertTrue(anvil.openCount >= 1, "rename opens the anvil prompt");
        assertTrue(anvil.titles().get(anvil.openCount - 1).contains("Rename"), "rename prompt title");

        anvil.submit("Holiday");
        assertTrue(playlistAPI.calls.contains("rename:Roadtrip:Holiday"));
        assertEquals("Holiday", gui.playlistName(), "context follows the new name");
        assertEquals("playlist", gui.view());
    }

    @Test
    void renameInvalidNameReturnsToPrompt() {
        playlistAPI.playlists.put("Roadtrip", new ArrayList<>(List.of("song-0")));
        playlistAPI.renameResult = "invalid";
        openPlaylistView("Roadtrip");
        controller.handle(fakePlayer.player(), gui, new MenuAction.RenamePlaylist("Roadtrip"));
        anvil.submit("Roadtrip!!");
        assertTrue(anvil.openCount >= 2, "invalid name returns to the rename prompt");
        assertTrue(fakePlayer.sentMessages().stream().anyMatch(m -> m.contains("exists")),
                "duplicate name shows the exists message");
    }

    @Test
    void playStopPrimaryTogglesPlaylistSession() {
        playlistAPI.playlists.put("Roadtrip", new ArrayList<>(List.of("song-0")));
        openPlaylistView("Roadtrip");
        controller.handle(fakePlayer.player(), gui, new MenuAction.PlayPlaylist("Roadtrip"));
        assertTrue(playlistAPI.calls.contains("start:Roadtrip"), "Play starts the playlist");

        playlistAPI.activePlaylist = "Roadtrip";
        playlistAPI.activeState = PlaybackState.PLAYING;
        controller.handle(fakePlayer.player(), gui, new MenuAction.StopPlaylist());
        assertTrue(playlistAPI.calls.contains("stop"), "Stop stops the active session");
    }

    @Test
    void playlistRepeatAndShuffleRouteToThePlaylist() {
        playlistAPI.playlists.put("Roadtrip", new ArrayList<>(List.of("song-0")));
        openPlaylistView("Roadtrip");

        controller.handle(fakePlayer.player(), gui, new MenuAction.Repeat());
        assertTrue(playlistAPI.calls.contains("repeat:Roadtrip:ONE"),
                "Repeat in the playlist view cycles the playlist's mode");

        controller.handle(fakePlayer.player(), gui, new MenuAction.Shuffle());
        assertTrue(playlistAPI.calls.contains("shuffle:Roadtrip:true"),
                "Shuffle in the playlist view toggles the playlist's shuffle flag");
    }

    // ------------------------------------------------------------------
    // Test doubles
    // ------------------------------------------------------------------

    /** A recording, in-memory PlaylistAPI whose futures complete synchronously. */
    private static final class RecordingPlaylistAPI implements PlaylistAPI {

        final Map<String, List<String>> playlists = new HashMap<>();
        final List<String> calls = new ArrayList<>();
        boolean limitHit;
        String renameResult;
        String activePlaylist;
        PlaybackState activeState = PlaybackState.STOPPED;
        String activeSong;

        List<String> callsOf(String prefix) {
            List<String> out = new ArrayList<>();
            for (String call : calls) {
                if (call.startsWith(prefix + ":")) {
                    out.add(call);
                }
            }
            return out;
        }

        List<PlaylistInfo> infos() {
            List<PlaylistInfo> out = new ArrayList<>();
            for (Map.Entry<String, List<String>> entry : playlists.entrySet()) {
                out.add(new PlaylistInfo(entry.getKey(), entry.getValue().size(), PlaylistRepeat.NONE, false));
            }
            return out;
        }

        private Playlist playlist(String name) {
            List<String> songs = playlists.getOrDefault(name, List.of());
            List<PlaylistEntry> entries = new ArrayList<>();
            for (String song : songs) {
                entries.add(PlaylistEntry.of(song));
            }
            return new Playlist(name, entries, PlaylistRepeat.NONE, false);
        }

        private PlaylistSnapshot snapshot(String name) {
            return new PlaylistSnapshot(UUID.randomUUID(), name, -1,
                    playlists.getOrDefault(name, List.of()), activeSong,
                    PlaylistRepeat.NONE, false, activePlaylist != null && activePlaylist.equals(name)
                    ? activeState : PlaybackState.STOPPED, 0.0);
        }

        @Override
        public CompletableFuture<PlaylistResult> create(String name) {
            calls.add("create:" + name);
            if (limitHit) {
                return completed(new PlaylistResult.LimitReached(5));
            }
            if (playlists.containsKey(name.toLowerCase())) {
                return completed(new PlaylistResult.InvalidName("playlist.errors.exists"));
            }
            playlists.put(name, new ArrayList<>());
            return completed(new PlaylistResult.Created(playlist(name)));
        }

        @Override
        public CompletableFuture<PlaylistResult> delete(String name) {
            calls.add("delete:" + name);
            playlists.remove(name);
            return completed(new PlaylistResult.Deleted(playlist(name)));
        }

        @Override
        public CompletableFuture<PlaylistResult> rename(String from, String to) {
            calls.add("rename:" + from + ":" + to);
            if ("invalid".equals(renameResult)) {
                return completed(new PlaylistResult.InvalidName("playlist.errors.exists"));
            }
            if ("notfound".equals(renameResult) || !playlists.containsKey(from)) {
                return completed(new PlaylistResult.NotFound(from));
            }
            playlists.remove(from);
            playlists.put(to, new ArrayList<>());
            return completed(new PlaylistResult.Renamed(playlist(to)));
        }

        @Override
        public CompletableFuture<PlaylistResult> addSong(String name, String songId) {
            calls.add("add:" + name + ":" + songId);
            return completed(new PlaylistResult.Updated(playlist(name)));
        }

        @Override
        public CompletableFuture<PlaylistResult> removeSong(String name, int position) {
            calls.add("remove:" + name + ":" + position);
            return completed(new PlaylistResult.Updated(playlist(name)));
        }

        @Override
        public CompletableFuture<PlaylistResult> clear(String name) {
            calls.add("clear:" + name);
            playlists.put(name, new ArrayList<>());
            return completed(new PlaylistResult.Cleared(playlist(name)));
        }

        @Override
        public CompletableFuture<PlaylistResult> setSongs(String name, List<String> orderedIds) {
            calls.add("setSongs:" + name + ":" + orderedIds);
            if (!playlists.containsKey(name)) {
                return completed(new PlaylistResult.NotFound(name));
            }
            playlists.put(name, new ArrayList<>(orderedIds));
            return completed(new PlaylistResult.Updated(playlist(name)));
        }

        @Override
        public CompletableFuture<PlaylistResult> setRepeat(String name, PlaylistRepeat repeat) {
            calls.add("repeat:" + name + ":" + repeat.name());
            return completed(new PlaylistResult.Updated(playlist(name)));
        }

        @Override
        public CompletableFuture<PlaylistResult> setShuffle(String name, boolean shuffle) {
            calls.add("shuffle:" + name + ":" + shuffle);
            return completed(new PlaylistResult.Updated(playlist(name)));
        }

        @Override
        public CompletableFuture<PlaylistResult> list() {
            return completed(new PlaylistResult.Listed(infos()));
        }

        @Override
        public List<String> playlistNames() {
            return new ArrayList<>(playlists.keySet());
        }

        @Override
        public CompletableFuture<PlaylistResult> show(String name) {
            if (!playlists.containsKey(name)) {
                return completed(new PlaylistResult.NotFound(name));
            }
            return completed(new PlaylistResult.Shown(snapshot(name)));
        }

        @Override
        public CompletableFuture<PlaylistResult> getActive(UUID playerId) {
            if (activePlaylist != null) {
                return completed(new PlaylistResult.Active(snapshot(activePlaylist)));
            }
            return completed(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> start(UUID playerId, String name) {
            calls.add("start:" + name);
            return completed(new PlaylistResult.Started(snapshot(name)));
        }

        @Override
        public CompletableFuture<PlaylistResult> stop(UUID playerId) {
            calls.add("stop");
            return completed(new PlaylistResult.Stopped(snapshot(activePlaylist == null ? "" : activePlaylist)));
        }

        @Override
        public CompletableFuture<PlaylistResult> pause(UUID playerId) {
            calls.add("pause");
            return completed(new PlaylistResult.Paused(snapshot(activePlaylist == null ? "" : activePlaylist)));
        }

        @Override
        public CompletableFuture<PlaylistResult> resume(UUID playerId) {
            calls.add("resume");
            return completed(new PlaylistResult.Resumed(snapshot(activePlaylist == null ? "" : activePlaylist)));
        }

        @Override
        public CompletableFuture<PlaylistResult> next(UUID playerId) {
            return completed(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> previous(UUID playerId) {
            return completed(new PlaylistResult.NoActive());
        }

        @Override
        public void addListener(PlaylistListener listener) {
        }

        @Override
        public void removeListener(PlaylistListener listener) {
        }

        private static CompletableFuture<PlaylistResult> completed(PlaylistResult result) {
            return CompletableFuture.completedFuture(result);
        }
    }

    /** A MusicAPI fake: a fixed library, no sessions, never touching the engine. */
    private static final class FakeMusicAPI implements MusicAPI {

        private static final List<String> LIBRARY = List.of("song-0", "song-1", "song-2");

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
            return LIBRARY;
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
        public Optional<PlaybackSession> getSession(UUID playerId) {
            return Optional.empty();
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

        final List<String> titles = new ArrayList<>();
        final List<String> hints = new ArrayList<>();
        int openCount;
        private Consumer<String> submit;
        private Runnable cancel;

        List<String> titles() {
            return titles;
        }

        void submit(String text) {
            submit.accept(text);
        }

        @Override
        public void open(Player player, String title, String hint, Consumer<String> onSubmit, Runnable onCancel) {
            openCount++;
            titles.add(title);
            hints.add(hint);
            submit = onSubmit;
            cancel = onCancel;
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
