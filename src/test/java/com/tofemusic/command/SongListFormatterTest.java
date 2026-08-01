package com.tofemusic.command;

import com.tofemusic.messages.Messages;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SongListFormatterTest {

    private final Messages messages = Messages.defaults();

    private static List<String> songs(int count) {
        List<String> songs = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            songs.add("song-" + i);
        }
        return songs;
    }

    @Test
    void emptyLibraryShowsEmptyMessage() {
        List<String> lines = SongListFormatter.format(messages, List.of(), 1, 10);
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).contains("No songs"));
    }

    @Test
    void singlePageShowsAllSongsAndCount() {
        List<String> songs = songs(3);
        List<String> lines = SongListFormatter.format(messages, songs, 1, 10);
        assertTrue(lines.get(0).contains("3"));
        assertEquals(4, lines.size());
        assertTrue(lines.get(1).contains("song-1"));
        assertTrue(lines.get(3).contains("song-3"));
    }

    @Test
    void multiPagePaginatesAndShowsFooter() {
        List<String> lines = SongListFormatter.format(messages, songs(25), 1, 10);
        assertEquals(12, lines.size(), "header + 10 entries + page footer");
        assertTrue(strip(lines.get(lines.size() - 1)).contains("1/3"), "footer shows 1/3");
        assertEquals("song-1", lastEntryText(lines, 1));
        assertEquals("song-10", lastEntryText(lines, 10));
    }

    @Test
    void secondPageStartsWhereFirstEnded() {
        List<String> lines = SongListFormatter.format(messages, songs(25), 2, 10);
        assertEquals("song-11", lastEntryText(lines, 1));
        assertEquals("song-20", lastEntryText(lines, 10));
    }

    @Test
    void pageBeyondRangeClampsToLastPage() {
        List<String> lines = SongListFormatter.format(messages, songs(25), 99, 10);
        assertTrue(strip(lines.get(lines.size() - 1)).contains("3/3"), "clamped to last page");
        assertEquals("song-25", lastEntryText(lines, lines.size() - 2));
    }

    @Test
    void nonPositivePageClampsToOne() {
        List<String> lines = SongListFormatter.format(messages, songs(25), -5, 10);
        assertEquals("song-1", lastEntryText(lines, 1));
    }

    private static String lastEntryText(List<String> lines, int entry) {
        return strip(lines.get(entry)).replaceAll(".*- ", "");
    }

    private static String strip(String line) {
        return line.replaceAll("\u00A7.", "");
    }
}
