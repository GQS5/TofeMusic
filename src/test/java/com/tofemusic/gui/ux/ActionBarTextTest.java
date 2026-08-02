package com.tofemusic.gui.ux;

import com.tofemusic.model.Layer;
import com.tofemusic.model.Note;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;
import com.tofemusic.model.SongMetadata;
import com.tofemusic.model.TempoMap;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActionBarTextTest {

    private static Song song(String title, int lengthTicks, double tempo) {
        SongMetadata meta = new SongMetadata(title, "author", "", "", tempo, 4, false, 0, 0, 5);
        List<Note> notes = List.of();
        Layer layer = new Layer("l", 1.0f, 0.0f, notes);
        return new Song(title, meta, TempoMap.constant(tempo), lengthTicks, List.of(layer), List.of());
    }

    @Test
    void filledBlocksClampsAtZero() {
        assertEquals(0, ActionBarText.filledBlocks(0.0));
        assertEquals(0, ActionBarText.filledBlocks(-1.0));
    }

    @Test
    void filledBlocksClampsAtTen() {
        assertEquals(ActionBarText.BAR_LENGTH, ActionBarText.filledBlocks(1.0));
        assertEquals(ActionBarText.BAR_LENGTH, ActionBarText.filledBlocks(2.0));
    }

    @Test
    void filledBlocksRoundsToNearest() {
        assertEquals(5, ActionBarText.filledBlocks(0.5));
        assertEquals(7, ActionBarText.filledBlocks(0.7));
        assertEquals(2, ActionBarText.filledBlocks(0.15));
    }

    @Test
    void barHasConstantTenBlockLength() {
        int filled = ActionBarText.filledBlocks(0.45);
        assertEquals(ActionBarText.BAR_LENGTH,
                ActionBarText.filledBar(filled).length() + ActionBarText.emptyBar(filled).length());
    }

    @Test
    void barUsesExpectedGlyphs() {
        String filled = ActionBarText.filledBar(4);
        String empty = ActionBarText.emptyBar(4);
        assertEquals("\u2588\u2588\u2588\u2588", filled);
        assertEquals("\u2591\u2591\u2591\u2591\u2591\u2591", empty);
    }

    @Test
    void durationFormatsAsMmSs() {
        assertEquals("00:05", ActionBarText.formatDuration(5));
        assertEquals("01:42", ActionBarText.formatDuration(102));
        assertEquals("10:08", ActionBarText.formatDuration(608));
    }

    @Test
    void durationRoundsAndNeverGoesNegative() {
        assertEquals("00:00", ActionBarText.formatDuration(0));
        assertEquals("00:00", ActionBarText.formatDuration(-5));
        assertEquals("01:42", ActionBarText.formatDuration(102.4));
    }

    @Test
    void renderIncludesSongTitleAndTime() {
        Song song = song("Bad Apple", 300, 10.0);
        String line = ActionBarText.render(song, 102, 219, RepeatMode.NONE);
        assertTrue(line.contains("Bad Apple"));
        assertTrue(line.contains("01:42"));
        assertTrue(line.contains("03:39"));
    }

    @Test
    void renderStripsAngleBracketsFromTitle() {
        Song song = song("<malicious> title", 10, 10.0);
        String line = ActionBarText.render(song, 5, 10, RepeatMode.NONE);
        assertTrue(!line.contains("<malicious>"), "tags in the title must be removed, got: " + line);
    }

    @Test
    void renderFallsBackToSongIdWhenTitleBlank() {
        SongMetadata meta = new SongMetadata("", "a", "", "", 10, 4, false, 0, 0, 5);
        Song song = new Song("my-id", meta, TempoMap.constant(10), 10, List.of(), List.of());
        String line = ActionBarText.render(song, 5, 10, RepeatMode.NONE);
        assertTrue(line.contains("my-id"));
    }

    @Test
    void repeatMarkerIsEmptyWhenRepeatIsNone() {
        assertEquals("", ActionBarText.repeatMarker(RepeatMode.NONE));
        assertEquals("", ActionBarText.repeatMarker(null));
    }

    @Test
    void repeatMarkerAppearsForNonNoneModes() {
        assertFalse(ActionBarText.repeatMarker(RepeatMode.ONE).isEmpty(), "ONE must show a marker");
        assertFalse(ActionBarText.repeatMarker(RepeatMode.ALL).isEmpty(), "ALL must show a marker");
    }

    @Test
    void renderAppendsLoopMarkerWhenRepeating() {
        Song song = song("Bad Apple", 300, 10.0);
        String line = ActionBarText.render(song, 102, 219, RepeatMode.ONE);
        assertTrue(line.contains("\u21ba"), "loop marker glyph must be present, got: " + line);
        String plain = ActionBarText.render(song, 102, 219, RepeatMode.NONE);
        assertTrue(!plain.contains("\u21ba"), "no loop marker when repeat is off, got: " + plain);
    }
}