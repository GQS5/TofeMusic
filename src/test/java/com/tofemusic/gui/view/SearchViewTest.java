package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchViewTest {

    private final SearchView view = new SearchView();
    private final Messages messages = Messages.defaults();

    private static ViewRequest request(SongsData songs) {
        return new ViewRequest("search", 1, null, 0L, 0xFF55FFFF, Slots.PAGE_SIZE, Set.of(), songs,
                PlaylistData.empty(), null, StatsData.empty(), SettingsData.empty());
    }

    @Test
    void hubShowsPromptAndCategories() {
        MenuPage page = view.render(messages, request(SongsData.empty()));
        assertEquals(PageState.CONTENT, page.state());
        assertInstanceOf(MenuAction.Search.class, page.actionAt(Slots.PRIMARY));
        assertTrue(page.slots().get(Slots.cardSlot(0)).item().name().contains("Search the library"));
    }

    @Test
    void searchResultsRenderPlayableRows() {
        Song song = TestSongs.syntheticSong("bad apple", 120, 10.0);
        SongsData songs = SongsData.of(List.of("bad apple"), Map.of("bad apple", song), "bad apple", "bad",
                Set.of("bad apple"), false, RepeatMode.NONE);
        MenuPage page = view.render(messages, request(songs));

        assertEquals(PageState.CONTENT, page.state());
        assertInstanceOf(MenuAction.ClearSearch.class, page.actionAt(Slots.PRIMARY));
        assertInstanceOf(MenuAction.PlaySong.class, page.actionAt(Slots.cardSlot(0)));
        assertTrue(page.slots().get(Slots.cardSlot(0)).item().name().contains("bad apple"));
    }

    @Test
    void emptyResultsOfferClearSearch() {
        SongsData songs = SongsData.of(List.of(), Map.of(), null, "zzz", Set.of(), false, RepeatMode.NONE);
        MenuPage page = view.render(messages, request(songs));

        assertEquals(PageState.EMPTY, page.state());
        assertInstanceOf(MenuAction.ClearSearch.class, page.actionAt(Slots.PRIMARY));
        assertTrue(page.slots().get(Slots.cardSlot(0)).item().name().contains("No matches"));
    }
}
