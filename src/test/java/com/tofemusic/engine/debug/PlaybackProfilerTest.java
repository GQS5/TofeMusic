package com.tofemusic.engine.debug;

import org.junit.jupiter.api.Test;

import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class PlaybackProfilerTest {

    private final Logger logger = Logger.getLogger("TestProfiler");
    static {
        Logger.getLogger("TestProfiler").setLevel(Level.OFF);
    }

    @Test
    void noopHasZeroOverhead() {
        PlaybackProfiler p = PlaybackProfiler.noop();
        assertFalse(p.isEnabled());
        assertDoesNotThrow(p::markTickScheduled);
        assertDoesNotThrow(p::beginTick);
        assertDoesNotThrow(() -> p.endTick(10, 1));
        assertDoesNotThrow(p::beginAdvanceAll);
        assertDoesNotThrow(p::endAdvanceAll);
        assertDoesNotThrow(p::beginCollectNotes);
        assertDoesNotThrow(p::endCollectNotes);
        assertDoesNotThrow(() -> p.beginDispatchBatch(1));
        assertDoesNotThrow(p::endDispatchBatch);
        assertDoesNotThrow(p::beginPlayBatch);
        assertDoesNotThrow(p::endPlayBatch);
        assertDoesNotThrow(() -> p.recordDispatchDelay(1000));
        assertDoesNotThrow(() -> p.recordDrift(0.001));
        assertDoesNotThrow(() -> p.recordTick(10000, 5, 1));

        PlaybackMetrics m = p.snapshot();
        assertEquals(0, m.tickCount());
        assertEquals(0, m.maxNotesPerTick());
    }

    @Test
    void sameNoopInstance() {
        assertSame(PlaybackProfiler.noop(), PlaybackProfiler.noop());
    }

    @Test
    void enabledProfilerIsEnabled() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);
        assertTrue(p.isEnabled());
    }

    @Test
    void recordTickCountsTicksAndNotes() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);

        p.recordTick(10_000, 3, 1);
        p.recordTick(20_000, 7, 1);
        p.recordTick(15_000, 1, 1);

        PlaybackMetrics m = p.snapshot();
        assertEquals(3, m.tickCount());
        assertEquals(11, m.totalNotes());
        assertEquals(7, m.maxNotesPerTick());
        assertEquals(1, m.maxPlayers());
    }

    @Test
    void snapshotAveragesAndMaxTick() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);

        p.recordTick(10_000, 1, 1);
        p.recordTick(30_000, 1, 1);
        p.recordTick(20_000, 1, 1);
        p.recordTick(40_000, 1, 1);

        PlaybackMetrics m = p.snapshot();
        assertEquals(4, m.tickCount());
        assertEquals(25_000, m.avgTickNs());
        assertEquals(40_000, m.maxTickNs());
    }

    @Test
    void percentileWithEnoughData() {
        // 100 ticks: values 100 to 10_000
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);
        for (int i = 0; i < 100; i++) {
            p.recordTick((i + 1) * 100L, 1, 1);
        }

        PlaybackMetrics m = p.snapshot();
        // p95 of 100 sorted values => 95th value = index 94 (0-based) => 9500
        assertEquals(9_500, m.p95TickNs());
        // p99 => 99th value = 9900
        assertEquals(9_900, m.p99TickNs());
        assertEquals(10_000, m.maxTickNs());
    }

    @Test
    void percentileWithSmallSampleUsesAvailable() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);
        p.recordTick(100, 1, 1);
        p.recordTick(300, 1, 1);
        p.recordTick(200, 1, 1);

        PlaybackMetrics m = p.snapshot();
        // sorted: [100, 200, 300], p95 => ceil(3*95/100)=3 => index 2 => 300
        assertEquals(300, m.p95TickNs());
        assertEquals(300, m.p99TickNs());
    }

    @Test
    void singleTickSnapshot() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);
        p.recordTick(5_000, 2, 3);

        PlaybackMetrics m = p.snapshot();
        assertEquals(1, m.tickCount());
        assertEquals(5_000, m.avgTickNs());
        assertEquals(5_000, m.maxTickNs());
        assertEquals(5_000, m.p95TickNs());
        assertEquals(5_000, m.p99TickNs());
        assertEquals(2, m.totalNotes());
        assertEquals(2, m.maxNotesPerTick());
        assertEquals(3, m.maxPlayers());
    }

    @Test
    void driftTracking() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);

        p.recordDrift(0.002);
        p.recordDrift(-0.005);
        p.recordDrift(0.001);

        PlaybackMetrics m = p.snapshot();
        // avgDrift = sum of abs / tickCount = (0.002+0.005+0.001) / 3 = 0.008/3
        assertEquals(0.008 / 3.0, m.avgDriftS(), 1e-9);
        assertEquals(0.005, m.maxDriftS(), 1e-9);
    }

    @Test
    void dispatchDelayFromEntityThread() throws Exception {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);

        p.recordDispatchDelay(5000);
        p.recordDispatchDelay(15000);
        p.recordDispatchDelay(10000);

        PlaybackMetrics m = p.snapshot();
        assertEquals(15000, m.dispatchDelayMaxNs());
        // avg = (5000 + 15000 + 10000) / 3 = 10000
        assertEquals(10000, m.dispatchDelayAvgNs());
    }

    @Test
    void dispatchDelayIgnoresZeroAndNegative() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);

        p.recordDispatchDelay(0);
        p.recordDispatchDelay(-1);
        p.recordDispatchDelay(100);

        PlaybackMetrics m = p.snapshot();
        assertEquals(100, m.dispatchDelayMaxNs());
        assertEquals(100, m.dispatchDelayAvgNs());
    }

    @Test
    void fullTickLifecycleProduceCorrectCounts() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);

        // simulate 5 ticks
        p.markTickScheduled();
        p.beginTick();
        p.beginAdvanceAll();
        p.beginCollectNotes();
        p.endCollectNotes();
        p.endAdvanceAll();
        p.beginDispatchBatch(2);
        p.endDispatchBatch();
        p.endTick(8, 1); // 8 notes this tick

        PlaybackMetrics m = p.snapshot();
        assertEquals(1, m.tickCount());
        assertEquals(8, m.totalNotes());
        assertEquals(2, m.maxBatches());

        // scheduler delay recorded (non-zero since between markTickScheduled and endTick)
        assertTrue(m.schedulerDelayMaxNs() > 0);
    }

    @Test
    void maxPlayersTracksHighWatermark() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);

        p.recordTick(1000, 1, 1);
        p.recordTick(1000, 1, 5);
        p.recordTick(1000, 1, 3);
        p.recordTick(1000, 1, 2);

        assertEquals(5, p.snapshot().maxPlayers());
    }

    @Test
    void liveTickRecordsRealDuration() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);

        p.beginTick();
        long spin = System.nanoTime();
        while (System.nanoTime() - spin < 1_000_000L) {
            Thread.onSpinWait();
        }
        p.endTick(0, 0);

        PlaybackMetrics m = p.snapshot();
        assertEquals(1, m.tickCount(), "the production path counts the tick");
        assertTrue(m.maxTickNs() >= 1_000_000L,
                "the production path measures the tick, got " + m.maxTickNs());
        assertTrue(m.avgTickNs() > 0);
        assertTrue(m.p95TickNs() > 0, "the tick ring is filled from the live path");
    }

    @Test
    void pressureCountersAreReported() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);

        p.recordBacklog(120);
        p.recordBacklog(80);
        p.recordBacklogAge(5_000_000);
        p.recordBacklogAge(1_000_000);
        p.recordDroppedNotes(5);
        p.markTickCoalesced();
        p.markTickCoalesced();

        PlaybackMetrics m = p.snapshot();
        assertEquals(120, m.maxBacklog());
        assertEquals(5, m.maxBacklogAgeMs());
        assertEquals(5, m.droppedNotes());
        assertEquals(2, m.coalescedTicks());
    }

    @Test
    void percentileUsesTheSlidingWindowAfterTheRingWraps() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);
        for (int i = 1; i <= 1300; i++) {
            p.recordTick(i, 0, 0);
        }

        PlaybackMetrics m = p.snapshot();
        assertEquals(1300, m.tickCount());
        assertEquals(1240, m.p95TickNs(), "p95 of the last 1200 ticks (values 101..1300)");
        assertEquals(1288, m.p99TickNs(), "p99 of the last 1200 ticks");
    }

    @Test
    void enabledProfilerOverheadStaysSmall() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);
        for (int i = 0; i < 20_000; i++) {
            p.beginTick();
            p.endTick(1, 1);
        }

        int samples = 100_000;
        long start = System.nanoTime();
        for (int i = 0; i < samples; i++) {
            p.beginTick();
            p.endTick(1, 1);
        }
        long perTick = (System.nanoTime() - start) / samples;

        assertTrue(perTick < 50_000,
                "profiler overhead must stay far below one tick, was " + perTick + " ns");
    }

    @Test
    void emptyProfilerSnapshotHoldsZeros() {
        PlaybackProfiler p = PlaybackProfiler.enabled(logger);
        PlaybackMetrics m = p.snapshot();

        assertEquals(0, m.tickCount());
        assertEquals(0, m.avgTickNs());
        assertEquals(0, m.maxTickNs());
        assertEquals(0, m.p95TickNs());
        assertEquals(0, m.p99TickNs());
        assertEquals(0, m.totalNotes());
        assertEquals(0, m.maxNotesPerTick());
        assertEquals(0, m.maxPlayers());
        assertEquals(0, m.maxBatches());
        assertEquals(0, m.schedulerDelayMaxNs());
        assertEquals(0, m.schedulerDelayAvgNs());
        assertEquals(0, m.dispatchDelayMaxNs());
        assertEquals(0, m.dispatchDelayAvgNs());
        assertEquals(0.0, m.avgDriftS());
        assertEquals(0.0, m.maxDriftS());
        assertEquals(0, m.maxBacklog());
        assertEquals(0, m.maxBacklogAgeMs());
        assertEquals(0, m.droppedNotes());
        assertEquals(0, m.coalescedTicks());
    }
}
