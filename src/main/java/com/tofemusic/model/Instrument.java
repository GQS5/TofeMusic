package com.tofemusic.model;

public record Instrument(
        int id,
        String name,
        String soundFile,
        int baseKey) {

    public Instrument {
        name = name == null ? "" : name;
        soundFile = soundFile == null ? "" : soundFile;
    }
}
