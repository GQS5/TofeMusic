package com.tofemusic.engine.debug;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlaybackMetricsTest {

    @Test
    void snapshotReturnsAllValues() {
        PlaybackMetrics m = new PlaybackMetrics(
                100, 50_000, 500_000, 200_000, 400_000,
                1000, 50, 3, 5,
                10_000, 5_000,
                30_000, 15_000,
                0.002, 0.010, 30.0,
                7, 120, 3, 2);

        assertEquals(100, m.tickCount());
        assertEquals(50_000, m.avgTickNs());
        assertEquals(500_000, m.maxTickNs());
        assertEquals(200_000, m.p95TickNs());
        assertEquals(400_000, m.p99TickNs());
        assertEquals(1000, m.totalNotes());
        assertEquals(50, m.maxNotesPerTick());
        assertEquals(3, m.maxPlayers());
        assertEquals(5, m.maxBatches());
        assertEquals(10_000, m.schedulerDelayMaxNs());
        assertEquals(5_000, m.schedulerDelayAvgNs());
        assertEquals(30_000, m.dispatchDelayMaxNs());
        assertEquals(15_000, m.dispatchDelayAvgNs());
        assertEquals(0.002, m.avgDriftS(), 1e-9);
        assertEquals(0.010, m.maxDriftS(), 1e-9);
        assertEquals(30.0, m.durationS(), 0.01);
        assertEquals(7, m.maxBacklog());
        assertEquals(120, m.maxBacklogAgeMs());
        assertEquals(3, m.droppedNotes());
        assertEquals(2, m.coalescedTicks());
    }

    @Test
    void toStringContainsKeyMetrics() {
        PlaybackMetrics m = new PlaybackMetrics(
                42, 10_000, 100_000, 50_000, 90_000,
                500, 20, 1, 1,
                5_000, 2_000,
                8_000, 4_000,
                0.001, 0.005, 10.0,
                9, 250, 4, 1);
        String s = m.toString();
        assertTrue(s.contains("ticks=42"));
        assertTrue(s.contains("avgTick=10.0us"));
        assertTrue(s.contains("maxTick=100.0us"));
        assertTrue(s.contains("p95=50.0us"));
        assertTrue(s.contains("p99=90.0us"));
        assertTrue(s.contains("totalNotes=500"));
        assertTrue(s.contains("maxNotes/tick=20"));
        assertTrue(s.contains("maxPlayers=1"));
        assertTrue(s.contains("maxBatches=1"));
        assertTrue(s.contains("maxBacklog=9"));
        assertTrue(s.contains("maxBacklogAgeMs=250"));
        assertTrue(s.contains("droppedNotes=4"));
        assertTrue(s.contains("coalescedTicks=1"));
    }

    @Test
    void zeroValuesSnapshot() {
        PlaybackMetrics m = new PlaybackMetrics(
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0.0, 0.0, 0.0, 0, 0, 0, 0);
        assertEquals(0, m.tickCount());
        assertEquals(0.0, m.avgDriftS());
        assertEquals(0.0, m.durationS());
        assertEquals(0, m.maxBacklog());
    }
}
