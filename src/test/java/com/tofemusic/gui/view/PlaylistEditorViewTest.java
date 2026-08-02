package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaylistEditorViewTest {

    private final PlaylistEditorView view = new PlaylistEditorView();
    private final Messages messages = Messages.defaults();

    private MenuPage render(SongsData songs, PlaylistData playlist) {
        return view.render(messages, new ViewRequest("playlist-editor", 1, null, 0L, 0xFF55FFFF,
                Slots.PAGE_SIZE, Set.of(), songs, playlist, null));
    }

    private static SongsData library(String... names) {
        return SongsData.of(List.of(names), Map.of(), null);
    }

    private static List<String> names(int count) {
        List<String> out = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            out.add("song-" + i);
        }
        return out;
    }

    @Test
    void idAndParent() {
        assertEquals("playlist-editor", view.id());
        assertEquals("playlist", view.parentId());
    }

    @Test
    void rowsCarrySelectSongForPlaylistActions() {
        MenuPage page = render(library("song-0", "song-1", "song-2"),
                PlaylistData.editor("Roadtrip", false, List.of()));
        assertInstanceOf(MenuAction.SelectSongForPlaylist.class, page.actionAt(Slots.cardSlot(0)));
        assertEquals("song-0", ((MenuAction.SelectSongForPlaylist) page.actionAt(Slots.cardSlot(0))).songName());
        assertInstanceOf(MenuAction.SelectSongForPlaylist.class, page.actionAt(Slots.cardSlot(2)));
    }

    @Test
    void selectedRowsGlowAndCarryCheckmarkAndOrder() {
        MenuPage page = render(library("song-0", "song-1", "song-2"),
                PlaylistData.editor("Roadtrip", false, List.of("song-2", "song-0")));
        assertTrue(page.slots().get(Slots.cardSlot(0)).item().icon().glowing(), "song-0 is selected and glows");
        assertTrue(page.slots().get(Slots.cardSlot(0)).item().name().contains("\u2713"), "selected row has a checkmark");
        assertTrue(page.slots().get(Slots.cardSlot(0)).item().lore().stream().anyMatch(l -> l.contains("#2")),
                "song-0 was selected second");
        assertFalse(page.slots().get(Slots.cardSlot(1)).item().icon().glowing(), "song-1 is not selected");
        assertTrue(page.slots().get(Slots.cardSlot(2)).item().icon().glowing());
        assertTrue(page.slots().get(Slots.cardSlot(2)).item().lore().stream().anyMatch(l -> l.contains("#1")),
                "song-2 was selected first");
    }

    @Test
    void contextRowShowsSelectionCountAndPlaylist() {
        MenuPage page = render(library("song-0", "song-1"),
                PlaylistData.editor("Roadtrip", false, List.of("song-0", "song-1")));
        assertTrue(page.slots().get(Slots.CONTEXT_FIRST).item().name().contains("2"), "selection count shown");
        assertTrue(page.slots().get(Slots.CONTEXT_FIRST).item().name().contains("selected"));
        assertTrue(page.slots().get(Slots.CONTEXT_FIRST + 1).item().name().contains("Roadtrip"), "playlist name shown");
        assertNull(page.actionAt(Slots.CONTEXT_FIRST + 2),
                "clear selection lives once in the header cluster, not duplicated here");
    }

    @Test
    void confirmPrimaryAndSelectAllClearAllInHeader() {
        MenuPage page = render(library("song-0", "song-1", "song-2"),
                PlaylistData.editor("Roadtrip", false, List.of()));
        assertInstanceOf(MenuAction.Confirm.class, page.actionAt(Slots.PRIMARY));
        assertInstanceOf(MenuAction.SelectAllSongs.class, page.actionAt(Slots.HEADER_CONTEXT_FIRST));
        assertInstanceOf(MenuAction.ClearAllSongs.class, page.actionAt(Slots.HEADER_CONTEXT_FIRST + 1));
    }

    @Test
    void backIsCancelNotAnApiCall() {
        MenuPage page = render(library("song-0"), PlaylistData.editor("Roadtrip", false, List.of()));
        assertInstanceOf(MenuAction.Cancel.class, page.actionAt(Slots.BACK),
                "editor back is Cancel, never a direct API call");
    }

    @Test
    void createModeBreadcrumbDiffers() {
        MenuPage edit = render(library("song-0"), PlaylistData.editor("Roadtrip", false, List.of()));
        MenuPage create = render(library("song-0"), PlaylistData.editor("Roadtrip", true, List.of()));
        assertTrue(edit.breadcrumb().contains("Edit"), "edit breadcrumb: " + edit.breadcrumb());
        assertTrue(create.breadcrumb().contains("Create"), "create breadcrumb: " + create.breadcrumb());
    }

    @Test
    void editModeAddsClearPlaylistButton() {
        MenuPage edit = render(library("song-0"), PlaylistData.editor("Roadtrip", false, List.of()));
        MenuPage create = render(library("song-0"), PlaylistData.editor("Roadtrip", true, List.of()));
        assertInstanceOf(MenuAction.ClearPlaylist.class, edit.actionAt(Slots.HEADER_CONTEXT_FIRST + 2),
                "edit mode offers Clear playlist");
        assertNull(create.actionAt(Slots.HEADER_CONTEXT_FIRST + 2), "create mode has no Clear playlist button");
    }

    @Test
    void emptyLibraryRendersEmptyStateWithCancelBack() {
        MenuPage page = render(SongsData.of(List.of(), Map.of(), null),
                PlaylistData.editor("Roadtrip", false, List.of()));
        assertEquals(PageState.EMPTY, page.state());
        assertInstanceOf(MenuAction.Cancel.class, page.actionAt(Slots.BACK));
    }

    @Test
    void loadingAndErrorStates() {
        assertEquals(PageState.LOADING, render(SongsData.provisioning(),
                PlaylistData.editor("Roadtrip", false, List.of())).state());
        MenuPage error = render(SongsData.error("boom"), PlaylistData.editor("Roadtrip", false, List.of()));
        assertEquals(PageState.ERROR, error.state());
        assertInstanceOf(MenuAction.Refresh.class, error.actionAt(Slots.PRIMARY));
    }

    @Test
    void paginatesAtTwentyOnePerPage() {
        MenuPage page = render(SongsData.of(names(30), Map.of(), null),
                PlaylistData.editor("Roadtrip", false, List.of()));
        assertEquals(2, page.pages());
        assertInstanceOf(MenuAction.NextPage.class, page.actionAt(Slots.PAGE_NEXT));
    }

    @Test
    void selectedCountReflectsEditorData() {
        MenuPage page = render(library("song-0", "song-1", "song-2"),
                PlaylistData.editor("Roadtrip", false, List.of("song-1")));
        assertTrue(page.slots().get(Slots.CONTEXT_FIRST).item().name().contains("1 selected"));
    }
}
