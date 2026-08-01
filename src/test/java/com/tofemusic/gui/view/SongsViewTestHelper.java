package com.tofemusic.gui.view;

import com.tofemusic.model.Layer;
import com.tofemusic.model.Note;
import com.tofemusic.model.Song;
import com.tofemusic.model.SongMetadata;
import com.tofemusic.model.TempoMap;

import java.util.ArrayList;
import java.util.List;

/** Shared song factory for GUI view tests (mirrors SongsViewTest's private helper). */
final class SongsViewTestHelper {

    private SongsViewTestHelper() {
    }

    static Song song(String id, int lengthTicks) {
        List<Note> notes = new ArrayList<>();
        for (int t = 0; t < lengthTicks; t++) {
            notes.add(new Note(0, 45, 0, 1.0f, 0.0f, t));
        }
        Layer layer = new Layer("melody", 1.0f, 0.0f, notes);
        SongMetadata meta = new SongMetadata("", "smoke", "", "", 10, 4, false, 0, 0, 5);
        return new Song(id, meta, TempoMap.constant(10), lengthTicks, List.of(layer), List.of());
    }
}
