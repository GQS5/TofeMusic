package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.Song;
import com.tofemusic.test.TestText;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SongsViewTest {

    private final SongsView view = new SongsView();
    private final Messages messages = Messages.defaults();

    private MenuPage render(SongsData data) {
        return render(data, 1);
    }

    private MenuPage render(SongsData data, int page) {
        return view.render(messages, new ViewRequest("songs", page, 36, Set.of(), data));
    }

    @Test
    void contentPageListsTheVisiblePageWithMarkers() {
        Map<String, Song> metadata = Map.of("a", SongsViewTestHelper.song("a", 20));
        SongsData data = SongsData.of(List.of("a", "b", "c"), metadata, "b", Set.of("c"), false);
        MenuPage page = render(data);

        assertEquals(PageState.CONTENT, page.state());
        assertEquals("songs", page.id());
        assertEquals("main", page.parentId());
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));

        assertEquals("a", page.slots().get(Slots.cardSlot(0)).item().name());
        assertTrue(page.slots().get(Slots.cardSlot(1)).item().name().contains("b"));
        assertTrue(page.slots().get(Slots.cardSlot(1)).item().name().contains("▶"),
                "the playing song carries the play marker");
        assertTrue(page.slots().get(Slots.cardSlot(2)).item().name().contains("♥"),
                "a favorite carries the heart marker");
        assertInstanceOf(MenuAction.PlaySong.class, page.actionAt(Slots.cardSlot(0)));
    }

    @Test
    void songRowsShowMetadataAndTheClickHint() {
        Map<String, Song> metadata = Map.of("a", SongsViewTestHelper.song("a", 20));
        MenuPage page = render(SongsData.of(List.of("a"), metadata, null));
        List<String> lore = page.slots().get(Slots.cardSlot(0)).item().lore();
        String joined = String.join(" ", lore);
        assertTrue(joined.contains("smoke"), "artist line: " + joined);
        assertTrue(joined.contains("0:02"), "duration line: " + joined);
        assertTrue(joined.contains("notes"), "notes line: " + joined);
        assertTrue(joined.contains("Left-click"), "rows explain the click: " + joined);
    }

    @Test
    void rowsWithoutMetadataExplainTheWait() {
        MenuPage page = render(SongsData.of(List.of("a"), Map.of(), null));
        String joined = String.join(" ", page.slots().get(Slots.cardSlot(0)).item().lore());
        assertTrue(joined.contains("Loading details"), joined);
    }

    @Test
    void loadingStateShowsTheLoadingCard() {
        MenuPage page = render(SongsData.provisioning());
        assertEquals(PageState.LOADING, page.state());
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
    }

    @Test
    void emptyLibraryExplainsWhereSongsToPut() {
        MenuPage page = render(SongsData.of(List.of(), Map.of(), null));
        assertEquals(PageState.EMPTY, page.state());
        String joined = String.join(" ", page.slots().get(Slots.centerSlot()).item().lore());
        assertTrue(joined.contains(".nbs"), joined);
    }

    @Test
    void favoritesModeHasItsOwnBreadcrumbAndEmptyText() {
        MenuPage empty = render(SongsData.of(List.of(), Map.of(), null, Set.of(), true));
        assertEquals(PageState.EMPTY, empty.state());
        assertTrue(TestText.plain(empty.breadcrumb()).contains("Favorites"), empty.breadcrumb());
        String joined = String.join(" ", empty.slots().get(Slots.centerSlot()).item().lore());
        assertTrue(joined.contains("Right-click"), joined);

        MenuPage content = render(SongsData.of(List.of("a"), Map.of(), null, Set.of("a"), true));
        assertTrue(TestText.plain(content.breadcrumb()).contains("Favorites"), content.breadcrumb());
    }

    @Test
    void errorStateOffersRetry() {
        MenuPage page = render(SongsData.error("boom"));
        assertEquals(PageState.ERROR, page.state());
        assertInstanceOf(MenuAction.Refresh.class, page.actionAt(Slots.PRIMARY));
        String joined = String.join(" ", page.slots().get(Slots.centerSlot()).item().lore());
        assertTrue(joined.contains("boom"), joined);
    }

    @Test
    void longLibrariesPageThroughTheSharedBand() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < 80; i++) {
            names.add("song-" + i);
        }
        MenuPage page = render(SongsData.of(names, Map.of(), null));

        assertEquals(3, page.pages());
        assertInstanceOf(MenuAction.PreviousPage.class, page.actionAt(Slots.PAGE_PREV));
        assertInstanceOf(MenuAction.NextPage.class, page.actionAt(Slots.PAGE_NEXT));
        assertNotNull(page.slots().get(Slots.PAGE_INDICATOR).item());
    }

    @Test
    void planPageOnlyLoadsTheVisiblePageAndClamps() {
        List<String> library = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            library.add("song-" + i);
        }
        Song cached = SongsViewTestHelper.song("song-5", 10);
        SongsView.Provision provision = SongsView.planPage(library, 2, 4,
                name -> "song-5".equals(name) ? Optional.of(cached) : Optional.empty());

        assertEquals(2, provision.page());
        assertEquals(3, provision.pages());
        assertEquals(List.of("song-4", "song-5", "song-6", "song-7"), provision.pageNames());
        assertEquals(List.of("song-4", "song-6", "song-7"), provision.toLoad(),
                "already-cached songs are not reloaded");

        SongsView.Provision clamped = SongsView.planPage(library, 99, 4, name -> Optional.empty());
        assertEquals(3, clamped.page(), "out-of-range pages clamp to the last page");
    }

    @Test
    void iconKeyIsStableAndWithinTheDiscVariants() {
        String key = SongsView.iconKeyFor("bad-apple");
        assertEquals(key, SongsView.iconKeyFor("bad-apple"));
        assertTrue(key.startsWith("disc-"), key);
        int variant = Integer.parseInt(key.substring("disc-".length()));
        assertTrue(variant >= 0 && variant < 12, key);
    }

    @Test
    void durationFormatsAsMinutesAndSeconds() {
        assertEquals("0:00", SongsView.formatDuration(0));
        assertEquals("1:05", SongsView.formatDuration(65));
        assertEquals("2:05", SongsView.formatDuration(125));
        assertEquals("0:07", SongsView.formatDuration(7.4));
    }

    @Test
    void renderedTextHasNoRawFormattingCodes() {
        Map<String, Song> metadata = new HashMap<>();
        metadata.put("a", SongsViewTestHelper.song("a", 20));
        for (MenuPage page : List.of(
                render(SongsData.of(List.of("a", "b"), metadata, "a", Set.of("b"), false)),
                render(SongsData.provisioning()),
                render(SongsData.of(List.of(), Map.of(), null)),
                render(SongsData.error("boom")))) {
            for (MenuSlot slot : page.slots()) {
                assertClean(slot.item().name());
                for (String line : slot.item().lore()) {
                    assertClean(line);
                }
            }
        }
    }

    private static void assertClean(String text) {
        assertFalse(text.contains("&"), "raw legacy code in: " + text);
        assertFalse(text.contains("<"), "raw MiniMessage tag in: " + text);
    }
}
