package com.tofemusic.parser.nbs;

import com.tofemusic.model.Song;
import com.tofemusic.parser.ParserException;
import com.tofemusic.parser.ParserLimits;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NbsSongParserTest {

    private static List<int[]> notes(int fromTick, int toTickInclusive) {
        List<int[]> notes = new ArrayList<>();
        for (int t = fromTick; t <= toTickInclusive; t++) {
            notes.add(new int[]{t, 0, 0, 45});
        }
        return notes;
    }

    private static Song parse(byte[] bytes) throws ParserException {
        return parse(bytes, ParserLimits.DEFAULT);
    }

    private static Song parse(byte[] bytes, ParserLimits limits) throws ParserException {
        try (InputStream in = new java.io.ByteArrayInputStream(bytes)) {
            return new NbsSongParser(limits).parse("test", in);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void parsesValidSong() throws Exception {
        List<int[]> notes = new ArrayList<>();
        for (int t = 0; t < 5; t++) {
            notes.add(new int[]{t, 0, 0, 45});
        }
        for (int t = 5; t < 10; t++) {
            notes.add(new int[]{t, 1, 0, 45});
        }
        TestSongs.NbsSpec spec = new TestSongs.NbsSpec(10, 2, 20.0, "Song", "Author",
                "Orig", "Desc", false, 0, 0, notes);
        byte[] bytes = write(spec);
        Song song = parse(bytes);

        assertEquals("Song", song.metadata().title());
        assertEquals(20.0, song.tempoMap().getTicksPerSecondAt(0));
        assertEquals(10, song.lengthTicks());
        assertEquals(2, song.layers().size());
        assertEquals(10, song.noteCount());
        assertEquals(5, song.metadata().formatVersion());
    }

    @Test
    void parsesNonAsciiMetadataAsUtf8() throws Exception {
        TestSongs.NbsSpec spec = new TestSongs.NbsSpec(10, 1, 20.0, "أغنية الليل", "مؤلف", "", "",
                false, 0, 0, notes(0, 9));
        Song song = parse(write(spec));

        assertEquals("أغنية الليل", song.metadata().title());
        assertEquals("مؤلف", song.metadata().author());
    }

    @Test
    void parsesLoopMetadata() throws Exception {
        TestSongs.NbsSpec spec = new TestSongs.NbsSpec(10, 1, 20.0, "Loop", "",
                "", "", true, 3, 4, notes(0, 9));
        Song song = parse(write(spec));

        assertTrue(song.metadata().loop());
        assertEquals(3, song.metadata().maxLoopCount());
        assertEquals(4, song.metadata().loopStartTick());
    }

    @Test
    void rejectsClassicV0() {
        byte[] classic = new byte[]{0x05, 0x00, 0x01};
        ParserException ex = assertThrows(ParserException.class, () -> parse(classic));
        assertTrue(ex.getMessage().contains("classic (v0)"), ex.getMessage());
    }

    @Test
    void rejectsOversizedFile() {
        TestSongs.NbsSpec spec = new TestSongs.NbsSpec(10, 1, 20.0, "Big", "", "", "",
                false, 0, 0, notes(0, 9));
        ParserLimits limits = new ParserLimits(10, 1000, 100, 10000);
        ParserException ex = assertThrows(ParserException.class, () -> parse(write(spec), limits));
        assertTrue(ex.getMessage().contains("maximum size"), ex.getMessage());
    }

    @Test
    void rejectsExcessiveNoteCount() {
        TestSongs.NbsSpec spec = new TestSongs.NbsSpec(10, 1, 20.0, "Many", "", "", "",
                false, 0, 0, notes(0, 9));
        ParserLimits limits = new ParserLimits(1_000_000, 2, 100, 10_000);
        ParserException ex = assertThrows(ParserException.class, () -> parse(write(spec), limits));
        assertTrue(ex.getMessage().contains("note count"), ex.getMessage());
    }

    @Test
    void rejectsExcessiveLayerCount() {
        TestSongs.NbsSpec spec = new TestSongs.NbsSpec(10, 2, 20.0, "Layers", "", "", "",
                false, 0, 0, notes(0, 9));
        ParserLimits limits = new ParserLimits(1_000_000, 1000, 1, 10_000);
        ParserException ex = assertThrows(ParserException.class, () -> parse(write(spec), limits));
        assertTrue(ex.getMessage().contains("layer count"), ex.getMessage());
    }

    @Test
    void rejectsExcessiveTickCount() {
        List<int[]> notes = new ArrayList<>();
        notes.add(new int[]{5000, 0, 0, 45});
        TestSongs.NbsSpec spec = new TestSongs.NbsSpec(6000, 1, 20.0, "Long", "", "", "",
                false, 0, 0, notes);
        ParserLimits limits = new ParserLimits(1_000_000, 1000, 100, 1000);
        ParserException ex = assertThrows(ParserException.class, () -> parse(write(spec), limits));
        assertTrue(ex.getMessage().contains("maximum length"), ex.getMessage());
    }

    @Test
    void rejectsTruncatedFile() throws IOException {
        byte[] full = write(new TestSongs.NbsSpec(10, 1, 20.0, "Trunc", "", "", "",
                false, 0, 0, notes(0, 9)));
        byte[] truncated = new byte[full.length / 2];
        System.arraycopy(full, 0, truncated, 0, truncated.length);
        assertThrows(ParserException.class, () -> parse(truncated));
    }

    private static byte[] write(TestSongs.NbsSpec spec) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        TestSongs.writeNbs(out, spec);
        return out.toByteArray();
    }
}
