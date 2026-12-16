package com.tofemusic.gui;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.render.IconFactory;
import com.tofemusic.gui.render.InventoryRenderer;
import com.tofemusic.gui.view.MainMenuView;
import com.tofemusic.gui.view.MenuView;
import com.tofemusic.gui.view.NowPlayingView;
import com.tofemusic.gui.view.SettingsCategory;
import com.tofemusic.gui.view.SettingsCategoryView;
import com.tofemusic.gui.view.SettingsView;
import com.tofemusic.gui.view.SongsView;
import com.tofemusic.gui.view.StatsView;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaylistSnapshot;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.settings.SettingKey;
import com.tofemusic.stats.PlayerStats;
import com.tofemusic.test.FakePlayer;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Controller-level flows over the headless harness: navigation, favorites,
 * playback, repeat, settings, live statistics, the now-playing queue and stale
 * async render protection.
 */
class GuiFlowTest {

    private final FakePlayer fakePlayer = FakePlayer.of();
    private final GuiTestSupport.FakeMusicAPI musicAPI = new GuiTestSupport.FakeMusicAPI();
    private final GuiTestSupport.FakePlaylistAPI playlistAPI = new GuiTestSupport.FakePlaylistAPI();
    private final GuiTestSupport.FakeFavoritesAPI favoritesAPI = new GuiTestSupport.FakeFavoritesAPI();
    private final GuiTestSupport.FakeStatsAPI statsAPI = new GuiTestSupport.FakeStatsAPI();
    private final GuiTestSupport.FakeSettingsAPI settingsAPI = new GuiTestSupport.FakeSettingsAPI();
    private final PlayerGui gui = new PlayerGui(fakePlayer.player());
    private final GuiController controller = newController();

    private GuiController newController() {
        Map<String, MenuView> views = new LinkedHashMap<>();
        views.put("main", new MainMenuView());
        views.put("songs", new SongsView());
        views.put("settings", new SettingsView());
        views.put("settings-category", new SettingsCategoryView());
        views.put("stats", new StatsView());
        views.put("now-playing", new NowPlayingView());
        return new GuiController(views, new InventoryRenderer(new IconFactory()),
                GuiTestSupport.MESSAGES, GuiTestSupport.SETTINGS, musicAPI, playlistAPI,
                GuiTestSupport.DIRECT, favoritesAPI, statsAPI, settingsAPI);
    }

    private MenuPage seed(String viewId) {
        MenuPage page = GuiTestSupport.pageFor(viewId);
        gui.setView(viewId);
        gui.setPage(page.page());
        gui.stack().push(viewId);
        gui.setCurrentPage(page);
        return page;
    }

    private void click(MenuAction action) {
        controller.handle(fakePlayer.player(), gui, action);
    }

    @Test
    void favoritesCardOpensTheSongsFavoritesMode() {
        seed("main");
        click(new MenuAction.OpenFavorites());

        assertEquals("songs", gui.view());
        assertTrue(gui.favoritesOnly());
        assertEquals("songs", gui.stack().peek());
    }

    @Test
    void backReturnsToTheParentAndResetsTheFavoritesMode() {
        seed("main");
        click(new MenuAction.OpenFavorites());
        click(new MenuAction.Back());

        assertEquals("main", gui.view());
        assertFalse(gui.favoritesOnly(), "leaving the songs screen clears the favorites filter");
    }

    @Test
    void backAtTheRootClosesTheInventory() {
        seed("main");
        click(new MenuAction.Back());
        assertTrue(fakePlayer.closed());
    }

    @Test
    void playingASongForwardsTheRepeatStateAsTheLoopFlag() {
        seed("songs");
        musicAPI.repeat = RepeatMode.ONE;
        click(new MenuAction.PlaySong("song-0"));

        assertEquals("song-0", musicAPI.playedSong);
        assertTrue(musicAPI.playedLoop, "repeat on means the played song loops");
        assertFalse(fakePlayer.sentMessages().isEmpty(), "the player gets feedback");
    }

    @Test
    void playingASongWithoutRepeatDoesNotLoop() {
        seed("songs");
        musicAPI.repeat = RepeatMode.NONE;
        click(new MenuAction.PlaySong("song-1"));

        assertEquals("song-1", musicAPI.playedSong);
        assertFalse(musicAPI.playedLoop);
    }

    @Test
    void repeatActionIsASingleOnOffToggle() {
        seed("main");
        assertEquals(RepeatMode.NONE, musicAPI.repeat);

        click(new MenuAction.Repeat());
        assertEquals(RepeatMode.ONE, musicAPI.repeat, "off -> on");

        click(new MenuAction.Repeat());
        assertEquals(RepeatMode.NONE, musicAPI.repeat, "on -> off");
    }

    @Test
    void repeatActionTreatsTheLegacyAllModeAsOn() {
        seed("main");
        musicAPI.repeat = RepeatMode.ALL;
        click(new MenuAction.Repeat());
        assertEquals(RepeatMode.NONE, musicAPI.repeat);
    }

