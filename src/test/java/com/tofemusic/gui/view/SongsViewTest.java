package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.Layer;
import com.tofemusic.model.Note;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;
import com.tofemusic.model.SongMetadata;
import com.tofemusic.model.TempoMap;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SongsViewTest {

    private static final int PAGE_SIZE = Slots.PAGE_SIZE;

    private final SongsView view = new SongsView();
    private final Messages messages = Messages.defaults();

    @Test
    void parentIsMain() {
        assertEquals("main", view.parentId());
    }

    @Test
    void idIsSongs() {
        assertEquals("songs", view.id());
    }

    @Test
    void breadcrumbContainsSongs() {
        MenuPage page = render(1, songsFor(names(3)));
        assertTrue(page.breadcrumb().contains("Songs"));
    }

    @Test
    void accentComesFromTheSharedRequest() {
        MenuPage page = render(1, songsFor(names(3)));
        assertEquals(0xFF55FFFF, page.accent());
    }

    @Test
    void contentPageFillsTheGrid() {
        MenuPage page = render(1, songsFor(names(40)));
        for (int i = 0; i < Slots.PAGE_SIZE; i++) {
            MenuSlot slot = page.slots().get(Slots.cardSlot(i));
            assertTrue(slot.item().name().contains("song-"),
                    "content card " + i + " should hold a song row");
        }
        assertFalse(hasSongRow(page, Slots.BAR_STATUS), "the transport bar is not a song row");
    }

    @Test
    void oversizedRequestedPageSizeIsSnappedToWholeRows() {
        ViewRequest request = new ViewRequest("songs", 1, null, 0L, 0xFF55FFFF, 24, Set.of(),
                songsFor(names(30)));
        assertEquals(18, request.pageSize(), "24 snaps down to two whole rows");

        MenuPage page = view.render(messages, request);
        assertEquals("song-11", page.slots().get(Slots.cardSlot(11)).item().name(),
                "card 11 still holds song 11");
    }

    @Test
    void fullLibraryCapsAtTheGridSize() {
        MenuPage page = render(1, songsFor(names(50)));
        int rowCount = 0;
        for (int i = 0; i < Slots.PAGE_SIZE; i++) {
            if (page.slots().get(Slots.cardSlot(i)).item().name().contains("song-")) {
                rowCount++;
            }
        }
        assertEquals(Slots.PAGE_SIZE, rowCount, "a full page shows exactly one song per grid card");
    }

    @Test
    void pagingControlsAtHeaderSlots() {
        MenuPage page = render(1, songsFor(names(40)));
        assertInstanceOf(MenuAction.PreviousPage.class, page.actionAt(Slots.PAGE_PREV));
        assertInstanceOf(MenuAction.NextPage.class, page.actionAt(Slots.PAGE_NEXT));
        assertNull(page.actionAt(Slots.PAGE_INDICATOR), "page indicator is display-only");
        assertTrue(page.slots().get(Slots.PAGE_INDICATOR).item().name().contains("Page"));
    }

    @Test
    void pageIndicatorShowsCurrentAndTotalPages() {
        MenuPage page = render(2, songsFor(names(80)));
        assertEquals(2, page.page());
        assertEquals(3, page.pages());
        String indicator = page.slots().get(Slots.PAGE_INDICATOR).item().name();
        assertTrue(indicator.contains("2") && indicator.contains("3"),
                "indicator should read Page 2/3, was: " + indicator);
    }

    @Test
    void nextPageNavigatesToFollowingPage() {
        MenuPage page = render(1, songsFor(names(50)));
        MenuSlot nextSlot = page.slots().get(Slots.PAGE_NEXT);
        assertInstanceOf(MenuAction.NextPage.class, nextSlot.action());
        assertTrue(nextSlot.item().name().contains("Next"));
    }

    @Test
    void previousPageNavigatesToEarlierPage() {
        MenuPage page = render(2, songsFor(names(50)));
        MenuSlot prevSlot = page.slots().get(Slots.PAGE_PREV);
        assertInstanceOf(MenuAction.PreviousPage.class, prevSlot.action());
        assertTrue(prevSlot.item().name().contains("Previous"));
    }

    @Test
    void requestedPageBeyondRangeClampsToLastPage() {
        MenuPage page = render(99, songsFor(names(80)));
        assertEquals(3, page.page(), "80 songs at 36/page clamp to page 3");
        assertEquals("song-72", page.slots().get(Slots.cardSlot(0)).item().name(),
                "clamped page starts at song-72");
    }

    @Test
    void requestedPageBelowOneClampsToFirstPage() {
        MenuPage page = render(0, songsFor(names(30)));
        assertEquals(1, page.page());
        assertEquals("song-0", page.slots().get(Slots.cardSlot(0)).item().name());
    }

    @Test
    void emptyLibraryRendersEmptyState() {
        MenuPage page = render(1, SongsData.of(List.of(), Map.of(), null));
        assertEquals(PageState.EMPTY, page.state());
        assertTrue(page.slots().get(Slots.centerSlot()).item().name().contains("No songs"));
        assertTrue(page.slots().get(Slots.centerSlot()).item().lore().stream().anyMatch(l -> l.contains("songs")),
                "empty state should explain the remedy");
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
        assertNull(page.actionAt(Slots.PRIMARY), "an empty library has no header verb");
    }

    @Test
    void loadingStateRendersLoadingPage() {
        MenuPage page = render(1, SongsData.provisioning());
        assertEquals(PageState.LOADING, page.state());
        assertTrue(page.slots().get(Slots.centerSlot()).item().name().contains("Loading"));
        assertNull(page.actionAt(Slots.PRIMARY), "loading page has no primary action");
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
    }

    @Test
    void errorStateShowsReasonAndRetry() {
        MenuPage page = render(1, SongsData.error("boom"));
        assertEquals(PageState.ERROR, page.state());
        assertTrue(page.slots().get(Slots.centerSlot()).item().name().contains("library"));
        assertTrue(page.slots().get(Slots.centerSlot()).item().lore().stream().anyMatch(l -> l.contains("boom")),
                "error page should show the failure reason");
        assertInstanceOf(MenuAction.Refresh.class, page.actionAt(Slots.PRIMARY),
                "error page primary should be Retry");
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
    }

    @Test
    void metadataRendersDurationAndNotes() {
        Map<String, Song> metadata = new HashMap<>();
        metadata.put("song-0", song("song-0", 1250, "smoke"));
        MenuPage page = render(1, SongsData.of(names(3), metadata, null));

        MenuSlot row = page.slots().get(Slots.cardSlot(0));
        assertTrue(row.item().lore().stream().anyMatch(l -> l.contains("2:05") && l.contains("1250")),
                "metadata should render as one combined line, got: " + row.item().lore());
    }

    @Test
    void missingMetadataRendersNameOnly() {
        MenuPage page = render(1, songsFor(names(3)));
        MenuSlot row = page.slots().get(Slots.cardSlot(0));
        assertEquals("song-0", row.item().name());
        assertFalse(row.item().lore().stream().anyMatch(l -> l.contains("Duration")),
                "a row without metadata should not show duration");
        assertTrue(row.item().lore().stream().anyMatch(l -> l.contains("play")),
                "every row keeps its gesture hint");
    }

    @Test
    void currentPlayingSongGlowsAndShowsIndicator() {
        Map<String, Song> metadata = new HashMap<>();
        metadata.put("song-1", song("song-1", 100, "smoke"));
        MenuPage page = render(1, SongsData.of(names(3), metadata, "song-1"));

        MenuSlot playing = page.slots().get(Slots.cardSlot(1));
        assertTrue(playing.item().icon().glowing(), "currently playing row should glow");
        assertTrue(playing.item().name().contains("\u25B6"), "playing row should carry a play marker");
    }

    @Test
    void nonPlayingSongsDoNotGlow() {
        Map<String, Song> metadata = new HashMap<>();
        metadata.put("song-2", song("song-2", 100, "smoke"));
        MenuPage page = render(1, SongsData.of(names(4), metadata, "song-2"));
        assertFalse(page.slots().get(Slots.cardSlot(0)).item().icon().glowing(),
                "row 0 is not playing and should not glow");
        assertFalse(page.slots().get(Slots.cardSlot(3)).item().icon().glowing(),
                "row 3 is not playing and should not glow");
        assertTrue(page.slots().get(Slots.cardSlot(2)).item().icon().glowing(),
                "row 2 matches the current song");
    }

    @Test
    void playingIndicatorUsesStableSongIdMatch() {
        Map<String, Song> metadata = new HashMap<>();
        metadata.put("other", song("other", 100, "smoke"));
        MenuPage page = render(1, SongsData.of(names(3), metadata, "other"));
        assertFalse(page.slots().get(Slots.cardSlot(0)).item().icon().glowing(),
                "current song 'other' is not on this page, so no row should glow");
    }

    @Test
    void transportAndSearchLiveInBarAndPrimary() {
        MenuPage page = render(1, songsFor(names(24)));
        assertInstanceOf(MenuAction.Repeat.class, page.actionAt(Slots.BAR_REPEAT));
        assertInstanceOf(MenuAction.Shuffle.class, page.actionAt(Slots.BAR_SHUFFLE));
        assertInstanceOf(MenuAction.Search.class, page.actionAt(Slots.PRIMARY));
        assertTrue(page.slots().get(Slots.BAR_REPEAT).item().name().contains("Repeat"));
        assertTrue(page.slots().get(Slots.BAR_SHUFFLE).item().name().contains("Random"));
        assertTrue(page.slots().get(Slots.PRIMARY).item().name().contains("Search"));
    }

    @Test
    void songRowClickCarriesPlaySongAction() {
        MenuPage page = render(1, songsFor(names(3)));
        MenuAction action = page.actionAt(Slots.cardSlot(2));
        assertInstanceOf(MenuAction.PlaySong.class, action);
        assertEquals("song-2", ((MenuAction.PlaySong) action).songName());
    }

    @Test
    void backAtSlotZero() {
        MenuPage page = render(1, songsFor(names(3)));
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
        assertTrue(page.hasBack());
    }

    @Test
    void closeLivesInThePlayerBar() {
        MenuPage page = render(1, songsFor(names(3)));
        assertInstanceOf(MenuAction.Close.class, page.actionAt(Slots.BAR_CLOSE));
        assertInstanceOf(MenuAction.Search.class, page.actionAt(Slots.PRIMARY),
                "the header primary is the search verb in the Songs screen");
    }

    @Test
    void headerAtSlotFourShowsSongsBreadcrumb() {
        MenuPage page = render(1, songsFor(names(3)));
        MenuSlot header = page.slots().get(Slots.TITLE);
        assertNotNull(header.item());
        assertTrue(header.item().name().contains("Songs"));
        assertNull(header.action(), "header is display-only");
    }

    @Test
    void allPagesRenderTheFullGrid() {
        for (SongsData data : List.of(songsFor(names(24)), SongsData.provisioning(),
                SongsData.of(List.of(), Map.of(), null), SongsData.error("x"))) {
            MenuPage page = render(1, data);
            assertEquals(Slots.SIZE, page.slots().size());
        }
    }

    @Test
    void iconKeyIsDeterministicAndStable() {
        String first = SongsView.iconKeyFor("bad-apple");
        assertEquals(first, SongsView.iconKeyFor("bad-apple"), "same song id must map to the same icon");
        assertTrue(first.startsWith("disc-"), "song icons come from the music-disc set: " + first);
        int index = Integer.parseInt(first.substring("disc-".length()));
        assertTrue(index >= 0 && index <= 11, "icon variant out of range: " + first);
    }

    @Test
    void iconKeysVaryAcrossSongIds() {
        Set<String> keys = Set.of(
                SongsView.iconKeyFor("alpha"),
                SongsView.iconKeyFor("beta"),
                SongsView.iconKeyFor("gamma"),
                SongsView.iconKeyFor("delta"),
                SongsView.iconKeyFor("epsilon"));
        assertTrue(keys.size() > 1, "distinct ids should not all share one icon: " + keys);
    }

    @Test
    void formatDurationFormatsMinutesAndSeconds() {
        assertEquals("0:00", SongsView.formatDuration(0));
        assertEquals("1:01", SongsView.formatDuration(61));
        assertEquals("2:05", SongsView.formatDuration(125.4));
        assertEquals("10:09", SongsView.formatDuration(609));
    }

    @Test
    void planPageOnlyRequestsMissingPageMetadata() {
        Map<String, Song> cached = new HashMap<>();
        cached.put("song-0", song("song-0", 100, "smoke"));
        cached.put("song-1", song("song-1", 100, "smoke"));
        SongsView.Provision plan = SongsView.planPage(names(5), 1, PAGE_SIZE, name -> java.util.Optional.ofNullable(cached.get(name)));

        assertEquals(5, plan.pageNames().size());
        assertEquals(List.of("song-2", "song-3", "song-4"), plan.toLoad(),
                "cached songs on the page are skipped; the rest are requested");
    }

    @Test
    void planPageRequestsNothingWhenEverythingIsCached() {
        Map<String, Song> cached = allCached(names(40));
        SongsView.Provision plan = SongsView.planPage(names(40), 1, PAGE_SIZE, name -> java.util.Optional.ofNullable(cached.get(name)));
        assertEquals(Slots.PAGE_SIZE, plan.pageNames().size());
        assertTrue(plan.toLoad().isEmpty(), "a fully cached page needs no loads");
    }

    @Test
    void planPageNeverRequestsOffPageSongs() {
        Map<String, Song> cached = new HashMap<>();
        SongsView.Provision plan = SongsView.planPage(names(50), 1, PAGE_SIZE, name -> java.util.Optional.ofNullable(cached.get(name)));
        assertEquals(Slots.PAGE_SIZE, plan.toLoad().size(), "only the visible page is requested");
        List<String> offPage = names(50).subList(Slots.PAGE_SIZE, 50);
        for (String loaded : plan.toLoad()) {
            assertFalse(offPage.contains(loaded), "off-page song " + loaded + " must never be requested");
        }
    }

    @Test
    void planPageClampsToLastPage() {
        SongsView.Provision plan = SongsView.planPage(names(80), 99, PAGE_SIZE, name -> java.util.Optional.empty());
        assertEquals(3, plan.page());
        assertEquals(3, plan.pages());
        assertEquals(8, plan.pageNames().size(), "the last page holds the final eight songs");
        assertEquals("song-72", plan.pageNames().get(0));
        assertEquals("song-79", plan.pageNames().get(7));
    }

    @Test
    void searchModeBreadcrumbContainsQuery() {
        MenuPage page = render(1, SongsData.of(names(3), Map.of(), null, "bad apple"));
        assertTrue(page.breadcrumb().contains("Search"), "breadcrumb should announce search mode");
        assertTrue(page.breadcrumb().contains("bad apple"), "breadcrumb should carry the query");
    }

    @Test
    void searchModeHeaderShowsSearchBreadcrumb() {
        MenuPage page = render(1, SongsData.of(names(3), Map.of(), null, "apple"));
        MenuSlot header = page.slots().get(Slots.TITLE);
        assertTrue(header.item().name().contains("Search"));
        assertTrue(header.item().name().contains("apple"));
    }

    @Test
    void searchModePutsClearOnThePrimary() {
        MenuPage page = render(1, SongsData.of(names(3), Map.of(), null, "apple"));
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK),
                "back always navigates to the parent");
        assertInstanceOf(MenuAction.ClearSearch.class, page.actionAt(Slots.PRIMARY));
        assertTrue(page.slots().get(Slots.BACK).item().name().contains("Back"));
    }

    @Test
    void normalModeKeepsSearchButton() {
        MenuPage page = render(1, songsFor(names(3)));
        assertInstanceOf(MenuAction.Search.class, page.actionAt(Slots.PRIMARY));
    }

    @Test
    void searchModeBackNavigatesToParent() {
        MenuPage page = render(1, SongsData.of(names(3), Map.of(), null, "apple"));
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
    }

    @Test
    void normalModeBackNavigatesToParent() {
        MenuPage page = render(1, songsFor(names(3)));
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
    }

    @Test
    void searchResultsRenderProvidedNames() {
        MenuPage page = render(1, SongsData.of(List.of("summer", "summer-breeze"), Map.of(), null, "summer"));
        assertEquals("summer", page.slots().get(Slots.cardSlot(0)).item().name());
        assertEquals("summer-breeze", page.slots().get(Slots.cardSlot(1)).item().name());
    }

    @Test
    void emptySearchResultsRenderEmptyStateWithQuery() {
        MenuPage page = render(1, SongsData.of(List.of(), Map.of(), null, "zzz"));
        assertEquals(PageState.EMPTY, page.state());
        assertTrue(page.slots().get(Slots.centerSlot()).item().name().contains("zzz"),
                "empty search should mention the query");
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
        assertInstanceOf(MenuAction.Search.class, page.actionAt(Slots.PRIMARY),
                "the empty search page offers a refine verb");
    }

    @Test
    void emptySearchResultsHaveNoDuplicateClearSearch() {
        MenuPage page = render(1, SongsData.of(List.of(), Map.of(), null, "zzz"));
        assertNull(page.actionAt(Slots.SECONDARY_FIRST),
                "clear search is not duplicated in the header secondaries");
    }

    @Test
    void searchModeEmptyHasSearchBreadcrumb() {
        MenuPage page = render(1, SongsData.of(List.of(), Map.of(), null, "zzz"));
        assertTrue(page.breadcrumb().contains("zzz"));
    }

    @Test
    void searchResultsStillPaginate() {
        MenuPage page = render(2, SongsData.of(names(80), Map.of(), null, "song"));
        assertEquals(2, page.page());
        assertEquals(3, page.pages());
        assertInstanceOf(MenuAction.NextPage.class, page.actionAt(Slots.PAGE_NEXT));
    }

    @Test
    void searchLoadingStateCarriesQueryBreadcrumb() {
        MenuPage page = render(1, SongsData.provisioning("apple"));
        assertEquals(PageState.LOADING, page.state());
        assertTrue(page.breadcrumb().contains("apple"));
    }

    @Test
    void favoriteSongCarriesMarkerAndGestureHint() {
        MenuPage page = render(1, songsFor(names(3), Set.of("song-1"), false, RepeatMode.NONE));
        MenuSlot row = page.slots().get(Slots.cardSlot(1));
        assertTrue(row.item().name().contains("\u2665"), "favorite row should carry a heart marker");
        assertTrue(row.item().lore().stream().anyMatch(l -> l.contains("favorite")),
                "the gesture hint mentions right-click to favorite");
    }

    @Test
    void nonFavoriteSongShowsToggleHint() {
        MenuPage page = render(1, songsFor(names(3), Set.of("song-1"), false, RepeatMode.NONE));
        MenuSlot row = page.slots().get(Slots.cardSlot(0));
        assertFalse(row.item().name().contains("\u2665"), "non-favorite row has no marker");
        assertTrue(row.item().lore().stream().anyMatch(l -> l.contains("favorite")),
                "non-favorite row should hint at right-click to favorite");
    }

    @Test
    void favoriteAndPlayingMarkersCombine() {
        Map<String, Song> metadata = new HashMap<>();
        metadata.put("song-0", song("song-0", 100, "smoke"));
        MenuPage page = render(1, SongsData.of(names(3), metadata, "song-0", null, Set.of("song-0"),
                false, RepeatMode.NONE));
        MenuSlot row = page.slots().get(Slots.cardSlot(0));
        assertTrue(row.item().name().contains("\u2665"), "favorite marker present");
        assertTrue(row.item().name().contains("\u25B6"), "playing marker present");
        assertTrue(row.item().icon().glowing());
    }

    @Test
    void favoritesModeBreadcrumbAnnouncesFavorites() {
        MenuPage page = render(1, songsFor(names(3), Set.of("song-0"), true, RepeatMode.NONE));
        assertTrue(page.breadcrumb().contains("Favorites"), "breadcrumb should announce favorites mode");
        assertTrue(page.slots().get(Slots.TITLE).item().name().contains("Favorites"));
    }

    @Test
    void favoritesModeEmptyStateHasDedicatedMessage() {
        MenuPage page = render(1, songsFor(List.of(), Set.of(), true, RepeatMode.NONE));
        assertEquals(PageState.EMPTY, page.state());
        assertTrue(page.slots().get(Slots.centerSlot()).item().name().contains("favorites"),
                "empty favorites should have its own message");
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
        assertNull(page.actionAt(Slots.PRIMARY), "the empty favorites page has no header verb");
    }

    @Test
    void favoritesModeStillRendersPlaySongActions() {
        MenuPage page = render(1, songsFor(names(3), Set.of("song-0", "song-1"), true, RepeatMode.NONE));
        assertInstanceOf(MenuAction.PlaySong.class, page.actionAt(Slots.cardSlot(0)));
        assertInstanceOf(MenuAction.PlaySong.class, page.actionAt(Slots.cardSlot(1)));
        assertInstanceOf(MenuAction.PlaySong.class, page.actionAt(Slots.cardSlot(2)),
                "non-favorites still playable in full view");
    }

    @Test
    void favoritesLoadingStateCarriesFavoritesBreadcrumb() {
        MenuPage page = render(1, SongsData.provisioning(null, true));
        assertEquals(PageState.LOADING, page.state());
        assertTrue(page.breadcrumb().contains("Favorites"));
    }

    private MenuPage render(int page, SongsData songs) {
        ViewRequest request = new ViewRequest("songs", page, null, 0L, 0xFF55FFFF, PAGE_SIZE, Set.of(), songs);
        return view.render(messages, request);
    }

    private static SongsData songsFor(List<String> names, Set<String> favorites, boolean favoritesOnly,
                                      RepeatMode repeat) {
        return SongsData.of(names, Map.of(), null, null, favorites, favoritesOnly, repeat);
    }

    private static List<String> names(int count) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            out.add("song-" + i);
        }
        return out;
    }

    private static SongsData songsFor(List<String> names) {
        return SongsData.of(names, Map.of(), null);
    }

    private static Map<String, Song> allCached(List<String> names) {
        Map<String, Song> cached = new HashMap<>();
        for (String name : names) {
            cached.put(name, song(name, 100, "smoke"));
        }
        return cached;
    }

    private static Song song(String id, int lengthTicks, String author) {
        List<Note> notes = new ArrayList<>();
        for (int t = 0; t < lengthTicks; t++) {
            notes.add(new Note(0, 45, 0, 1.0f, 0.0f, t));
        }
        Layer layer = new Layer("melody", 1.0f, 0.0f, notes);
        SongMetadata meta = new SongMetadata("", author, "", "", 10, 4, false, 0, 0, 5);
        return new Song(id, meta, TempoMap.constant(10), lengthTicks, List.of(layer), List.of());
    }

    private static boolean hasSongRow(MenuPage page, int slot) {
        MenuItem item = page.slots().get(slot).item();
        return item.name().contains("song-");
    }
}
