package com.tofemusic.model;

public record Note(
        int instrumentId,
        int key,
        int pitchCents,
        float volume,
        float panning,
        int tick) {
}
