package com.tofemusic.model;

import org.junit.jupiter.api.Test;

import java.util.NavigableMap;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TempoMapTest {

    @Test
    void constantMapConvertsTicksToSeconds() {
        TempoMap map = TempoMap.constant(20.0);
        assertEquals(5.0, map.secondsFor(100), 1e-9);
        assertEquals(0.0, map.secondsFor(0));
    }

    @Test
    void changingTempoIntegratesSegmentDurations() {
        NavigableMap<Long, Double> changes = new TreeMap<>();
        changes.put(100L, 10.0);
        TempoMap map = TempoMap.withChanges(20.0, changes);

        assertEquals(5.0, map.secondsFor(100), 1e-9, "0..100 at 20 tps");
        assertEquals(15.0, map.secondsFor(200), 1e-9, "100..200 at 10 tps");
        assertEquals(7.0, map.secondsFor(120), 1e-9, "0..100 at 20 tps + 20 ticks at 10 tps");
    }

    @Test
    void songDurationSecondsUsesTempoMap() {
        NavigableMap<Long, Double> changes = new TreeMap<>();
        changes.put(100L, 10.0);
        Song song = new Song("tempo", new SongMetadata("t", "", "", "", 20.0, 4, false, 0, 0, 5),
                TempoMap.withChanges(20.0, changes), 200, java.util.List.of(), java.util.List.of());

        assertEquals(15.0, song.durationSeconds(), 1e-9);
    }
}