    @Test
    void nextAndPreviousTrackReachThePlaylistBackend() {
        seed("main");
        click(new MenuAction.NextTrack());
        click(new MenuAction.PreviousTrack());
        assertEquals(1, playlistAPI.nextCalls);
        assertEquals(1, playlistAPI.previousCalls);
    }

    @Test
    void settingsCategoryOpensAndChangesAValue() {
        seed("settings");
        click(new MenuAction.OpenSettingsCategory("appearance"));

        assertEquals("settings-category", gui.view());
        assertEquals(SettingsCategory.APPEARANCE, gui.settingsCategory());

        click(new MenuAction.NextSetting(SettingKey.ACTION_BAR.name()));
        assertEquals(SettingKey.ACTION_BAR, settingsAPI.lastKey);
        assertTrue(settingsAPI.lastForward);
    }

    @Test
    void statisticsScreenRendersAccumulatedAndLiveData() {
        seed("stats");
        statsAPI.stats = new PlayerStats(3_600_000, 12, "bad-apple", 4, "Zun",
                List.of("a"), Map.of(), PlayerStats.CurrentPlayback.none());
        UUID id = fakePlayer.id();
        musicAPI.put(id, GuiTestSupport.session(id, "bad-apple", 50, PlaybackState.PLAYING));

        click(new MenuAction.Refresh());

        MenuPage page = gui.currentPage();
        assertEquals("stats", page.id());
        String all = page.slots().toString();
        assertTrue(all.contains("12"), "accumulated play count is rendered: " + all);
        assertTrue(all.contains("bad-apple"), "live song is rendered: " + all);
    }

    @Test
    void nowPlayingScreenShowsTheActivePlaylistQueue() {
        seed("now-playing");
        UUID id = fakePlayer.id();
        PlaylistSnapshot snapshot = GuiTestSupport.snapshot(id, "bad-apple", PlaybackState.PLAYING,
                PlaylistRepeat.ALL, true);
        playlistAPI.setActive(snapshot);
        musicAPI.put(id, GuiTestSupport.session(id, "bad-apple", 50, PlaybackState.PLAYING));

        click(new MenuAction.Refresh());

        MenuPage page = gui.currentPage();
        assertEquals("now-playing", page.id());
        String all = page.slots().toString();
        assertTrue(all.contains("Roadtrip"), "queue names the playlist: " + all);
        assertTrue(all.contains("1. bad-apple"), "queue lists entries in order: " + all);
    }

    @Test
    void aStaleAsyncRenderIsIgnored() {
        seed("songs");
        CompletableFuture<Optional<com.tofemusic.model.PlaybackSession>> pending = new CompletableFuture<>();
        musicAPI.asyncSession = pending;

        click(new MenuAction.Refresh());
        MenuPage loading = gui.currentPage();
        assertEquals("loading", pageStateOf(loading));

        long staleToken = gui.renderToken();
        gui.invalidateRender();
        pending.complete(Optional.empty());

        assertFalse(gui.matchesToken(staleToken), "the stale render must not apply");
        assertSame(loading, gui.currentPage(), "the stale future never wrote a page");
    }

    private static String pageStateOf(MenuPage page) {
        return page.state().name().toLowerCase(java.util.Locale.ROOT);
    }

    @Test
    void rightClickRemapsASongRowToFavorites() {
        assertEquals(new MenuAction.ToggleFavorite("song-0"),
                GuiManager.remapForRightClick(new MenuAction.PlaySong("song-0")));
    }

    @Test
    void rightClickRemapsASettingRowToPrevious() {
        assertEquals(new MenuAction.PreviousSetting("VOLUME"),
                GuiManager.remapForRightClick(new MenuAction.NextSetting("VOLUME")));
    }

    @Test
    void rightClickLeavesOtherActionsAlone() {
        MenuAction open = new MenuAction.Open("now-playing");
        assertSame(open, GuiManager.remapForRightClick(open));
        assertNull(GuiManager.remapForRightClick(null));
    }

    @Test
    void nowPlayingIsReachableFromEveryScreen() {
        seed("settings");
        click(new MenuAction.Open("now-playing"));
        assertEquals("now-playing", gui.view(), "the central bar button is universal");
    }

    @Test
    void songMetadataLoadsForTheVisiblePageOnly() {
        musicAPI.songs = List.of("song-0", "song-1", "song-2");
        musicAPI.library = Map.of("song-0", GuiTestSupport.song("song-0"),
                "song-1", GuiTestSupport.song("song-1"));
        seed("songs");

        click(new MenuAction.Refresh());

        MenuPage page = gui.currentPage();
        String all = page.slots().toString();
        assertTrue(all.contains("Zun"), "cached metadata is rendered: " + all);
    }

    @Test
    void openActionPushesTheTargetView() {
        seed("main");
        click(new MenuAction.Open("settings"));
        assertEquals("settings", gui.view());
        assertEquals("settings", gui.stack().peek());
    }
}
