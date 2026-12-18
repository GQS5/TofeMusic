package com.tofemusic.engine;

import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.Note;
import com.tofemusic.model.Song;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S1-10 (part of R-09): playAt(0) is a start from the beginning and plays the
 * tick-0 notes like play() does. A seek to t &gt; 0 resumes after t, because a
 * timeline at tick t has already sounded the notes at t.
 */
class PlayAtStartTickTest {

    private final UUID player = UUID.randomUUID();
    /** One note on every tick, 10 ticks per second. */
    private final Song song = TestSongs.syntheticSong("ticks", 100, 10.0);

    private List<Integer> ticksHeardAfter(double startTick, double seconds) {
        TestSongs.CountingNotePlayer notes = new TestSongs.CountingNotePlayer();
        PlaybackEngine engine = new PlaybackEngine(notes);
        engine.start();
        engine.playAt(player, song, LoopPolicy.disabled(), startTick);
        engine.advanceAll(seconds);
        return notes.allNotes.stream().map(Note::tick).distinct().sorted().toList();
    }

    @Test
    void playAtZeroIncludesTickZero() {
        List<Integer> heard = ticksHeardAfter(0.0, 0.05);
        assertTrue(heard.contains(0), "tick 0 must play: " + heard);
    }

    @Test
    void playAtZeroHearsTheSameNotesAsPlay() {
        TestSongs.CountingNotePlayer notes = new TestSongs.CountingNotePlayer();
        PlaybackEngine engine = new PlaybackEngine(notes);
        engine.start();
        engine.play(player, song, LoopPolicy.disabled());
        engine.advanceAll(0.35);
        List<Integer> fromPlay = notes.allNotes.stream().map(Note::tick).toList();

        List<Integer> fromPlayAt = ticksHeardAfter(0.0, 0.35);

        assertEquals(fromPlay, fromPlayAt);
    }

    @Test
    void anIntegerSeekResumesAfterThatTick() {
        List<Integer> heard = ticksHeardAfter(5.0, 0.15);
        assertEquals(6, heard.get(0), "tick 5 was already sounded by a timeline at 5: " + heard);
    }

    @Test
    void aFractionalStartTickSkipsTheTickAlreadyPassed() {
        List<Integer> heard = ticksHeardAfter(5.5, 0.1);
        assertEquals(6, heard.get(0), "tick 5 lies before 5.5 and was skipped: " + heard);
    }
}
