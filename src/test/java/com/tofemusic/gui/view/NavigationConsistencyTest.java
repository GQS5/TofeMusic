package com.tofemusic.gui.view;

import com.tofemusic.api.PlaylistInfo;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportContext;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.stats.PlayerStats;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cross-view navigation and slot-layout consistency: every menu, no matter its
 * data, must follow the same navigation rules — Back at the bottom-left only
 * when the view has a parent, the breadcrumb in the header slot, the primary
 * action in the center band, and all 36 slots always populated. This locks the
 * shared "one navigation language" contract across every view.
 */
class NavigationConsistencyTest {

    private static final int ACCENT = 0xFF55FFFF;

    private final Messages messages = Messages.defaults();

    @Test
    void everyChildViewHasBackAtSlot27AndHeaderBreadcrumbAtSlot30() {
        for (MenuPage page : allContentPages()) {
            String viewId = page.id();
            if (page.hasBack()) {
                MenuAction back = page.actionAt(Slots.BACK);
                assertNotNull(back, viewId + " has a parent but no Back action");
                assertTrue(back instanceof MenuAction.Back || back instanceof MenuAction.Cancel
                                || back instanceof MenuAction.ClearSearch,
                        viewId + " back action is a navigation action, was " + back.getClass().getSimpleName());
            } else {
                assertNull(page.actionAt(Slots.BACK),
                        viewId + " is a root view and must not offer a Back action");
            }
            MenuSlot header = page.slots().get(Slots.TITLE);
            if ("main".equals(viewId)) {
                assertTrue(header.item().name().contains("Main"), viewId + " shows its title");
            } else {
                assertNotNull(header.item(), viewId + " header slot must be populated");
                assertEquals(page.breadcrumb(), header.item().name(),
                        viewId + " header title matches the page breadcrumb");
            }
            assertNull(header.action(), viewId + " header is display-only");
            assertEquals(page.hasBack(), page.parentId() != null,
                    viewId + " hasBack mirrors parentId");
        }
    }

    @Test
    void everyPageFillsAll36SlotsWithItems() {
        for (MenuPage page : allContentPages()) {
            List<MenuSlot> slots = page.slots();
            assertEquals(Slots.SIZE, slots.size(), page.id() + " must have one entry per slot");
            for (int i = 0; i < Slots.SIZE; i++) {
                assertNotNull(slots.get(i).item(), page.id() + " slot " + i + " must have an item");
            }
        }
    }

    @Test
    void primaryActionIsTheScreenVerbAndCloseLivesOnlyInTheBar() {
        java.util.Set<String> verbLess = java.util.Set.of("main", "stats", "settings", "now-playing");
        for (MenuPage page : allContentPages()) {
            MenuAction primary = page.actionAt(Slots.PRIMARY);
            assertFalse(primary instanceof MenuAction.Close,
                    page.id() + " must not duplicate Close in the header — Close lives in the player bar");
            if (verbLess.contains(page.id())) {
                assertNull(primary, page.id() + " is a hub/read-only screen with no header verb");
            } else {
                assertNotNull(primary, page.id() + " content page must offer its primary verb");
            }
        }
    }

    @Test
    void playerBarLayoutIsIdenticalOnEveryScreen() {
        // The bottom row (27-34) is sacred: same control in the same slot on
        // every screen. Only the state (play/pause glyph, song, active actions)
        // may differ — never the layout.
        Map<Integer, Set<String>> allowedIconKeys = Map.of(
                Slots.BAR_CLOSE, Set.of("close"),
                Slots.BAR_REPEAT, Set.of("repeat"),
                Slots.BAR_PREV, Set.of("prev"),
                Slots.BAR_PLAY, Set.of("play", "pause"),
                Slots.BAR_NEXT, Set.of("next"),
                Slots.BAR_FAVORITE, Set.of("favorite"),
                Slots.BAR_SHUFFLE, Set.of("shuffle"),
                Slots.BAR_NOW_PLAYING, Set.of("now-playing"),
                Slots.BAR_STATUS, Set.of("status"));
        for (MenuPage page : allContentPages()) {
            String viewId = page.id();
            for (int slot = Slots.BAR_FIRST; slot <= Slots.BAR_LAST; slot++) {
                MenuSlot entry = page.slots().get(slot);
                assertNotNull(entry.item(), viewId + " bar slot " + slot + " must always be populated");
                assertTrue(allowedIconKeys.get(slot).contains(entry.item().icon().key()),
                        viewId + " bar slot " + slot + " must keep its fixed control, was "
                                + entry.item().icon().key());
            }
            assertInstanceOf(MenuAction.Close.class, page.actionAt(Slots.BAR_CLOSE),
                    viewId + " bar close is always Close");
            assertInstanceOf(MenuAction.Repeat.class, page.actionAt(Slots.BAR_REPEAT),
                    viewId + " bar repeat is always Repeat");
            assertInstanceOf(MenuAction.PlayPause.class, page.actionAt(Slots.BAR_PLAY),
                    viewId + " bar play/pause is always PlayPause");
            assertInstanceOf(MenuAction.Shuffle.class, page.actionAt(Slots.BAR_SHUFFLE),
                    viewId + " bar shuffle is always Shuffle");
            for (int slot : new int[]{Slots.BAR_PREV, Slots.BAR_NEXT, Slots.BAR_FAVORITE}) {
                MenuAction action = page.actionAt(slot);
                assertTrue(action == null || action instanceof MenuAction.PreviousTrack
                                || action instanceof MenuAction.NextTrack
                                || action instanceof MenuAction.FavoriteCurrent,
                        viewId + " bar slot " + slot + " must be a session action or inert, was "
                                + (action == null ? "null" : action.getClass().getSimpleName()));
            }
            MenuAction statusAction = page.actionAt(Slots.BAR_NOW_PLAYING);
            assertTrue(statusAction instanceof MenuAction.Open open
                            && "now-playing".equals(open.viewId()),
                    viewId + " bar now-playing should open the Now Playing screen, was "
                            + (statusAction == null ? "null" : statusAction.getClass().getSimpleName()));
            assertNull(page.actionAt(Slots.BAR_STATUS), viewId + " bar status is display-only");
        }
    }

