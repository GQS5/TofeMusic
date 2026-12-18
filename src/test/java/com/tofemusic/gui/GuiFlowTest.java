package com.tofemusic.gui;

import com.tofemusic.api.SongLoadResult;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.view.SettingsCategory;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.settings.SettingKey;
import com.tofemusic.stats.PlayerStats;
import com.tofemusic.test.FakePlayer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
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
 *
 * <p>Phase 7: every playback action goes through the Individual service
 * (never the MusicAPI play path or the playlist backend), so the playback
 * flows assert the service calls.</p>
 */
class GuiFlowTest {

    private final FakePlayer fakePlayer = FakePlayer.of();
    private final GuiTestSupport.FakeMusicAPI musicAPI = new GuiTestSupport.FakeMusicAPI();
    private final GuiTestSupport.FakeFavoritesAPI favoritesAPI = new GuiTestSupport.FakeFavoritesAPI();
    private final GuiTestSupport.FakeStatsAPI statsAPI = new GuiTestSupport.FakeStatsAPI();
    private final GuiTestSupport.FakeSettingsAPI settingsAPI = new GuiTestSupport.FakeSettingsAPI();
    private final Phase7Fakes.FakeIndividual individual = new Phase7Fakes.FakeIndividual();
    private final PlayerGui gui = new PlayerGui(fakePlayer.player());
    private final PlayerGuiController controller = Phase7Fakes.playerController(
            Phase7Fakes.services(individual, null, null, null), musicAPI, favoritesAPI, statsAPI, settingsAPI,
            GuiTestSupport.DIRECT);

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
    void playingASongGoesThroughTheIndividualService() {
        seed("songs");
        click(new MenuAction.PlaySong("song-0"));

        assertEquals(List.of("play:song-0"), individual.calls);
        assertFalse(fakePlayer.sentMessages().isEmpty(), "the player gets feedback");
        assertNull(musicAPI.playedSong, "the GUI never plays through the MusicAPI directly");
    }

    @Test
    void shiftClickQueuesASongThroughTheIndividualService() {
        seed("songs");
        click(new MenuAction.EnqueueSong("song-1"));

        assertEquals(List.of("enqueue:song-1"), individual.calls);
        assertTrue(fakePlayer.sentMessages().get(0).contains("song-1"), fakePlayer.sentMessages().toString());
    }

    @Test
    void repeatActionIsASingleOnOffToggle() {
        seed("main");
        assertEquals(RepeatMode.NONE, individual.repeat);

        click(new MenuAction.Repeat());
        assertEquals(RepeatMode.ONE, individual.repeat, "off -> on");

        click(new MenuAction.Repeat());
        assertEquals(RepeatMode.NONE, individual.repeat, "on -> off");
    }

    @Test
    void repeatActionTreatsTheLegacyAllModeAsOn() {
        seed("main");
        individual.repeat = RepeatMode.ALL;
        click(new MenuAction.Repeat());
        assertEquals(RepeatMode.NONE, individual.repeat);
    }

    @Test
    void nextAndPreviousTrackReachTheIndividualService() {
        seed("main");
        click(new MenuAction.NextTrack());
        click(new MenuAction.PreviousTrack());
        assertEquals(List.of("next", "previous"), individual.calls);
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
        individual.playing("bad-apple", PlaybackState.PLAYING, 5, 100, List.of(), 0);

        click(new MenuAction.Refresh());

        MenuPage page = gui.currentPage();
        assertEquals("stats", page.id());
        String all = page.slots().toString();
        assertTrue(all.contains("12"), "accumulated play count is rendered: " + all);
        assertTrue(all.contains("bad-apple"), "live song is rendered: " + all);
    }

    @Test
    void nowPlayingScreenShowsTheIndividualQueue() {
        seed("now-playing");
        individual.playing("bad-apple", PlaybackState.PLAYING, 5, 100, List.of("second", "third"), 1);

        click(new MenuAction.Refresh());

        MenuPage page = gui.currentPage();
        assertEquals("now-playing", page.id());
        String all = page.slots().toString();
        assertTrue(all.contains("bad-apple"), "hero names the current song: " + all);
        assertTrue(all.contains("1. second"), "queue lists entries in order: " + all);
        assertTrue(all.contains("2. third"), "queue lists entries in order: " + all);
    }

    @Test
    void aStaleAsyncRenderIsIgnored() {
        musicAPI.songs = List.of("song-0", "song-1");
        CompletableFuture<SongLoadResult> pending = new CompletableFuture<>();
        musicAPI.pendingLoad = pending;
        seed("songs");

        click(new MenuAction.Refresh());
        MenuPage loading = gui.currentPage();
        assertEquals("loading", pageStateOf(loading));

        long staleToken = gui.renderToken();
        gui.invalidateRender();
        pending.complete(new SongLoadResult.Loaded(GuiTestSupport.song("song-0")));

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
