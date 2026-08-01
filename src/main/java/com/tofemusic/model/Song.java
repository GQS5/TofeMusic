package com.tofemusic.model;

import java.util.List;

public record Song(
        String id,
        SongMetadata metadata,
        TempoMap tempoMap,
        int lengthTicks,
        List<Layer> layers,
        List<Instrument> instruments) {

    public Song {
        layers = List.copyOf(layers);
        instruments = List.copyOf(instruments);
    }

    public int noteCount() {
        int count = 0;
        for (Layer layer : layers) {
            count += layer.notes().size();
        }
        return count;
    }

    public double durationSeconds() {
        return tempoMap.secondsFor(lengthTicks);
    }
}
