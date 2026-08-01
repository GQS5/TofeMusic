package com.tofemusic.model;

import java.util.List;

public record Layer(
        String name,
        float volume,
        float panning,
        List<Note> notes) {

    public Layer {
        name = name == null ? "" : name;
        notes = List.copyOf(notes);
    }
}
