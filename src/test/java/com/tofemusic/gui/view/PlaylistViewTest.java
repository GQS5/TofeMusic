package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.Song;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaylistViewTest {

    private final PlaylistView view = new PlaylistView();
    private final Messages messages = Messages.defaults();

    private MenuPage render(PlaylistData data) {
        return view.render(messages, new ViewRequest("playlist", 1, null, 0L, 0xFF55FFFF, Slots.PAGE_SIZE,
                Set.of(), SongsData.empty(), data, null));
    }

    private static PlaylistData content(String name, List<String> songs, PlaylistRepeat repeat,
                                        boolean shuffle, String currentSong, boolean playing) {
        Map<String, Song> metadata = new HashMap<>();
        for (String song : songs) {
            metadata.put(song, null);
        }
        return PlaylistData.playlist(name, songs, repeat, shuffle, metadata, currentSong, playing,
                playing ? 0 : -1);
    }

    private static List<String> names(int count) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            out.add("song-" + i);
        }
        return out;
    }

    @Test
    void idAndParent() {
        assertEquals("playlist", view.id());
        assertEquals("playlists", view.parentId());
    }

    @Test
    void breadcrumbShowsPlaylistName() {
        MenuPage page = render(content("Roadtrip", names(2), PlaylistRepeat.NONE, false, null, false));
        assertTrue(page.breadcrumb().contains("Roadtrip"));
        assertTrue(page.slots().get(Slots.HEADER).item().name().contains("Roadtrip"));
    }

    @Test
    void rowsShowPositionNumberAndSongName() {
        MenuPage page = render(content("Roadtrip", List.of("song-0", "song-1"), PlaylistRepeat.NONE, false, null, false));
        assertTrue(page.slots().get(Slots.cardSlot(0)).item().name().contains("1."),
                "row one carries its position, got: " + page.slots().get(Slots.cardSlot(0)).item().name());
        assertTrue(page.slots().get(Slots.cardSlot(0)).item().name().contains("song-0"));
        assertTrue(page.slots().get(Slots.cardSlot(1)).item().name().contains("2."));
        assertTrue(page.slots().get(Slots.cardSlot(1)).item().name().contains("song-1"));
    }

    @Test
    void statusAndTransportLiveInContextAndBar() {
        MenuPage page = render(content("Roadtrip", names(2), PlaylistRepeat.ALL, false, null, false));
        assertInstanceOf(MenuAction.Repeat.class, page.actionAt(Slots.BAR_REPEAT));
        assertInstanceOf(MenuAction.Shuffle.class, page.actionAt(Slots.BAR_SHUFFLE));
        assertNull(page.actionAt(Slots.CONTEXT_FIRST), "status is display-only");
        assertTrue(page.slots().get(Slots.CONTEXT_FIRST).item().name().contains("Status"));
    }

    @Test
    void statusShowsStoppedCountWhenNotPlaying() {
        MenuPage page = render(content("Roadtrip", names(3), PlaylistRepeat.NONE, false, null, false));
        String lore = String.join(" ", page.slots().get(Slots.CONTEXT_FIRST).item().lore());
        assertTrue(lore.contains("3") && lore.contains("songs"), "stopped status shows the count: " + lore);
    }

    @Test
    void statusShowsPlayingSongAndPositionWhenActive() {
        MenuPage page = render(content("Roadtrip", names(5), PlaylistRepeat.NONE, false, "song-1", true));
        String lore = String.join(" ", page.slots().get(Slots.CONTEXT_FIRST).item().lore());
        assertTrue(lore.contains("Playing"), "active status says playing: " + lore);
        assertTrue(lore.contains("song-1"), "active status names the current song: " + lore);
    }

    @Test
    void primaryTogglesBetweenPlayAndStop() {
        MenuPage notPlaying = render(content("Roadtrip", names(1), PlaylistRepeat.NONE, false, null, false));
        assertInstanceOf(MenuAction.PlayPlaylist.class, notPlaying.actionAt(Slots.PRIMARY));
        assertTrue(notPlaying.slots().get(Slots.PRIMARY).item().name().contains("Play"));

        MenuPage playing = render(content("Roadtrip", names(1), PlaylistRepeat.NONE, false, "song-0", true));
        assertInstanceOf(MenuAction.StopPlaylist.class, playing.actionAt(Slots.PRIMARY));
        assertTrue(playing.slots().get(Slots.PRIMARY).item().name().contains("Stop"));
    }

    @Test
    void headerLeftClusterHasEditRenameDelete() {
        MenuPage page = render(content("Roadtrip", names(2), PlaylistRepeat.NONE, false, null, false));
        assertInstanceOf(MenuAction.EditPlaylist.class, page.actionAt(Slots.HEADER_CONTEXT_FIRST));
        assertEquals("Roadtrip", ((MenuAction.EditPlaylist) page.actionAt(Slots.HEADER_CONTEXT_FIRST)).name());
        assertInstanceOf(MenuAction.RenamePlaylist.class, page.actionAt(Slots.HEADER_CONTEXT_FIRST + 1));
        assertEquals("Roadtrip", ((MenuAction.RenamePlaylist) page.actionAt(Slots.HEADER_CONTEXT_FIRST + 1)).name());
        assertInstanceOf(MenuAction.DeletePlaylist.class, page.actionAt(Slots.HEADER_CONTEXT_FIRST + 2));
        assertEquals("Roadtrip", ((MenuAction.DeletePlaylist) page.actionAt(Slots.HEADER_CONTEXT_FIRST + 2)).name());
    }

    @Test
    void pagingControlsInHeader() {
        MenuPage page = render(content("Roadtrip", names(30), PlaylistRepeat.NONE, false, null, false));
        assertInstanceOf(MenuAction.PreviousPage.class, page.actionAt(Slots.PAGE_PREV));
        assertInstanceOf(MenuAction.NextPage.class, page.actionAt(Slots.PAGE_NEXT));
        assertTrue(page.slots().get(Slots.CURRENT_PAGE).item().name().contains("1"),
                "indicator shows the current page");
        assertTrue(page.slots().get(Slots.CURRENT_PAGE).item().name().contains("3"),
                "indicator shows the page total");
        assertEquals(3, page.pages(), "30 songs at 12/page");
    }

    @Test
    void currentTrackGlowsAndCarriesMarker() {
        MenuPage page = render(content("Roadtrip", names(3), PlaylistRepeat.NONE, false, "song-1", true));
        assertTrue(page.slots().get(Slots.cardSlot(1)).item().icon().glowing(), "current song row glows");
        assertTrue(page.slots().get(Slots.cardSlot(1)).item().name().contains("\u25B6"), "current row carries a play marker");
        assertTrue(!page.slots().get(Slots.cardSlot(0)).item().icon().glowing(), "non-current rows do not glow");
    }

    @Test
    void emptyPlaylistRendersEmptyStateWithEditRemedy() {
        MenuPage page = render(PlaylistData.playlist("Roadtrip", List.of(), PlaylistRepeat.NONE, false,
                Map.of(), null, false, -1));
        assertEquals(PageState.EMPTY, page.state());
        assertTrue(page.slots().get(Slots.cardSlot(0)).item().name().contains("Empty playlist"));
        assertInstanceOf(MenuAction.EditPlaylist.class, page.actionAt(Slots.PRIMARY),
                "empty playlist primary is Edit");
    }

    @Test
    void loadingAndErrorStates() {
        assertEquals(PageState.LOADING, render(PlaylistData.playlistLoading("Roadtrip")).state());
        MenuPage error = render(PlaylistData.playlistError("Roadtrip", "boom"));
        assertEquals(PageState.ERROR, error.state());
        assertTrue(error.slots().get(Slots.cardSlot(0)).item().lore().stream().anyMatch(l -> l.contains("boom")));
        assertInstanceOf(MenuAction.Refresh.class, error.actionAt(Slots.PRIMARY));
    }

    @Test
    void errorStateIsNullSafeWhenPlaylistSnapshotIsMissing() {
        MenuPage page = render(PlaylistData.playlistError(null, "boom"));

        assertEquals(PageState.ERROR, page.state());
        assertTrue(page.breadcrumb().contains("Playlist"));
    }

    @Test
    void metadataRendersDurationAndNotes() {
        Map<String, Song> metadata = new HashMap<>();
        metadata.put("song-0", song("song-0", 1250));
        MenuPage page = render(PlaylistData.playlist("Roadtrip", List.of("song-0"), PlaylistRepeat.NONE,
                false, metadata, null, false, -1));
        MenuSlot row = page.slots().get(Slots.cardSlot(0));
        assertTrue(row.item().lore().stream().anyMatch(l -> l.contains("2:05") && l.contains("1250")),
                "metadata renders as one combined line: " + row.item().lore());
    }

    @Test
    void backAtSlotZero() {
        MenuPage page = render(content("Roadtrip", names(1), PlaylistRepeat.NONE, false, null, false));
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
        assertTrue(page.hasBack());
    }

    private static Song song(String id, int lengthTicks) {
        return SongsViewTestHelper.song(id, lengthTicks);
    }
}