    @Test
    void pagedViewsCarryTheSharedPagingBand() {
        List<String> names = new java.util.ArrayList<>();
        for (int i = 0; i < 80; i++) {
            names.add("song-" + i);
        }
        SongsView songs = new SongsView();
        MenuPage page = songs.render(messages, new ViewRequest("songs", 1, null, 0L, ACCENT, Slots.PAGE_SIZE,
                Set.of(), SongsData.of(names, Map.of(), null), PlaylistData.empty(), null));

        assertEquals(3, page.pages(), "80 songs with the full 36-slot grid spans three pages");
        assertInstanceOf(MenuAction.PreviousPage.class, page.actionAt(Slots.PAGE_PREV),
                "prev slot carries the shared PreviousPage action");
        assertInstanceOf(MenuAction.NextPage.class, page.actionAt(Slots.PAGE_NEXT),
                "next slot carries the shared NextPage action");
        assertNotNull(page.slots().get(Slots.PAGE_INDICATOR).item(),
                "page indicator is populated");
    }

    @Test
    void loadingEmptyAndErrorStatesKeepTheNavigationBand() {
        List<MenuPage> pages = new java.util.ArrayList<>();
        Set<String> perms = Set.of();

        pages.add(new SongsView().render(messages, request("songs", perms, SongsData.provisioning())));
        pages.add(new SongsView().render(messages, request("songs", perms, SongsData.empty())));
        pages.add(new SongsView().render(messages, request("songs", perms, SongsData.error("boom"))));

        pages.add(new PlaylistBrowserView().render(messages, request("playlists", perms,
                PlaylistData.browserLoading())));
        pages.add(new PlaylistBrowserView().render(messages, request("playlists", perms,
                PlaylistData.browser(List.of(), null))));
        pages.add(new PlaylistBrowserView().render(messages, request("playlists", perms,
                PlaylistData.browserError("boom"))));

        pages.add(new PlaylistView().render(messages, request("playlist", perms,
                PlaylistData.playlistLoading("Roadtrip"))));
        pages.add(new PlaylistView().render(messages, request("playlist", perms,
                PlaylistData.playlist("Roadtrip", List.of(), PlaylistRepeat.NONE, false,
                        Map.of(), null, false, -1))));
        pages.add(new PlaylistView().render(messages, request("playlist", perms,
                PlaylistData.playlistError("Roadtrip", "boom"))));

        pages.add(new PlaylistEditorView().render(messages, request("playlist-editor", perms,
                SongsData.provisioning(), PlaylistData.editor("Roadtrip", false, List.of()))));
        pages.add(new PlaylistEditorView().render(messages, request("playlist-editor", perms,
                SongsData.empty(), PlaylistData.editor("Roadtrip", false, List.of()))));
        pages.add(new PlaylistEditorView().render(messages, request("playlist-editor", perms,
                SongsData.error("boom"), PlaylistData.editor("Roadtrip", false, List.of()))));

        pages.add(new StatsView().render(messages, request("stats", perms, StatsData.loadingState())));
        pages.add(new StatsView().render(messages, request("stats", perms, StatsData.error("boom"))));

        pages.add(new SettingsView().render(messages, request("settings", perms, SettingsData.loadingState())));
        pages.add(new SettingsView().render(messages, request("settings", perms, SettingsData.error("boom"))));

        for (MenuPage page : pages) {
            String viewId = page.id();
            assertNotNull(page.actionAt(Slots.BACK), viewId + " non-content state keeps a back action");
            assertTrue(page.actionAt(Slots.BACK) instanceof MenuAction.Back
                            || page.actionAt(Slots.BACK) instanceof MenuAction.Cancel,
                    viewId + " non-content back is a navigation action");
            assertNotNull(page.slots().get(Slots.TITLE).item(), viewId + " non-content state keeps the header");
            assertNotNull(page.slots().get(0).item(), viewId + " non-content state explains itself in slot 0");
        }
    }

