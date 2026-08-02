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
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportContext;
import com.tofemusic.gui.render.IconFactory;
import com.tofemusic.gui.render.InventoryRenderer;
import com.tofemusic.gui.render.ItemActionMap;
import com.tofemusic.gui.render.MenuPageDiff;
import com.tofemusic.gui.view.ConfirmView;
import com.tofemusic.gui.view.CreatePlaylistView;
import com.tofemusic.gui.view.MainMenuView;
import com.tofemusic.gui.view.MenuView;
import com.tofemusic.gui.view.PlaylistBrowserView;
import com.tofemusic.gui.view.PlaylistData;
import com.tofemusic.gui.view.PlaylistEditorView;
import com.tofemusic.gui.view.PlaylistView;
import com.tofemusic.gui.view.SettingsData;
import com.tofemusic.gui.view.SettingsView;
import com.tofemusic.gui.view.SongsData;
import com.tofemusic.gui.view.SongsView;
import com.tofemusic.gui.view.StatsData;
import com.tofemusic.gui.view.StatsView;
import com.tofemusic.gui.view.ViewRequest;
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
import org.bukkit.inventory.Inventory;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 15.1 — live transport refresh verification. Controller + manager level
 * integration tests for the full refresh pipeline:
 *
 * <pre>
 *   player action / MusicAPI + PlaylistAPI event
 *     -> GuiManager listener (onStart / onPause / ...)
 *     -> GuiController.refreshBar
 *     -> MenuPage.withBar(...)   (live transport baked into the page model)
 *     -> renderDiff()            (only the changed bar slots are rewritten)
 * </pre>
 *
 * {@code MenuPageDiff.changedSlots(previous, next)} is the exact decision
 * {@code InventoryRenderer.renderDiff} executes 1:1 (it rewrites precisely
 * those slots), so every scenario asserts the live page swap rewrites ONLY the
 * permanent player bar (45-52) — never a full inventory rebuild. A strict
 * player proxy fails any test that would re-open the inventory. No new
 * features — this only proves the refresh system is stable under every
 * playback state.
 */
