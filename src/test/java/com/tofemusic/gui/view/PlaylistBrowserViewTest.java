package com.tofemusic.gui.view;

import com.tofemusic.api.PlaylistInfo;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaylistRepeat;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaylistBrowserViewTest {

    private final PlaylistBrowserView view = new PlaylistBrowserView();
    private final Messages messages = Messages.defaults();

    private MenuPage render(PlaylistData data) {
        return view.render(messages, requestFor(data));
    }

    private static ViewRequest requestFor(PlaylistData data) {
        return new ViewRequest("playlists", 1, null, 0L, 0xFF55FFFF, Slots.PAGE_SIZE, Set.of(),
                SongsData.empty(), data, null);
    }

    @Test
    void idAndParent() {
        assertEquals("playlists", view.id());
        assertEquals("main", view.parentId());
    }

    @Test
    void emptyStateShowsCreateRemedy() {
        MenuPage page = render(PlaylistData.browser(List.of(), null));
        assertEquals(PageState.EMPTY, page.state());
        assertTrue(page.slots().get(Slots.centerSlot()).item().name().contains("No playlists"),
                "empty state title");
        assertInstanceOf(MenuAction.CreatePlaylist.class, page.actionAt(Slots.PRIMARY),
                "empty state keeps Create as the primary action");
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
    }

    @Test
    void rendersOneRowPerPlaylistWithCountAndRepeatAndShuffle() {
        List<PlaylistInfo> infos = List.of(
                new PlaylistInfo("Roadtrip", 3, PlaylistRepeat.ALL, false),
                new PlaylistInfo("Chill", 1, PlaylistRepeat.NONE, true));
        MenuPage page = render(PlaylistData.browser(infos, null));

        MenuSlot title = page.slots().get(Slots.TITLE);
        assertTrue(title.item().name().contains("Playlists"));
        assertTrue(title.item().lore().stream().anyMatch(l -> l.contains("2") && l.contains("4")),
                "title lore summarizes playlist and song counts: " + title.item().lore());

        MenuSlot row0 = page.slots().get(Slots.cardSlot(0));
        assertTrue(row0.item().name().contains("Roadtrip"));
        assertTrue(row0.item().lore().stream().anyMatch(l -> l.contains("3") && l.contains("songs")),
                "row shows the song count");
        assertTrue(row0.item().lore().stream().anyMatch(l -> l.contains("Repeat") && l.contains("All")),
                "row shows the repeat mode");
        assertInstanceOf(MenuAction.OpenPlaylist.class, page.actionAt(Slots.cardSlot(0)));
        assertEquals("Roadtrip", ((MenuAction.OpenPlaylist) page.actionAt(Slots.cardSlot(0))).name());
    }

    @Test
    void shuffleBadgeShowsOnAndOff() {
        List<PlaylistInfo> infos = List.of(
                new PlaylistInfo("A", 1, PlaylistRepeat.NONE, true),
                new PlaylistInfo("B", 1, PlaylistRepeat.NONE, false));
        MenuPage page = render(PlaylistData.browser(infos, null));
        assertTrue(page.slots().get(Slots.cardSlot(0)).item().lore().stream()
                .anyMatch(l -> l.contains("Shuffle") && l.contains("On")));
        assertTrue(page.slots().get(Slots.cardSlot(1)).item().lore().stream()
                .anyMatch(l -> l.contains("Shuffle") && l.contains("Off")));
    }

    @Test
    void activePlaylistCarriesMarkerAndGlow() {
        List<PlaylistInfo> infos = List.of(new PlaylistInfo("Roadtrip", 2, PlaylistRepeat.NONE, false));
        MenuPage page = render(PlaylistData.browser(infos, "Roadtrip"));
        MenuSlot row = page.slots().get(Slots.cardSlot(0));
        assertTrue(row.item().name().contains("\u25B6"), "active playlist carries a play marker");
        assertTrue(row.item().icon().glowing(), "active playlist row glows");
    }

    @Test
    void loadingStateShowsLoadingPage() {
        MenuPage page = render(PlaylistData.browserLoading());
        assertEquals(PageState.LOADING, page.state());
        assertTrue(page.slots().get(Slots.centerSlot()).item().name().contains("Loading"));
    }

    @Test
    void errorStateShowsReasonAndRetry() {
        MenuPage page = render(PlaylistData.browserError("boom"));
        assertEquals(PageState.ERROR, page.state());
        assertTrue(page.slots().get(Slots.centerSlot()).item().lore().stream().anyMatch(l -> l.contains("boom")));
        assertInstanceOf(MenuAction.Refresh.class, page.actionAt(Slots.PRIMARY));
    }

    @Test
    void createPrimaryInHeader() {
        MenuPage page = render(PlaylistData.browser(
                List.of(new PlaylistInfo("A", 1, PlaylistRepeat.NONE, false)), null));
        assertInstanceOf(MenuAction.CreatePlaylist.class, page.actionAt(Slots.PRIMARY));
        assertTrue(page.slots().get(Slots.PRIMARY).item().name().contains("Create"));
    }

    @Test
    void backAtSlotZero() {
        MenuPage page = render(PlaylistData.browser(
                List.of(new PlaylistInfo("A", 1, PlaylistRepeat.NONE, false)), null));
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
        assertTrue(page.hasBack());
    }

    @Test
    void fivePlaylistsAllRender() {
        List<PlaylistInfo> infos = new java.util.ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            infos.add(new PlaylistInfo("p" + i, i, PlaylistRepeat.NONE, false));
        }
        MenuPage page = render(PlaylistData.browser(infos, null));
        int rows = 0;
        for (int i = 0; i < Slots.PAGE_SIZE; i++) {
            if (page.actionAt(Slots.cardSlot(i)) instanceof MenuAction.OpenPlaylist) {
                rows++;
            }
        }
        assertEquals(5, rows, "the maximum five playlists all render on one page");
        assertEquals(1, page.pages(), "five playlists never paginate");
    }

    @Test
    void headerShowsPlaylistsBreadcrumb() {
        MenuPage page = render(PlaylistData.browser(List.of(), null));
        assertNotNull(page.slots().get(Slots.TITLE).item());
        assertTrue(page.slots().get(Slots.TITLE).item().name().contains("Playlists"));
        assertNull(page.slots().get(Slots.TITLE).action(), "header is display-only");
    }
}
