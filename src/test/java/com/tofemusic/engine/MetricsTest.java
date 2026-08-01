package com.tofemusic.engine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MetricsTest {

    @Test
    void addNotesPlayedAccumulatesCorrectly() {
        Metrics metrics = new Metrics();
        assertEquals(0, metrics.notesPlayed());

        metrics.addNotesPlayed(100);
        assertEquals(100, metrics.notesPlayed());

        metrics.addNotesPlayed(50);
        assertEquals(150, metrics.notesPlayed());
    }

    @Test
    void addNotesPlayedIgnoresZeroAndNegative() {
        Metrics metrics = new Metrics();
        metrics.addNotesPlayed(0);
        assertEquals(0, metrics.notesPlayed());

        metrics.addNotesPlayed(-1);
        assertEquals(0, metrics.notesPlayed());
    }

    @Test
    void addNotesPlayedAndPerNotePlayedAreCompatible() {
        Metrics metrics = new Metrics();
        metrics.notePlayed();
        metrics.notePlayed();
        metrics.addNotesPlayed(10);
        metrics.notePlayed();

        assertEquals(13, metrics.notesPlayed());
    }

    @Test
    void addNotesPlayedSupportsLargeCounts() {
        Metrics metrics = new Metrics();
        metrics.addNotesPlayed(1_000_000);
        assertEquals(1_000_000, metrics.notesPlayed());
    }
}
