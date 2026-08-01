package com.tofemusic.engine.sound;

import com.tofemusic.model.Note;

import java.util.List;
import java.util.UUID;

public interface NotePlayer {

    void playBatch(UUID playerId, List<Note> notes);
}
