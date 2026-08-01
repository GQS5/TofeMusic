package com.tofemusic.gui.search;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SongFilterTest {

    @Test
    void exactMatchRanksFirst() {
        List<String> result = SongFilter.search(
                List.of("summer-breeze", "summer", "x-summer"), "summer");
        assertEquals("summer", result.get(0));
    }

    @Test
    void prefixMatchRanksAboveWordStartAndContains() {
        List<String> result = SongFilter.search(
                List.of("threesummer", "a-summer-day", "summer-breeze", "summer"), "summer");
        assertEquals(List.of("summer", "summer-breeze", "a-summer-day", "threesummer"), result);
    }

    @Test
    void wordStartMatchRanksAboveContains() {
        List<String> result = SongFilter.search(
                List.of("threesummer", "z-summer", "summer"), "summer");
        assertEquals(List.of("summer", "z-summer", "threesummer"), result);
    }

    @Test
    void containsOnlyMatchRanksLast() {
        List<String> result = SongFilter.search(
                List.of("threesummer", "autumn-summers-night"), "summer");
        assertEquals(List.of("autumn-summers-night", "threesummer"), result);
    }

    @Test
    void searchIsCaseInsensitive() {
        List<String> result = SongFilter.search(List.of("Bad Apple", "bad apple"), "BAD APPLE");
        assertEquals(List.of("Bad Apple", "bad apple"), result);
    }

    @Test
    void queryWhitespaceIsTrimmed() {
        List<String> result = SongFilter.search(List.of("bad apple", "other"), "  bad apple  ");
        assertEquals(List.of("bad apple"), result);
    }

    @Test
    void extensionDifferencesAreIgnored() {
        List<String> result = SongFilter.search(List.of("bad-apple", "bad apple.nbs"), "bad apple");
        assertEquals(List.of("bad apple.nbs"), result);
    }

    @Test
    void extensionIsIgnoredInTheLibrarySideToo() {
        List<String> result = SongFilter.search(List.of("bad apple", "other"), "bad apple.nbs");
        assertEquals(List.of("bad apple"), result);
    }

    @Test
    void tieBreakIsAlphabetical() {
        List<String> result = SongFilter.search(List.of("apple", "axe", "ant"), "a");
        assertEquals(List.of("ant", "apple", "axe"), result);
    }

    @Test
    void tieBreakIgnoresCase() {
        List<String> result = SongFilter.search(List.of("Beta", "alpha", "Gamma"), "a");
        assertEquals(List.of("alpha", "Beta", "Gamma"), result);
    }

    @Test
    void exactMatchBeatsAlphabeticalOrder() {
        List<String> result = SongFilter.search(List.of("alpha", "alpha-remix"), "alpha");
        assertEquals("alpha", result.get(0));
        assertTrue(result.contains("alpha-remix"));
    }

    @Test
    void nonMatchingSongsAreExcluded() {
        List<String> result = SongFilter.search(List.of("summer", "winter", "spring"), "summer");
        assertEquals(List.of("summer"), result);
    }

    @Test
    void emptyQueryReturnsNothing() {
        assertTrue(SongFilter.search(List.of("summer"), "").isEmpty());
        assertTrue(SongFilter.search(List.of("summer"), "   ").isEmpty());
        assertTrue(SongFilter.search(List.of("summer"), null).isEmpty());
    }

    @Test
    void nullLibraryIsTreatedAsEmpty() {
        assertTrue(SongFilter.search(null, "summer").isEmpty());
    }

    @Test
    void normalizeStripsExtensionAndCase() {
        assertEquals("bad apple", SongFilter.normalize("  BAD APPLE.NBS  "));
    }

    @Test
    void normalizeKeepsOtherDots() {
        assertEquals("song.v2", SongFilter.normalize("song.v2"));
    }

    @Test
    void wordBoundariesSplitOnPunctuation() {
        List<String> words = SongFilter.words("bad-apple  2024_edition");
        assertEquals(List.of("bad", "apple", "2024", "edition"), words);
    }
}
