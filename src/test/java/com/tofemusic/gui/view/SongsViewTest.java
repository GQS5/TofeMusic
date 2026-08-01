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

    private static final int PAGE_SIZE = 24;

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
    void fixedBlueAccent() {
        MenuPage page = render(1, songsFor(names(3)));
        assertEquals(0xFF5555FF, page.accent());
    }

    @Test
    void contentPageHoldsTwentyFourSongs() {
        MenuPage page = render(1, songsFor(names(24)));
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            MenuSlot slot = page.slots().get(i);
            assertTrue(slot.item().name().contains("song-"),
                    "content slot " + i + " should hold a song row");
        }
        assertFalse(hasSongRow(page, 24), "slot 24 is context strip, not a song row");
    }

    @Test
    void fullLibraryCapsAtTwentyFourRowsPerPage() {
        MenuPage page = render(1, songsFor(names(30)));
        int rowCount = 0;
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            if (page.slots().get(i).item().name().contains("song-")) {
                rowCount++;
            }
        }
        assertEquals(24, rowCount, "page 1 of 30 songs should show exactly 24 rows");
    }

    @Test
    void pagingControlsAtSlots282935() {
        MenuPage page = render(1, songsFor(names(40)));
        assertInstanceOf(MenuAction.PreviousPage.class, page.actionAt(Slots.PREV));
        assertInstanceOf(MenuAction.NextPage.class, page.actionAt(Slots.NEXT));
        assertNull(page.actionAt(Slots.PAGE_INDICATOR), "page indicator is display-only");
        assertTrue(page.slots().get(Slots.PAGE_INDICATOR).item().name().contains("Page"));
    }

    @Test
    void pageIndicatorShowsCurrentAndTotalPages() {
        MenuPage page = render(2, songsFor(names(50)));
        assertEquals(2, page.page());
        assertEquals(3, page.pages());
        String indicator = page.slots().get(Slots.PAGE_INDICATOR).item().name();
        assertTrue(indicator.contains("2") && indicator.contains("3"),
                "indicator should read Page 2/3, was: " + indicator);
    }

    @Test
    void nextPageNavigatesToFollowingPage() {
        MenuPage page = render(1, songsFor(names(50)));
        MenuSlot nextSlot = page.slots().get(Slots.NEXT);
        assertInstanceOf(MenuAction.NextPage.class, nextSlot.action());
        assertTrue(nextSlot.item().name().contains("Next"));
    }

    @Test
    void previousPageNavigatesToEarlierPage() {
        MenuPage page = render(2, songsFor(names(50)));
        MenuSlot prevSlot = page.slots().get(Slots.PREV);
        assertInstanceOf(MenuAction.PreviousPage.class, prevSlot.action());
        assertTrue(prevSlot.item().name().contains("Previous"));
    }

    @Test
    void requestedPageBeyondRangeClampsToLastPage() {
        MenuPage page = render(99, songsFor(names(30)));
        assertEquals(2, page.page(), "30 songs at 24/page clamp to page 2");
        assertEquals("song-24", page.slots().get(0).item().name(), "clamped page starts at song-24");
    }

    @Test
    void requestedPageBelowOneClampsToFirstPage() {
        MenuPage page = render(0, songsFor(names(30)));
        assertEquals(1, page.page());
        assertEquals("song-0", page.slots().get(0).item().name());
    }

    @Test
    void emptyLibraryRendersEmptyState() {
        MenuPage page = render(1, SongsData.of(List.of(), Map.of(), null));
        assertEquals(PageState.EMPTY, page.state());
        assertTrue(page.slots().get(0).item().name().contains("No songs"));
        assertTrue(page.slots().get(0).item().lore().stream().anyMatch(l -> l.contains("songs")),
                "empty state should explain the remedy");
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
        assertInstanceOf(MenuAction.Close.class, page.actionAt(Slots.PRIMARY));
    }

    @Test
    void loadingStateRendersLoadingPage() {
        MenuPage page = render(1, SongsData.provisioning());
        assertEquals(PageState.LOADING, page.state());
        assertTrue(page.slots().get(0).item().name().contains("Loading"));
        assertNull(page.actionAt(Slots.PRIMARY), "loading page has no primary action");
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
    }

    @Test
    void errorStateShowsReasonAndRetry() {
        MenuPage page = render(1, SongsData.error("boom"));
        assertEquals(PageState.ERROR, page.state());
        assertTrue(page.slots().get(0).item().name().contains("library"));
        assertTrue(page.slots().get(0).item().lore().stream().anyMatch(l -> l.contains("boom")),
                "error page should show the failure reason");
        assertInstanceOf(MenuAction.Refresh.class, page.actionAt(Slots.PRIMARY),
                "error page primary should be Retry");
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
    }

    @Test
    void metadataRendersDurationNotesAndAuthor() {
        Map<String, Song> metadata = new HashMap<>();
        metadata.put("song-0", song("song-0", 1250, "smoke"));
        MenuPage page = render(1, SongsData.of(names(3), metadata, null));

        MenuSlot row = page.slots().get(0);
        assertTrue(row.item().lore().stream().anyMatch(l -> l.contains("Duration") && l.contains("2:05")),
                "duration should render as m:ss, got: " + row.item().lore());
        assertTrue(row.item().lore().stream().anyMatch(l -> l.contains("Notes") && l.contains("1250")),
                "note count should render, got: " + row.item().lore());
        assertTrue(row.item().lore().stream().anyMatch(l -> l.contains("Author") && l.contains("smoke")),
                "author should render when present, got: " + row.item().lore());
    }

    @Test
    void missingMetadataRendersNameOnly() {
        MenuPage page = render(1, songsFor(names(3)));
        MenuSlot row = page.slots().get(0);
        assertEquals("song-0", row.item().name());
        assertFalse(row.item().lore().stream().anyMatch(l -> l.contains("Duration")),
                "a row without metadata should not show duration");
        assertTrue(row.item().lore().stream().anyMatch(l -> l.contains("play")),
                "every row keeps its play hint");
    }

    @Test
    void currentPlayingSongGlowsAndShowsIndicator() {
        Map<String, Song> metadata = new HashMap<>();
        metadata.put("song-1", song("song-1", 100, "smoke"));
        MenuPage page = render(1, SongsData.of(names(3), metadata, "song-1"));

        MenuSlot playing = page.slots().get(1);
        assertTrue(playing.item().icon().glowing(), "currently playing row should glow");
        assertTrue(playing.item().name().contains("\u25B6"), "playing row should carry a play marker");
        assertTrue(playing.item().lore().stream().anyMatch(l -> l.contains("playing")),
                "playing row should carry a now-playing lore line");
    }

    @Test
    void nonPlayingSongsDoNotGlow() {
        Map<String, Song> metadata = new HashMap<>();
        metadata.put("song-2", song("song-2", 100, "smoke"));
        MenuPage page = render(1, SongsData.of(names(4), metadata, "song-2"));
        assertFalse(page.slots().get(0).item().icon().glowing(), "row 0 is not playing and should not glow");
        assertFalse(page.slots().get(3).item().icon().glowing(), "row 3 is not playing and should not glow");
        assertTrue(page.slots().get(2).item().icon().glowing(), "row 2 matches the current song");
    }

    @Test
    void playingIndicatorUsesStableSongIdMatch() {
        Map<String, Song> metadata = new HashMap<>();
        metadata.put("other", song("other", 100, "smoke"));
        MenuPage page = render(1, SongsData.of(names(3), metadata, "other"));
        assertFalse(page.slots().get(0).item().icon().glowing(),
                "current song 'other' is not on this page, so no row should glow");
    }

    @Test
    void repeatShuffleSearchAtSlots242526() {
        MenuPage page = render(1, songsFor(names(24)));
        assertInstanceOf(MenuAction.Repeat.class, page.actionAt(24));
        assertInstanceOf(MenuAction.Shuffle.class, page.actionAt(25));
        assertInstanceOf(MenuAction.Search.class, page.actionAt(26));
        assertTrue(page.slots().get(24).item().name().contains("Repeat"));
        assertTrue(page.slots().get(25).item().name().contains("Shuffle"));
        assertTrue(page.slots().get(26).item().name().contains("Search"));
    }

    @Test
    void songRowClickCarriesPlaySongAction() {
        MenuPage page = render(1, songsFor(names(3)));
        MenuAction action = page.actionAt(2);
        assertInstanceOf(MenuAction.PlaySong.class, action);
        assertEquals("song-2", ((MenuAction.PlaySong) action).songName());
    }

    @Test
    void backAtSlot27() {
        MenuPage page = render(1, songsFor(names(3)));
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
        assertTrue(page.hasBack());
    }

    @Test
    void closeAtSlot31() {
        MenuPage page = render(1, songsFor(names(3)));
        assertInstanceOf(MenuAction.Close.class, page.actionAt(Slots.PRIMARY));
    }

    @Test
    void headerAtSlot30ShowsSongsBreadcrumb() {
        MenuPage page = render(1, songsFor(names(3)));
        MenuSlot header = page.slots().get(Slots.HEADER);
        assertNotNull(header.item());
        assertTrue(header.item().name().contains("Songs"));
        assertNull(header.action(), "header is display-only");
    }

    @Test
    void allPagesRenderThirtySixSlots() {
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
        Map<String, Song> cached = allCached(names(24));
        SongsView.Provision plan = SongsView.planPage(names(24), 1, PAGE_SIZE, name -> java.util.Optional.ofNullable(cached.get(name)));
        assertEquals(24, plan.pageNames().size());
        assertTrue(plan.toLoad().isEmpty(), "a fully cached page needs no loads");
    }

    @Test
    void planPageNeverRequestsOffPageSongs() {
        Map<String, Song> cached = new HashMap<>();
        SongsView.Provision plan = SongsView.planPage(names(50), 1, PAGE_SIZE, name -> java.util.Optional.ofNullable(cached.get(name)));
        assertEquals(24, plan.toLoad().size(), "only the visible page is requested");
        List<String> offPage = names(50).subList(24, 50);
        for (String loaded : plan.toLoad()) {
            assertFalse(offPage.contains(loaded), "off-page song " + loaded + " must never be requested");
        }
    }

    @Test
    void planPageClampsToLastPage() {
        SongsView.Provision plan = SongsView.planPage(names(30), 99, PAGE_SIZE, name -> java.util.Optional.empty());
        assertEquals(2, plan.page());
        assertEquals(2, plan.pages());
        assertEquals(List.of("song-24", "song-25", "song-26", "song-27", "song-28", "song-29"), plan.pageNames());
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
        MenuSlot header = page.slots().get(Slots.HEADER);
        assertTrue(header.item().name().contains("Search"));
        assertTrue(header.item().name().contains("apple"));
    }

    @Test
    void searchModeReplacesSearchButtonWithClearSearch() {
        MenuPage page = render(1, SongsData.of(names(3), Map.of(), null, "apple"));
        assertInstanceOf(MenuAction.ClearSearch.class, page.actionAt(26));
        assertTrue(page.slots().get(26).item().name().contains("Clear"));
    }

    @Test
    void normalModeKeepsSearchButton() {
        MenuPage page = render(1, songsFor(names(3)));
        assertInstanceOf(MenuAction.Search.class, page.actionAt(26));
    }

    @Test
    void searchModeBackClearsSearchInsteadOfNavigating() {
        MenuPage page = render(1, SongsData.of(names(3), Map.of(), null, "apple"));
        assertInstanceOf(MenuAction.ClearSearch.class, page.actionAt(Slots.BACK));
    }

    @Test
    void normalModeBackNavigatesToParent() {
        MenuPage page = render(1, songsFor(names(3)));
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
    }

    @Test
    void searchResultsRenderProvidedNames() {
        MenuPage page = render(1, SongsData.of(List.of("summer", "summer-breeze"), Map.of(), null, "summer"));
        assertEquals("summer", page.slots().get(0).item().name());
        assertEquals("summer-breeze", page.slots().get(1).item().name());
    }

    @Test
    void emptySearchResultsRenderEmptyStateWithQuery() {
        MenuPage page = render(1, SongsData.of(List.of(), Map.of(), null, "zzz"));
        assertEquals(PageState.EMPTY, page.state());
        assertTrue(page.slots().get(0).item().name().contains("zzz"),
                "empty search should mention the query");
        assertInstanceOf(MenuAction.ClearSearch.class, page.actionAt(Slots.BACK));
        assertInstanceOf(MenuAction.ClearSearch.class, page.actionAt(26));
    }

    @Test
    void emptySearchResultsKeepClosePrimary() {
        MenuPage page = render(1, SongsData.of(List.of(), Map.of(), null, "zzz"));
        assertInstanceOf(MenuAction.Close.class, page.actionAt(Slots.PRIMARY));
    }

    @Test
    void searchModeEmptyHasSearchBreadcrumb() {
        MenuPage page = render(1, SongsData.of(List.of(), Map.of(), null, "zzz"));
        assertTrue(page.breadcrumb().contains("zzz"));
    }

    @Test
    void searchResultsStillPaginate() {
        MenuPage page = render(2, SongsData.of(names(30), Map.of(), null, "song"));
        assertEquals(2, page.page());
        assertEquals(2, page.pages());
        assertInstanceOf(MenuAction.NextPage.class, page.actionAt(Slots.NEXT));
    }

    @Test
    void searchLoadingStateCarriesQueryBreadcrumb() {
        MenuPage page = render(1, SongsData.provisioning("apple"));
        assertEquals(PageState.LOADING, page.state());
        assertTrue(page.breadcrumb().contains("apple"));
    }

    @Test
    void favoriteSongCarriesMarkerAndLore() {
        MenuPage page = render(1, songsFor(names(3), Set.of("song-1"), false, RepeatMode.NONE));
        MenuSlot row = page.slots().get(1);
        assertTrue(row.item().name().contains("\u2665"), "favorite row should carry a heart marker");
        assertTrue(row.item().lore().stream().anyMatch(l -> l.contains("Favorite")),
                "favorite row should say it is a favorite");
    }

    @Test
    void nonFavoriteSongShowsToggleHint() {
        MenuPage page = render(1, songsFor(names(3), Set.of("song-1"), false, RepeatMode.NONE));
        MenuSlot row = page.slots().get(0);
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
        MenuSlot row = page.slots().get(0);
        assertTrue(row.item().name().contains("\u2665"), "favorite marker present");
        assertTrue(row.item().name().contains("\u25B6"), "playing marker present");
        assertTrue(row.item().icon().glowing());
    }

    @Test
    void favoritesModeBreadcrumbAnnouncesFavorites() {
        MenuPage page = render(1, songsFor(names(3), Set.of("song-0"), true, RepeatMode.NONE));
        assertTrue(page.breadcrumb().contains("Favorites"), "breadcrumb should announce favorites mode");
        assertTrue(page.slots().get(Slots.HEADER).item().name().contains("Favorites"));
    }

    @Test
    void favoritesModeEmptyStateHasDedicatedMessage() {
        MenuPage page = render(1, songsFor(List.of(), Set.of(), true, RepeatMode.NONE));
        assertEquals(PageState.EMPTY, page.state());
        assertTrue(page.slots().get(0).item().name().contains("favorites"),
                "empty favorites should have its own message");
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
        assertInstanceOf(MenuAction.Close.class, page.actionAt(Slots.PRIMARY));
    }

    @Test
    void favoritesModeStillRendersPlaySongActions() {
        MenuPage page = render(1, songsFor(names(3), Set.of("song-0", "song-1"), true, RepeatMode.NONE));
        assertInstanceOf(MenuAction.PlaySong.class, page.actionAt(0));
        assertInstanceOf(MenuAction.PlaySong.class, page.actionAt(1));
        assertInstanceOf(MenuAction.PlaySong.class, page.actionAt(2), "non-favorites still playable in full view");
    }

    @Test
    void favoritesLoadingStateCarriesFavoritesBreadcrumb() {
        MenuPage page = render(1, SongsData.provisioning(null, true));
        assertEquals(PageState.LOADING, page.state());
        assertTrue(page.breadcrumb().contains("Favorites"));
    }

    @Test
    void repeatSlotShowsCurrentModeName() {
        MenuPage page = render(1, songsFor(names(3), Set.of(), false, RepeatMode.ALL));
        MenuSlot repeat = page.slots().get(24);
        assertTrue(repeat.item().name().contains("Repeat"), "repeat slot name: " + repeat.item().name());
        assertTrue(repeat.item().name().contains("All"), "repeat slot should show the active mode");
        assertInstanceOf(MenuAction.Repeat.class, page.actionAt(24));
    }

    @Test
    void repeatSlotDefaultsToOff() {
        MenuPage page = render(1, songsFor(names(3)));
        MenuSlot repeat = page.slots().get(24);
        assertTrue(repeat.item().name().contains("Off"), "default repeat mode is off: " + repeat.item().name());
    }

    @Test
    void repeatSlotShowsOneMode() {
        MenuPage page = render(1, songsFor(names(3), Set.of(), false, RepeatMode.ONE));
        assertTrue(page.slots().get(24).item().name().contains("One"));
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
