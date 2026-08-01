package com.tofemusic.command;

import com.tofemusic.messages.Messages;
import com.tofemusic.model.Song;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SongInfoFormatterTest {

    private final Messages messages = Messages.defaults();

    @Test
    void infoShowsAllRequestedFields() {
        Song song = TestSongs.syntheticSong("smoke", 100, 20.0);
        List<String> lines = SongInfoFormatter.format(messages, song, true);

        String joined = String.join("\n", lines);
        assertTrue(joined.contains("smoke"), "song id in header");
        assertTrue(joined.contains("test"), "title from metadata");
        assertTrue(joined.contains("smoke"), "author from metadata");
        assertTrue(joined.contains("Length"), "length present");
        assertTrue(joined.contains("Tempo"), "tempo present");
        assertTrue(joined.contains("20.00"), "tempo value formatted");
        assertTrue(joined.contains("Notes"), "notes present");
        assertTrue(joined.contains("Loop"), "loop present");
        assertTrue(joined.contains("Format"), "format present");
        assertTrue(joined.contains("Cache"), "cache state present");
        assertTrue(joined.contains("cached"), "cached state shown");
    }

    @Test
    void loopOffForNonLoopingSong() {
        Song song = TestSongs.syntheticSong("x", 10, 10.0, false, 0, 0);
        String joined = String.join("\n", SongInfoFormatter.format(messages, song, false));
        assertTrue(joined.contains("Off"), "loop disabled shows off");
    }

    @Test
    void loopInfiniteForLoopingSongWithNoCap() {
        Song song = TestSongs.syntheticSong("x", 10, 10.0, true, 0, 0);
        String joined = String.join("\n", SongInfoFormatter.format(messages, song, true));
        assertTrue(joined.contains("Infinite"), "unbounded loop shows infinite");
    }

    @Test
    void loopCountForBoundedLoop() {
        Song song = TestSongs.syntheticSong("x", 10, 10.0, true, 3, 0);
        String joined = String.join("\n", SongInfoFormatter.format(messages, song, true));
        assertTrue(joined.contains("3"), "loop cap surfaced");
    }

    @Test
    void notCachedStateShownWhenNotCached() {
        Song song = TestSongs.syntheticSong("x", 10, 10.0);
        String joined = String.join("\n", SongInfoFormatter.format(messages, song, false));
        assertTrue(joined.contains("not cached"));
    }

    @Test
    void titleFallsBackToIdWhenEmpty() {
        Song song = TestSongs.syntheticSong("fallback-id", 10, 10.0);
        // TestSongs sets title "test"; craft an empty-title song manually.
        com.tofemusic.model.SongMetadata meta = new com.tofemusic.model.SongMetadata(
                "", "", "", "", 10.0, 4, false, 0, 0, 5);
        Song noTitle = new Song("fallback-id", meta, song.tempoMap(), song.lengthTicks(), song.layers(), song.instruments());
        String joined = String.join("\n", SongInfoFormatter.format(messages, noTitle, true));
        assertTrue(joined.contains("fallback-id"));
    }

    @Test
    void formatDurationMinutesAndSeconds() {
        assertEquals("1m 30s", SongInfoFormatter.formatDuration(messages, 90.0));
        assertEquals("45s", SongInfoFormatter.formatDuration(messages, 45.0));
        assertEquals("0s", SongInfoFormatter.formatDuration(messages, 0.0));
    }
}
