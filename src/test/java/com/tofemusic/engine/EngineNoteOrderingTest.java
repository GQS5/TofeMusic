package com.tofemusic.engine;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.model.Layer;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.Note;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.Song;
import com.tofemusic.model.SongMetadata;
import com.tofemusic.model.TempoMap;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** R-11, R-13 and R-14: what the engine sends, and in which order. */
class EngineNoteOrderingTest {

    private final UUID player = UUID.randomUUID();
    private final TestSongs.CountingNotePlayer notes = new TestSongs.CountingNotePlayer();
    private final PlaybackEngine engine = new PlaybackEngine(notes);

    private List<Integer> ticksSent() {
        return notes.allNotes.stream().map(Note::tick).toList();
    }

    /** R-11: a loop wrap inside one advance keeps the passes in sequence. */
    @Test
    void loopPassesAreNotInterleaved() {
        engine.start();
        Song song = TestSongs.syntheticSong("loop", 3, 10.0, true, 0, 0);
        engine.play(player, song, LoopPolicy.fromFlag(true));

        engine.advanceAll(0.65); // 6.5 ticks: two full passes, then tick 0 again

        assertEquals(List.of(0, 1, 2, 0, 1, 2, 0), ticksSent());
    }

    /** R-13: a listener that stops the session on loop gets no notes from the next pass. */
    @Test
    void aStopDuringOnLoopSendsNothingMore() {
        engine.start();
        engine.addListener(new PlaybackListener() {
            @Override
            public void onLoop(PlaybackSession session) {
                engine.stop(session.getPlayerId());
            }
        });
        Song song = TestSongs.syntheticSong("loop-stop", 3, 10.0, true, 0, 0);
        engine.play(player, song, LoopPolicy.fromFlag(true));

        engine.advanceAll(0.65);

        assertEquals(List.of(), ticksSent(),
                "a stopped session never plays late notes, not even the pass before the stop");
    }

    /** R-14: notes still waiting in the backlog are not sent after a pause. */
    @Test
    void pauseDropsTheWaitingBacklog() {
        engine.start();
        List<Note> chord = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            chord.add(new Note(0, 45, 0, 1.0f, 0.0f, 0));
        }
        SongMetadata meta = new SongMetadata("dense", "test", "", "", 10.0, 4, false, 0, 0, 5);
        Song dense = new Song("dense", meta, TempoMap.constant(10.0), 100,
                List.of(new Layer("all", 1.0f, 0.0f, chord)), List.of());
        engine.play(player, dense, LoopPolicy.disabled());
        engine.advanceAll(0.05);
        int sentBeforePause = notes.allNotes.size();

        engine.pause(player);
        engine.advanceAll(0.05);

        assertEquals(sentBeforePause, notes.allNotes.size(), "nothing plays while paused");
    }
}