    /** Renders every view in its CONTENT state and returns the pages. */
    private List<MenuPage> allContentPages() {
        List<String> names = List.of("song-a", "song-b", "song-c");
        Set<String> perms = Set.of("tofemusic.play", "tofemusic.playlist");

        List<MenuPage> pages = new java.util.ArrayList<>();
        pages.add(new MainMenuView().render(messages, request("main", perms)));
        pages.add(new SearchView().render(messages, request("search", perms)));
        pages.add(new SongsView().render(messages, request("songs", perms,
                SongsData.of(names, Map.of(), "song-b"))));
        pages.add(new SettingsView().render(messages, request("settings", perms,
                SettingsData.of(PlayerSettings.defaults()))));
        pages.add(new PlaylistBrowserView().render(messages, request("playlists", perms,
                PlaylistData.browser(List.of(new PlaylistInfo("Roadtrip", 3, PlaylistRepeat.ALL, true)), null))));
        pages.add(new PlaylistView().render(messages, request("playlist", perms,
                PlaylistData.playlist("Roadtrip", names, PlaylistRepeat.ALL, true, Map.of(), "song-b", true, 1))));
        pages.add(new PlaylistEditorView().render(messages, request("playlist-editor", perms,
                SongsData.of(names, Map.of(), null),
                PlaylistData.editor("Roadtrip", false, List.of("song-a"), names))));
        pages.add(new CreatePlaylistView().render(messages, request("create-playlist", perms)));
        pages.add(new ConfirmView().render(messages, request("confirm", perms,
                new ConfirmData("Delete playlist?", "Confirm", "Cancel", List.of("line")))));
        pages.add(new StatsView().render(messages, request("stats", perms,
                StatsData.of(com.tofemusic.stats.PlayerStats.empty(), null, null, PlaybackState.STOPPED,
                        0, 0, 0, 0))));
        pages.add(new NowPlayingView().render(messages,
                new ViewRequest("now-playing", 1, null, 0L, ACCENT, 24, perms,
                        SongsData.empty(),
                        PlaylistData.playlist("Roadtrip", names, PlaylistRepeat.ALL, true, Map.of(), "song-b",
                                true, 1),
                        null,
                        StatsData.of(PlayerStats.empty(), "song-b", "Artist", PlaybackState.PLAYING,
                                0, 42, 100, 0),
                        SettingsData.of(PlayerSettings.defaults()),
                        new TransportContext(PlaybackState.PLAYING, "song-b", true, PlaylistRepeat.ALL,
                                true, true, 42, 100))));
        return pages;
    }

    private static ViewRequest request(String viewId, Set<String> perms) {
        return new ViewRequest(viewId, 1, null, 0L, ACCENT, 24, perms);
    }

    private static ViewRequest request(String viewId, Set<String> perms, SongsData songs) {
        return new ViewRequest(viewId, 1, null, 0L, ACCENT, 24, perms, songs);
    }

    private static ViewRequest request(String viewId, Set<String> perms, SettingsData settings) {
        return new ViewRequest(viewId, 1, null, 0L, ACCENT, 24, perms,
                SongsData.empty(), PlaylistData.empty(), null, StatsData.empty(), settings);
    }

    private static ViewRequest request(String viewId, Set<String> perms, PlaylistData playlist) {
        return new ViewRequest(viewId, 1, null, 0L, ACCENT, 24, perms,
                SongsData.empty(), playlist, null);
    }

    private static ViewRequest request(String viewId, Set<String> perms, SongsData songs,
                                       PlaylistData playlist) {
        return new ViewRequest(viewId, 1, null, 0L, ACCENT, 24, perms, songs, playlist, null);
    }

    private static ViewRequest request(String viewId, Set<String> perms, ConfirmData confirm) {
        return new ViewRequest(viewId, 1, null, 0L, ACCENT, 24, perms,
                SongsData.empty(), PlaylistData.empty(), confirm);
    }

    private static ViewRequest request(String viewId, Set<String> perms, StatsData stats) {
        return new ViewRequest(viewId, 1, null, 0L, ACCENT, 24, perms,
                SongsData.empty(), PlaylistData.empty(), null, stats, SettingsData.empty());
    }

    private static ViewRequest request(String viewId, Set<String> perms, StatsData stats,
                                       PlaylistData playlist, SettingsData settings) {
        return new ViewRequest(viewId, 1, null, 0L, ACCENT, 24, perms,
                SongsData.empty(), playlist, null, stats, settings,
                new TransportContext(PlaybackState.STOPPED, null, false, PlaylistRepeat.NONE, false,
                        false, 0, 0));
    }
}