class LiveTransportRefreshTest {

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
    private final FakeFavoritesAPI favoritesAPI = new FakeFavoritesAPI();
    private final FakeStatsAPI statsAPI = new FakeStatsAPI();
    private final FakeSettingsAPI settingsAPI = new FakeSettingsAPI();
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
                playlistAPI, DIRECT, anvil, favoritesAPI, statsAPI, settingsAPI);
    }

    // ------------------------------------------------------------------
    // 1. Playback Start
    // ------------------------------------------------------------------

    @Test
    void playbackStartTransitionsIdleBarToPlayingWithoutFullRebuild() {
        MenuPage before = seed(gui, "main");
        Inventory inv = gui.inventory();
        assertEquals(PlaybackState.STOPPED, gui.transport().state(), "seeded bar starts idle");
        assertEquals("play", gui.currentPage().slots().get(Slots.BAR_PLAY).item().icon().key(),
                "idle bar shows the play glyph");

        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PLAYING));
        controller.refreshBar(fakePlayer.player(), gui);

        TransportContext ctx = gui.transport();
        assertEquals(PlaybackState.PLAYING, ctx.state(), "start moves the transport to playing");
        assertEquals("bad-apple", ctx.currentSongId(), "song title follows the session");
        assertFalse(ctx.playlistActive(), "direct session, not a playlist session");
        assertEquals(5.0, ctx.positionSeconds(), "timer follows the session position");
        assertEquals(100.0, ctx.lengthSeconds(), "timer shows the session length");

        MenuPage page = gui.currentPage();
        assertEquals("pause", page.slots().get(Slots.BAR_PLAY).item().icon().key(),
                "playing shows the pause glyph");
        assertInstanceOf(MenuAction.FavoriteCurrent.class, page.actionAt(Slots.BAR_FAVORITE),
                "an active session wires the favorite action");
        assertTrue(statusLore(page).contains("bad-apple"), "status slot shows the song title");
        assertTrue(statusLore(page).contains("0:05"), "status slot shows the live timer");

        assertSame(inv, gui.inventory(), "start must never replace the inventory instance");
        assertOnlyBarSlotsChange(before, page, Slots.BAR_PLAY, Slots.BAR_FAVORITE, Slots.BAR_STATUS);
    }

    // ------------------------------------------------------------------
    // 2. Pause
    // ------------------------------------------------------------------

    @Test
    void pauseChangesOnlyThePlaybackSlots() {
        seed(gui, "main");
        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PLAYING));
        controller.refreshBar(fakePlayer.player(), gui);
        assertEquals(PlaybackState.PLAYING, gui.transport().state());

        MenuPage before = gui.currentPage();
        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PAUSED));
        controller.refreshBar(fakePlayer.player(), gui);

        assertEquals(PlaybackState.PAUSED, gui.transport().state(), "pause moves the transport");
        assertEquals("play", gui.currentPage().slots().get(Slots.BAR_PLAY).item().icon().key(),
                "paused shows the play glyph");
        assertOnlyBarSlotsChange(before, gui.currentPage(), Slots.BAR_PLAY, Slots.BAR_STATUS);
    }

    // ------------------------------------------------------------------
    // 3. Resume
    // ------------------------------------------------------------------

    @Test
    void resumeUpdatesBackToPlaying() {
        seed(gui, "main");
        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PLAYING));
        controller.refreshBar(fakePlayer.player(), gui);
        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PAUSED));
        controller.refreshBar(fakePlayer.player(), gui);
        assertEquals(PlaybackState.PAUSED, gui.transport().state());

        MenuPage before = gui.currentPage();
        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PLAYING));
        controller.refreshBar(fakePlayer.player(), gui);

        assertEquals(PlaybackState.PLAYING, gui.transport().state(), "resume moves the transport");
        assertEquals("pause", gui.currentPage().slots().get(Slots.BAR_PLAY).item().icon().key(),
                "playing shows the pause glyph again");
        assertOnlyBarSlotsChange(before, gui.currentPage(), Slots.BAR_PLAY, Slots.BAR_STATUS);
    }

    // ------------------------------------------------------------------
    // 4. Stop
    // ------------------------------------------------------------------

    @Test
    void stopResetsEveryTransportSlotToIdle() {
        MenuPage seeded = seed(gui, "main");
        Map<Integer, MenuSlot> idleBar = new HashMap<>();
        for (int s = Slots.BAR_FIRST; s <= Slots.BAR_LAST; s++) {
            idleBar.put(s, seeded.slots().get(s));
        }

        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PLAYING));
        controller.refreshBar(fakePlayer.player(), gui);
        assertEquals(PlaybackState.PLAYING, gui.transport().state());

        MenuPage before = gui.currentPage();
        musicAPI.put(fakePlayer.id(), null);
        controller.refreshBar(fakePlayer.player(), gui);

        TransportContext ctx = gui.transport();
        assertEquals(PlaybackState.STOPPED, ctx.state(), "stop returns to the stopped state");
        assertNull(ctx.currentSongId(), "stop clears the current song");
        assertFalse(ctx.hasActiveSession(), "stop leaves no active session");
        assertEquals("play", gui.currentPage().slots().get(Slots.BAR_PLAY).item().icon().key());
        for (int s = Slots.BAR_FIRST; s <= Slots.BAR_LAST; s++) {
            assertEquals(idleBar.get(s), gui.currentPage().slots().get(s),
                    "bar slot " + s + " reverts to the idle layout after stop");
        }
        assertOnlyBarSlotsChange(before, gui.currentPage(),
                Slots.BAR_PLAY, Slots.BAR_FAVORITE, Slots.BAR_STATUS);
    }

    // ------------------------------------------------------------------
    // 5. Playlist song transition
    // ------------------------------------------------------------------

    @Test
    void playlistSongTransitionUpdatesTitleTimerAndRepeatWithoutRebuild() {
        MenuPage before = seed(gui, "main");
        Inventory inv = gui.inventory();
        playlistAPI.setActive(snapshot(fakePlayer.id(), "alpha", PlaybackState.PLAYING,
                PlaylistRepeat.NONE, false));
        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "alpha", 30, PlaybackState.PLAYING));
        controller.refreshBar(fakePlayer.player(), gui);
        assertEquals("alpha", gui.transport().currentSongId());

        before = gui.currentPage();
        playlistAPI.setActive(snapshot(fakePlayer.id(), "beta", PlaybackState.PLAYING,
                PlaylistRepeat.ALL, false));
        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "beta", 50, PlaybackState.PLAYING));
        controller.refreshBar(fakePlayer.player(), gui);

        TransportContext ctx = gui.transport();
        assertEquals("beta", ctx.currentSongId(), "title follows the current song");
        assertEquals(PlaylistRepeat.ALL, ctx.playlistRepeat(), "repeat state follows the playlist");
        assertEquals(5.0, ctx.positionSeconds(), "timer follows the session position");
        assertTrue(statusLore(gui.currentPage()).contains("beta"), "status slot shows the new title");
        assertTrue(statusLore(gui.currentPage()).contains("0:05"), "status slot shows the new timer");
        assertTrue(gui.currentPage().slots().get(Slots.BAR_REPEAT).item().name().contains("All"),
                "repeat slot shows the new mode");
        assertSame(inv, gui.inventory(), "a song transition must not rebuild the inventory");
        assertOnlyBarSlotsChange(before, gui.currentPage(), Slots.BAR_REPEAT, Slots.BAR_STATUS);
    }

    // ------------------------------------------------------------------
    // 6. Repeat toggle
    // ------------------------------------------------------------------

    @Test
    void repeatToggleUpdatesOnlyTheRepeatSlot() {
        seed(gui, "main");
        playlistAPI.setActive(snapshot(fakePlayer.id(), "alpha", PlaybackState.PLAYING,
                PlaylistRepeat.NONE, false));
        musicAPI.put(fakePlayer.id(), null);
        controller.refreshBar(fakePlayer.player(), gui);
        assertEquals(PlaylistRepeat.NONE, gui.transport().playlistRepeat());

        for (PlaylistRepeat next : List.of(PlaylistRepeat.ONE, PlaylistRepeat.ALL, PlaylistRepeat.NONE)) {
            MenuPage before = gui.currentPage();
            playlistAPI.setActive(snapshot(fakePlayer.id(), "alpha", PlaybackState.PLAYING, next, false));
            controller.refreshBar(fakePlayer.player(), gui);
            assertEquals(next, gui.transport().playlistRepeat(), "repeat cycles OFF -> ONE -> ALL -> OFF");
            assertOnlyBarSlotsChange(before, gui.currentPage(), Slots.BAR_REPEAT);
        }
    }

    // ------------------------------------------------------------------
    // 7. Favorite toggle
    // ------------------------------------------------------------------

    @Test
    void favoriteToggleUpdatesOnlyTheFavoriteSlot() {
        seed(gui, "main");
        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PLAYING));
        controller.refreshBar(fakePlayer.player(), gui);
        assertFalse(gui.transport().currentSongFavorite());
        assertTrue(gui.currentPage().slots().get(Slots.BAR_FAVORITE).item().name().contains("\u2661"),
                "unfavorited shows the empty heart");

        MenuPage before = gui.currentPage();
        favoritesAPI.favorites = Set.of("bad-apple");
        controller.refreshBar(fakePlayer.player(), gui);

        assertTrue(gui.transport().currentSongFavorite(), "favorite state flips on");
        assertTrue(gui.currentPage().slots().get(Slots.BAR_FAVORITE).item().name().contains("\u2665"),
                "favorited shows the filled heart");
        assertOnlyBarSlotsChange(before, gui.currentPage(), Slots.BAR_FAVORITE);

        before = gui.currentPage();
        favoritesAPI.favorites = Set.of();
        controller.refreshBar(fakePlayer.player(), gui);
        assertFalse(gui.transport().currentSongFavorite(), "favorite state flips off");
        assertOnlyBarSlotsChange(before, gui.currentPage(), Slots.BAR_FAVORITE);
    }

    // ------------------------------------------------------------------
    // 8. Progress timer (1 Hz tick simulation)
    // ------------------------------------------------------------------

    @Test
    void progressTicksUpdateOnlyTheStatusSlot() {
        seed(gui, "main");
        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PLAYING));
        controller.refreshBar(fakePlayer.player(), gui);
        assertTrue(statusLore(gui.currentPage()).contains("0:05"), "seed tick shows 0:05");

        for (int positionTicks : new int[]{60, 70}) {
            MenuPage before = gui.currentPage();
            musicAPI.put(fakePlayer.id(),
                    session(fakePlayer.id(), "bad-apple", positionTicks, PlaybackState.PLAYING));
            controller.refreshBar(fakePlayer.player(), gui);
            String expected = "0:0" + (positionTicks / 10);
            assertTrue(statusLore(gui.currentPage()).contains(expected),
                    "tick " + positionTicks + " shows " + expected + " but got "
                            + statusLore(gui.currentPage()));
            assertOnlyBarSlotsChange(before, gui.currentPage(), Slots.BAR_STATUS);
        }
    }

    // ------------------------------------------------------------------
    // 9. Multiple open GUIs — full pipeline through GuiManager
    // ------------------------------------------------------------------

    @Test
    void playbackEventsRefreshTheBarOnEveryOpenGui() {
        String[] screens = {"songs", "playlists", "playlist", "settings", "stats"};
        List<FakePlayer> players = new ArrayList<>();
        List<PlayerGui> guis = new ArrayList<>();
        List<MenuPage> seeded = new ArrayList<>();
        Map<UUID, Player> lookup = new HashMap<>();
        for (String screen : screens) {
            FakePlayer p = FakePlayer.of();
            players.add(p);
            lookup.put(p.id(), p.player());
            PlayerGui g = new PlayerGui(p.player());
            guis.add(g);
            seeded.add(seed(g, screen));
        }

        GuiManager manager = new GuiManager(musicAPI, playlistAPI, DIRECT, MESSAGES, SETTINGS,
                Logger.getLogger("live-refresh-test"), anvil, favoritesAPI, statsAPI, settingsAPI, lookup::get);
        for (int i = 0; i < players.size(); i++) {
            manager.registerGui(players.get(i).player(), guis.get(i));
        }

        for (int i = 0; i < players.size(); i++) {
            UUID id = players.get(i).id();
            PlaybackSession session = session(id, "song-" + i, 50, PlaybackState.PLAYING);
            musicAPI.put(id, session);
            musicAPI.fireStart(session);
        }
        for (int i = 0; i < players.size(); i++) {
            assertEquals(PlaybackState.PLAYING, guis.get(i).transport().state(),
                    screens[i] + " GUI follows the playback event");
            assertEquals("song-" + i, guis.get(i).transport().currentSongId(),
                    screens[i] + " GUI shows its own player's song");
            assertOnlyBarSlotsChange(seeded.get(i), guis.get(i).currentPage(),
                    Slots.BAR_PLAY, Slots.BAR_FAVORITE, Slots.BAR_STATUS);
        }

        List<MenuPage> beforePlaylist = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            beforePlaylist.add(guis.get(i).currentPage());
            PlaylistSnapshot snapshot = snapshot(players.get(i).id(), "roadtrip",
                    PlaybackState.PLAYING, PlaylistRepeat.ONE, true);
            playlistAPI.setActive(snapshot);
            playlistAPI.fireStarted(snapshot);
        }
        for (int i = 0; i < players.size(); i++) {
            TransportContext ctx = guis.get(i).transport();
            assertTrue(ctx.playlistActive(), screens[i] + " GUI follows the playlist event");
            assertEquals(PlaylistRepeat.ONE, ctx.playlistRepeat());
            assertTrue(ctx.playlistShuffle());
            assertOnlyBarSlotsChange(beforePlaylist.get(i), guis.get(i).currentPage(),
                    Slots.BAR_REPEAT, Slots.BAR_PREV, Slots.BAR_NEXT, Slots.BAR_STATUS);
        }
    }

    // ------------------------------------------------------------------
    // 10. Inventory / page / mode / filter / scroll stability
    // ------------------------------------------------------------------

    @Test
    void refreshesPreserveInventoryPageModeFiltersAndScroll() {
        gui.setSearchQuery("road");
        gui.setFavoritesOnly(true);
        MenuPage before = seed(gui, "songs");
        assertEquals(2, gui.page(), "seed scrolls to page 2");
        long token = gui.renderToken();
        Inventory inv = gui.inventory();
        Inventory rendered = gui.renderedInventory();

        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PLAYING));
        controller.refreshBar(fakePlayer.player(), gui);
        before = gui.currentPage();
        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PAUSED));
        controller.refreshBar(fakePlayer.player(), gui);
        musicAPI.put(fakePlayer.id(), null);
        controller.refreshBar(fakePlayer.player(), gui);
        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PLAYING));
        controller.refreshBar(fakePlayer.player(), gui);

        assertSame(inv, gui.inventory(), "inventory instance is stable across refreshes");
        assertSame(rendered, gui.renderedInventory(), "rendered inventory is stable across refreshes");
        assertEquals("songs", gui.currentPage().id(), "the open screen never changes");
        assertEquals(2, gui.page(), "scroll position is preserved");
        assertEquals("road", gui.searchQuery(), "the search filter is preserved");
        assertTrue(gui.favoritesOnly(), "the favorites filter is preserved");
        assertEquals(token, gui.renderToken(), "live refreshes never invalidate the render token");
        assertOnlyBarSlotsChange(before, gui.currentPage());
        assertTrue(MenuPageDiff.isDiffable(before, gui.currentPage()));
    }

    // ------------------------------------------------------------------
    // 11. Zero flicker: refreshBar never re-opens the inventory
    // ------------------------------------------------------------------

    @Test
    void refreshBarNeverReopensTheInventory() {
        Player strict = strictPlayer(fakePlayer.id());
        PlayerGui g = new PlayerGui(strict);
        MenuPage before = seed(g, "main");
        Inventory inv = g.inventory();
        musicAPI.put(fakePlayer.id(), session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PLAYING));

        controller.refreshBar(strict, g);

        assertSame(inv, g.inventory(), "the open inventory is the same instance");
        assertOnlyBarSlotsChange(before, g.currentPage(),
                Slots.BAR_PLAY, Slots.BAR_FAVORITE, Slots.BAR_STATUS);
    }

    @Test
    void playbackEventNeverReopensTheInventory() {
        Map<UUID, Player> lookup = new HashMap<>();
        Player strict = strictPlayer(fakePlayer.id());
        lookup.put(fakePlayer.id(), strict);
        GuiManager manager = new GuiManager(musicAPI, playlistAPI, DIRECT, MESSAGES, SETTINGS,
                Logger.getLogger("live-refresh-test"), anvil, favoritesAPI, statsAPI, settingsAPI, lookup::get);
        PlayerGui g = new PlayerGui(strict);
        manager.registerGui(strict, g);
        MenuPage before = seed(g, "main");
        Inventory inv = g.inventory();

        PlaybackSession session = session(fakePlayer.id(), "bad-apple", 50, PlaybackState.PLAYING);
        musicAPI.put(fakePlayer.id(), session);
        musicAPI.fireStart(session);

        assertSame(inv, g.inventory(), "a playback event must not re-open the inventory");
        assertEquals(PlaybackState.PLAYING, g.transport().state());
        assertOnlyBarSlotsChange(before, g.currentPage(),
                Slots.BAR_PLAY, Slots.BAR_FAVORITE, Slots.BAR_STATUS);
    }

    // ------------------------------------------------------------------
    // 12. Performance: refreshBar stays under budget and never scales with
    //     the library size (it never iterates the song library).
    // ------------------------------------------------------------------

    @Test
    void refreshBarStaysUnderBudgetAndDoesNotScaleWithLibrarySize() {
        seed(gui, "main");
        List<PlaybackSession> ticks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ticks.add(session(fakePlayer.id(), "bad-apple", i * 10, PlaybackState.PLAYING));
        }

        long smallLibrary = measureRefresh(ticks, 5000);
        musicAPI.songs = libraryOf(10_000);
        long largeLibrary = measureRefresh(ticks, 5000);

        assertTrue(smallLibrary < 100_000,
                "refreshBar must average under 100us, got " + smallLibrary + " ns");
        assertTrue(largeLibrary < 100_000,
                "refreshBar must stay under budget with a 10k library, got " + largeLibrary + " ns");
        assertTrue(largeLibrary < 5 * Math.max(1, smallLibrary),
                "library size must not scale refresh cost (small=" + smallLibrary
                        + "ns, large=" + largeLibrary + "ns)");
    }

    private long measureRefresh(List<PlaybackSession> ticks, int samples) {
        for (int i = 0; i < 2000; i++) {
            musicAPI.put(fakePlayer.id(), ticks.get(i % ticks.size()));
            controller.refreshBar(fakePlayer.player(), gui);
        }
        long start = System.nanoTime();
        for (int i = 0; i < samples; i++) {
            musicAPI.put(fakePlayer.id(), ticks.get(i % ticks.size()));
            controller.refreshBar(fakePlayer.player(), gui);
        }
        return (System.nanoTime() - start) / samples;
    }

    private static List<String> libraryOf(int size) {
        List<String> names = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            names.add("song-" + i);
        }
        return names;
    }

    private static List<String> thirtySongs() {
        return libraryOf(30);
    }

    // ------------------------------------------------------------------
    // Harness helpers
    // ------------------------------------------------------------------

    private static Song song(String id) {
        return new Song(id, new SongMetadata("", "Zun", "", "", 10, 4, false, 0, 0, 5),
                TempoMap.constant(10), 1000, List.of(), List.of());
    }

    private static PlaybackSession session(UUID playerId, String songId, double positionTicks,
                                           PlaybackState state) {
        return new PlaybackSession(UUID.randomUUID(), playerId, song(songId), LoopPolicy.disabled(),
                0, state, positionTicks, 0);
    }

    private static PlaylistSnapshot snapshot(UUID playerId, String songId, PlaybackState state,
                                             PlaylistRepeat repeat, boolean shuffle) {
        return new PlaylistSnapshot(playerId, "Roadtrip", 0, List.of(songId), songId,
                repeat, shuffle, state, 0);
    }

    /** Seeds a page for the given screen and attaches a benign inventory proxy. */
    private MenuPage seed(PlayerGui g, String viewId) {
        MenuPage page = seedPage(viewId);
        g.setView(viewId);
        g.setPage(page.page());
        g.stack().push(viewId);
        g.setCurrentPage(page);
        Inventory inv = noopInventory();
        g.setInventory(inv);
        g.setRenderedInventory(inv);
        return page;
    }

    private static MenuPage seedPage(String viewId) {
        Set<String> perms = Set.of();
        return switch (viewId) {
            case "songs" -> new SongsView().render(MESSAGES, new ViewRequest("songs", 2, "road", 0L,
                    SETTINGS.accentArgb(), SETTINGS.pageSize(), perms,
                    SongsData.of(thirtySongs(), Map.of(), null, "road", Set.of(), false,
                            RepeatMode.NONE)));
            case "playlists" -> new PlaylistBrowserView().render(MESSAGES,
                    new ViewRequest("playlists", 1, null, 0L, SETTINGS.accentArgb(), SETTINGS.pageSize(),
                            perms, SongsData.empty(), PlaylistData.browserLoading(), null));
            case "playlist" -> new PlaylistView().render(MESSAGES, new ViewRequest("playlist", 1, null, 0L,
                    SETTINGS.accentArgb(), SETTINGS.pageSize(), perms, SongsData.empty(),
                    PlaylistData.playlist("Roadtrip", List.of("bad-apple"), PlaylistRepeat.NONE, false,
                            Map.of(), null, false, -1), null));
            case "settings" -> new SettingsView().render(MESSAGES, new ViewRequest("settings", 1, null, 0L,
                    SETTINGS.accentArgb(), SETTINGS.pageSize(), perms, SongsData.empty(),
                    PlaylistData.empty(), null, StatsData.empty(), SettingsData.of(PlayerSettings.defaults())));
            case "stats" -> new StatsView().render(MESSAGES, new ViewRequest("stats", 1, null, 0L,
                    SETTINGS.accentArgb(), SETTINGS.pageSize(), perms, SongsData.empty(),
                    PlaylistData.empty(), null, StatsData.loadingState(), SettingsData.empty()));
            default -> new MainMenuView().render(MESSAGES, new ViewRequest("main", 1, null, 0L,
                    SETTINGS.accentArgb(), SETTINGS.pageSize(), perms));
        };
    }

    private static String statusLore(MenuPage page) {
        return String.join(" ", page.slots().get(Slots.BAR_STATUS).item().lore());
    }

    /**
     * The refresh must stay a partial diff (same id / accent / page / pages)
     * and rewrite exactly the expected slots, all inside the player bar. This
     * is the exact decision {@code InventoryRenderer.renderDiff} executes
     * 1:1, so it proves the live refresh never performs a full inventory
     * rebuild.
     */
    private static void assertOnlyBarSlotsChange(MenuPage before, MenuPage after, int... expected) {
        assertTrue(MenuPageDiff.isDiffable(before, after),
                "a live refresh must stay a partial diff, not a full re-render");
        List<Integer> changed = MenuPageDiff.changedSlots(before, after);
        assertEquals(expected.length, changed.size(),
                "exactly the expected slots must change, got " + changed);
        for (int e : expected) {
            assertTrue(changed.contains(e), "expected slot " + e + " rewritten, got " + changed);
        }
        for (int slot : changed) {
            assertTrue(slot >= Slots.BAR_FIRST && slot <= Slots.BAR_LAST,
                    "only the player bar (45-52) may change, got slot " + slot);
        }
    }

    /** A player proxy that fails the test if the inventory is ever re-opened. */
    private static Player strictPlayer(UUID id) {
        return (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (target, method, args) -> {
                    switch (method.getName()) {
                        case "getUniqueId":
                            return id;
                        case "isOnline":
                            return true;
                        case "openInventory":
                            throw new AssertionError("a live refresh must never re-open the inventory");
                        default:
                            Class<?> returnType = method.getReturnType();
                            if (returnType == boolean.class) {
                                return false;
                            }
                            if (returnType == int.class || returnType == long.class) {
                                return 0;
                            }
                            if (returnType == double.class || returnType == float.class) {
                                return 0.0;
                            }
                            return null;
                    }
                });
    }

    /** A benign inventory proxy: nothing may be written to it headlessly, so any real slot write fails the test. */
    private static Inventory noopInventory() {
        return (Inventory) Proxy.newProxyInstance(
                Inventory.class.getClassLoader(),
                new Class<?>[]{Inventory.class},
                (proxy, method, args) -> {
                    if ("setItem".equals(method.getName())) {
                        throw new AssertionError("a live refresh must not write inventory slots headlessly "
                                + "- the write decision is covered by assertOnlyBarSlotsChange");
                    }
                    Class<?> returnType = method.getReturnType();
                    if (returnType == boolean.class) {
                        return false;
                    }
                    if (returnType == int.class || returnType == long.class) {
                        return 0;
                    }
                    return null;
                });
    }

    // ------------------------------------------------------------------
    // Test doubles
    // ------------------------------------------------------------------

    private static final class FakePlaylistAPI implements PlaylistAPI {

        PlaylistResult active;
        private final List<PlaylistListener> listeners = new ArrayList<>();

        void setActive(PlaylistSnapshot snapshot) {
            this.active = new PlaylistResult.Active(snapshot);
        }

        void fireStarted(PlaylistSnapshot snapshot) {
            listeners.forEach(listener -> listener.onStarted(snapshot));
        }

        @Override
        public CompletableFuture<PlaylistResult> list() {
            return CompletableFuture.completedFuture(new PlaylistResult.Listed(List.of()));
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
            return CompletableFuture.completedFuture(
                    active != null ? active : new PlaylistResult.NoActive());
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
            listeners.add(listener);
        }

        @Override
        public void removeListener(PlaylistListener listener) {
            listeners.remove(listener);
        }
    }

    private static final class FakeMusicAPI implements MusicAPI {

        private final Map<UUID, PlaybackSession> sessions = new HashMap<>();
        private final List<PlaybackListener> listeners = new ArrayList<>();
        CompletableFuture<Optional<PlaybackSession>> asyncSession;
        List<String> songs = List.of();

        void put(UUID playerId, PlaybackSession session) {
            if (session == null) {
                sessions.remove(playerId);
            } else {
                sessions.put(playerId, session);
            }
        }

        void fireStart(PlaybackSession session) {
            listeners.forEach(listener -> listener.onStart(session));
        }

        @Override
        public Optional<PlaybackSession> getSession(UUID playerId) {
            return Optional.ofNullable(sessions.get(playerId));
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
            return songs;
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
            listeners.add(listener);
        }

        @Override
        public void removeListener(PlaybackListener listener) {
            listeners.remove(listener);
        }

        @Override
        public void reloadSongs() {
        }

        @Override
        public void shutdown() {
        }
    }

    private static final class FakeFavoritesAPI implements FavoritesAPI {

        Set<String> favorites = Set.of();

        @Override
        public boolean isFavorite(UUID playerId, String songId) {
            return favorites.contains(songId);
        }

        @Override
        public boolean add(UUID playerId, String songId) {
            favorites = new HashSet<>(favorites);
            boolean added = favorites.add(songId);
            favorites = Set.copyOf(favorites);
            return added;
        }

        @Override
        public boolean remove(UUID playerId, String songId) {
            favorites = new HashSet<>(favorites);
            boolean removed = favorites.remove(songId);
            favorites = Set.copyOf(favorites);
            return removed;
        }

        @Override
        public boolean toggle(UUID playerId, String songId) {
            favorites = new HashSet<>(favorites);
            boolean added = favorites.add(songId);
            if (!added) {
                favorites.remove(songId);
            }
            favorites = Set.copyOf(favorites);
            return added;
        }

        @Override
        public Set<String> list(UUID playerId) {
            return favorites;
        }

        @Override
        public int count(UUID playerId) {
            return favorites.size();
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
