package com.tofemusic.engine.sound;

import com.tofemusic.model.Note;

import java.util.List;
import java.util.UUID;

public interface NotePlayer {

    void playBatch(UUID playerId, List<Note> notes);

    /**
     * Drops any batch still queued for the player. Called when a session is
     * stopped so pending sound tasks cannot play after the stop.
     */
    default void cancel(UUID playerId) {
    }
}
