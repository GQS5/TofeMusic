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

    @Test
    void advanceIntegratesTempoChanges() {
        NavigableMap<Long, Double> changes = new TreeMap<>();
        changes.put(5L, 20.0);
        TempoMap map = TempoMap.withChanges(10.0, changes);

        assertEquals(5.0, map.advance(0, 0.5), 1e-9, "0.5s at 10 tps");
        assertEquals(15.0, map.advance(0, 1.0), 1e-9, "0.5s to tick 5, then 0.5s at 20 tps");
        assertEquals(20.0, map.advance(15, 0.25), 1e-9, "0.25s at 20 tps from tick 15");
        assertEquals(7.0, map.advance(7, 0), 1e-9, "zero time changes nothing");
        assertEquals(7.0, map.advance(7, -1), 1e-9, "negative time is ignored");
    }

    @Test
    void advanceRoundTripsWithSecondsFor() {
        NavigableMap<Long, Double> changes = new TreeMap<>();
        changes.put(5L, 20.0);
        changes.put(12L, 4.0);
        TempoMap map = TempoMap.withChanges(10.0, changes);

        double start = 3.0;
        double delta = 1.7;
        double target = map.advance(start, delta);
        assertEquals(map.secondsFor(start) + delta, map.secondsFor(target), 1e-9,
                "advancing by real seconds is the inverse of secondsFor");
    }

    @Test
    void advanceIsTheInverseOfSecondsForAcrossManyChanges() {
        NavigableMap<Long, Double> changes = new TreeMap<>();
        changes.put(7L, 18.0);
        changes.put(19L, 6.0);
        changes.put(31L, 25.0);
        changes.put(64L, 9.0);
        TempoMap map = TempoMap.withChanges(12.0, changes);

        for (double target = 0.05; target <= 20.0; target += 0.37) {
            double tick = map.advance(0, target);
            assertEquals(target, map.secondsFor(tick), 1e-9, "target seconds " + target);
        }
    }

    @Test
    void repeatedAdvanceDoesNotAccumulateDrift() {
        NavigableMap<Long, Double> changes = new TreeMap<>();
        changes.put(7L, 18.0);
        changes.put(19L, 6.0);
        changes.put(31L, 25.0);
        TempoMap map = TempoMap.withChanges(12.0, changes);

        double position = 0;
        double elapsed = 0;
        for (int i = 0; i < 10_000; i++) {
            position = map.advance(position, 0.05);
            elapsed += 0.05;
        }

        assertEquals(elapsed, map.secondsFor(position), 1e-6,
                "ten thousand steps stay on the same clock");
    }
}
