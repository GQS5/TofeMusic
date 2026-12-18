package com.tofemusic.engine.debug;

import java.util.Arrays;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Internal playback profiler for development diagnostics. When disabled
 * (the NOOP instance), every method is a near-zero-overhead null-check
 * that the JIT can eliminate. When enabled, it records sub-phase timings,
 * counts, delays, and drift, then emits a summary every 30 seconds.
 *
 * <p>All mutable state is touched only from the single playback owner thread.
 * The exception is {@link #recordDispatchDelay(long)}, which is called from
 * the Bukkit entity-region thread and uses an {@link java.util.concurrent.atomic.AtomicLong}
 * for safe cross-thread writes.</p>
 */
public final class PlaybackProfiler {

    private static final PlaybackProfiler NOOP = new PlaybackProfiler(null);
    private static final int RING_SIZE = 1200;
    private static final long REPORT_INTERVAL_NANOS = 30_000_000_000L;

    private final Logger logger;

    // ---- tick ring buffer for percentile computation ----
    private final long[] tickRing = new long[RING_SIZE];
    private int tickRingPos;
    private int tickRingFill;

    // ---- per-tick accumulators ----
    private long tickCount;
    private long totalTickNs;
    private long maxTickNs;
    private long tickStartNs;
    private long notesThisTick;
    private long totalNotes;
    private long maxNotesPerTick;
    private int maxPlayers;
    private int maxBatches;

    // ---- backlog / pressure counters ----
    private int maxBacklog;
    private long maxBacklogAgeNs;
    private long droppedNotes;
    private long coalescedTicks;

    // ---- phase timings ----
    private long advanceAllStartNs;
    private long totalAdvanceAllNs;
    private long maxAdvanceAllNs;
    private long collectNotesStartNs;
    private long totalCollectNotesNs;
    private long maxCollectNotesNs;
    private long dispatchBatchStartNs;
    private long totalDispatchBatchNs;
    private long maxDispatchBatchNs;
    private long playBatchStartNs;
    private long totalPlayBatchNs;
    private long maxPlayBatchNs;

    // ---- scheduler delay ----
    private long schedulerFireNs;
    private long maxSchedulerDelayNs;
    private long totalSchedulerDelayNs;
    private long schedulerDelayCount;

    // ---- dispatch delay (cross-thread, written from entity thread) ----
    private final java.util.concurrent.atomic.AtomicLong maxDispatchDelayNs
            = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong totalDispatchDelayNs
            = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong dispatchDelayCount
            = new java.util.concurrent.atomic.AtomicLong();

    // ---- drift ----
    private double maxDriftS;
    private double totalDriftS;
    private long driftCount;

    // ---- report timer ----
    private long profilerStartNs;
    private long lastReportNs;

    private PlaybackProfiler(Logger logger) {
        this.logger = logger;
    }

    /**
     * Returns a passthrough profiler that records nothing. Every method
     * returns immediately after a single null check.
     */
    public static PlaybackProfiler noop() {
        return NOOP;
    }

    /**
     * Returns an active profiler that records every sub-phase and periodically
     * logs a summary to {@code logger}.
     */
    public static PlaybackProfiler enabled(Logger logger) {
        PlaybackProfiler profiler = new PlaybackProfiler(logger);
        profiler.profilerStartNs = System.nanoTime();
        profiler.lastReportNs = profiler.profilerStartNs;
        return profiler;
    }

    /**
     * Returns true when this is the active profiler (not the NOOP singleton).
     */
    public boolean isEnabled() {
        return logger != null;
    }

    // ------------------------------------------------------
    // Scheduler hook (called from PlaybackDispatcher)
    // ------------------------------------------------------

    public void markTickScheduled() {
        if (logger == null) {
            return;
        }
        schedulerFireNs = System.nanoTime();
    }

    /** A scheduled tick was skipped because the engine was still busy; no song time is lost. */
    public void markTickCoalesced() {
        if (logger == null) {
            return;
        }
        coalescedTicks++;
    }

    // ------------------------------------------------------
    // Tick-level hooks (called from PlaybackEngine)
    // ------------------------------------------------------

    public void beginTick() {
        if (logger == null) {
            return;
        }
        notesThisTick = 0;
        tickStartNs = System.nanoTime();
    }

    public void endTick(int notesPlayedThisTick, int activeSessions) {
        if (logger == null) {
            return;
        }
        // The production path records the real tick duration here; before this
        // fix only the offline recordTick() seam ever filled totalTickNs, so
        // avg/max/p95/p99 were always zero in a live server.
        if (tickStartNs != 0) {
            recordTickTiming(System.nanoTime() - tickStartNs);
            tickStartNs = 0;
        }
        notesThisTick += notesPlayedThisTick;
        totalNotes += notesThisTick;

        if (notesThisTick > maxNotesPerTick) {
            maxNotesPerTick = notesThisTick;
        }
        if (activeSessions > maxPlayers) {
            maxPlayers = activeSessions;
        }

        long now = System.nanoTime();

        // scheduler delay: from fire to now (approximate)
        if (schedulerFireNs != 0) {
            long schedDelay = now - schedulerFireNs;
            if (schedDelay > maxSchedulerDelayNs) {
                maxSchedulerDelayNs = schedDelay;
            }
            totalSchedulerDelayNs += schedDelay;
            schedulerDelayCount++;
            schedulerFireNs = 0;
        }

        // 30-second report
        long elapsedSinceReport = now - lastReportNs;
        if (elapsedSinceReport >= REPORT_INTERVAL_NANOS) {
            dump(now);
            lastReportNs = now;
            resetRapidCounters();
        }
    }

    // ------------------------------------------------------
    // Sub-phase hooks (called from PlaybackEngine)
    // ------------------------------------------------------

    public void beginAdvanceAll() {
        if (logger == null) {
            return;
        }
        advanceAllStartNs = System.nanoTime();
    }

    public void endAdvanceAll() {
        if (logger == null) {
            return;
        }
        long duration = System.nanoTime() - advanceAllStartNs;
        totalAdvanceAllNs += duration;
        if (duration > maxAdvanceAllNs) {
            maxAdvanceAllNs = duration;
        }
    }

    public void beginCollectNotes() {
        if (logger == null) {
            return;
        }
        collectNotesStartNs = System.nanoTime();
    }

    public void endCollectNotes() {
        if (logger == null) {
            return;
        }
        long duration = System.nanoTime() - collectNotesStartNs;
        totalCollectNotesNs += duration;
        if (duration > maxCollectNotesNs) {
            maxCollectNotesNs = duration;
        }
    }

    public void beginDispatchBatch(int batchCount) {
        if (logger == null) {
            return;
        }
        dispatchBatchStartNs = System.nanoTime();
        if (batchCount > maxBatches) {
            maxBatches = batchCount;
        }
    }

    public void endDispatchBatch() {
        if (logger == null) {
            return;
        }
        long duration = System.nanoTime() - dispatchBatchStartNs;
        totalDispatchBatchNs += duration;
        if (duration > maxDispatchBatchNs) {
            maxDispatchBatchNs = duration;
        }
    }

    public void beginPlayBatch() {
        if (logger == null) {
            return;
        }
        playBatchStartNs = System.nanoTime();
    }

    public void endPlayBatch() {
        if (logger == null) {
            return;
        }
        long duration = System.nanoTime() - playBatchStartNs;
        totalPlayBatchNs += duration;
        if (duration > maxPlayBatchNs) {
            maxPlayBatchNs = duration;
        }
    }

    /**
     * Registers a completed tick with explicit timing for offline (test)
     * use. Meant for deterministic test profilers that simulate ticks
     * without calling the sub-phase hooks.
     */
    void recordTick(long tickNanos, int notesCollected, int activeSessions) {
        if (logger == null) {
            return;
        }
        recordTickTiming(tickNanos);
        notesThisTick = notesCollected;
        totalNotes += notesCollected;
        if (notesCollected > maxNotesPerTick) {
            maxNotesPerTick = notesCollected;
        }
        if (activeSessions > maxPlayers) {
            maxPlayers = activeSessions;
        }
    }

    /** Shared timing accumulator for both the live tick and the offline seam. */
    private void recordTickTiming(long tickNanos) {
        tickCount++;
        totalTickNs += tickNanos;
        if (tickNanos > maxTickNs) {
            maxTickNs = tickNanos;
        }
        if (tickRingFill < RING_SIZE) {
            tickRing[tickRingFill] = tickNanos;
            tickRingFill++;
        } else {
            tickRing[tickRingPos] = tickNanos;
            tickRingPos = (tickRingPos + 1) % RING_SIZE;
        }
    }

    /** Largest backlog (queued notes for one player) seen since the last report. */
    public void recordBacklog(int pendingNotes) {
        if (logger == null) {
            return;
        }
        if (pendingNotes > maxBacklog) {
            maxBacklog = pendingNotes;
        }
    }

    /**
     * Age of the oldest queued note, from a monotonic clock. Musical ticks are
     * not usable here because a loop wrap resets them.
     */
    public void recordBacklogAge(long ageNanos) {
        if (logger == null || ageNanos <= 0) {
            return;
        }
        if (ageNanos > maxBacklogAgeNs) {
            maxBacklogAgeNs = ageNanos;
        }
    }

    /** Notes dropped because a backlog exceeded its hard cap. */
    public void recordDroppedNotes(int dropped) {
        if (logger == null || dropped <= 0) {
            return;
        }
        droppedNotes += dropped;
    }

    // ------------------------------------------------------
    // Dispatch delay (called from entity region thread)
    // ------------------------------------------------------

    public void recordDispatchDelay(long nanos) {
        if (logger == null) {
            return;
        }
        if (nanos <= 0) {
            return;
        }
        long currentMax;
        do {
            currentMax = maxDispatchDelayNs.get();
            if (nanos <= currentMax) {
                break;
            }
        } while (!maxDispatchDelayNs.compareAndSet(currentMax, nanos));
        totalDispatchDelayNs.addAndGet(nanos);
        dispatchDelayCount.incrementAndGet();
    }

    // ------------------------------------------------------
    // Drift (called from PlaybackEngine after advanceAll)
    // ------------------------------------------------------

    public void recordDrift(double driftSeconds) {
        if (logger == null) {
            return;
        }
        double absDrift = Math.abs(driftSeconds);
        if (absDrift > maxDriftS) {
            maxDriftS = absDrift;
        }
        totalDriftS += absDrift;
        driftCount++;
    }

    // ------------------------------------------------------
    // Snapshot
    // ------------------------------------------------------

    public PlaybackMetrics snapshot() {
        if (logger == null) {
            return emptyMetrics();
        }
        long[] sortedTicks = sortedTickRing();
        long p95 = percentile(sortedTicks, 95);
        long p99 = percentile(sortedTicks, 99);
        long avgTick = tickCount == 0 ? 0 : totalTickNs / tickCount;
        long schedAvg = schedulerDelayCount == 0 ? 0 : totalSchedulerDelayNs / schedulerDelayCount;
        long dispAvg = dispatchDelayCount.get() == 0 ? 0 : totalDispatchDelayNs.get() / dispatchDelayCount.get();
        double avgDrift = driftCount == 0 ? 0.0 : totalDriftS / driftCount;
        double duration = (profilerStartNs == 0) ? 0.0 : (System.nanoTime() - profilerStartNs) / 1_000_000_000.0;
        return new PlaybackMetrics(tickCount, avgTick, maxTickNs, p95, p99,
                totalNotes, maxNotesPerTick, maxPlayers, maxBatches,
                maxSchedulerDelayNs, schedAvg,
                maxDispatchDelayNs.get(), dispAvg,
                avgDrift, maxDriftS, duration,
                maxBacklog, maxBacklogAgeNs / 1_000_000L, droppedNotes, coalescedTicks);
    }

    // ------------------------------------------------------
    // Internals
    // ------------------------------------------------------

    private static PlaybackMetrics emptyMetrics() {
        return new PlaybackMetrics(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0.0, 0.0, 0.0,
                0, 0, 0, 0);
    }

    private long[] sortedTickRing() {
        if (tickRingFill == 0) {
            return new long[0];
        }
        int size = Math.min(tickRingFill, RING_SIZE);
        long[] copy = new long[size];
        if (tickRingFill <= RING_SIZE) {
            System.arraycopy(tickRing, 0, copy, 0, tickRingFill);
        } else {
            // use tickRingPos as the split point for the circular buffer
            int tail = RING_SIZE - tickRingPos;
            System.arraycopy(tickRing, tickRingPos, copy, 0, tail);
            System.arraycopy(tickRing, 0, copy, tail, tickRingPos);
        }
        Arrays.sort(copy);
        return copy;
    }

    private static long percentile(long[] sorted, int pct) {
        if (sorted.length == 0) {
            return 0;
        }
        int index = (int) Math.ceil(sorted.length * pct / 100.0) - 1;
        return sorted[Math.max(0, Math.min(index, sorted.length - 1))];
    }

    private void dump(long nowNs) {
        long[] sorted = sortedTickRing();
        long p95 = percentile(sorted, 95);
        long p99 = percentile(sorted, 99);
        long avgTick = tickCount == 0 ? 0 : totalTickNs / tickCount;
        long schedAvg = schedulerDelayCount == 0 ? 0 : totalSchedulerDelayNs / schedulerDelayCount;
        long dispAvg = dispatchDelayCount.get() == 0 ? 0 : totalDispatchDelayNs.get() / dispatchDelayCount.get();
        double avgDrift = driftCount == 0 ? 0.0 : totalDriftS / driftCount;

        logger.info(String.format(Locale.ROOT,
                "TofeMusic Profiler [periodic report] ticks=%d avgTick=%.1fus maxTick=%.1fus "
                        + "driftAvg=%.3fms driftMax=%.3fms maxNotes/tick=%d "
                        + "maxSchedDelay=%.1fus maxDispDelay=%.1fus "
                        + "maxBacklog=%d maxBacklogAgeMs=%d droppedNotes=%d coalescedTicks=%d",
                tickCount, avgTick / 1000.0, maxTickNs / 1000.0,
                avgDrift * 1000.0, maxDriftS * 1000.0,
                maxNotesPerTick,
                maxSchedulerDelayNs / 1000.0, maxDispatchDelayNs.get() / 1000.0,
                maxBacklog, maxBacklogAgeNs / 1_000_000L, droppedNotes, coalescedTicks));
    }

    private void resetRapidCounters() {
        // Tick count, total/max tick time and the ring buffer stay cumulative:
        // the ring is already a sliding window, and resetting the totals while
        // keeping tickCount made avgTick wrong after the first report.
        maxNotesPerTick = 0;
        maxSchedulerDelayNs = 0;
        totalSchedulerDelayNs = 0;
        schedulerDelayCount = 0;
        maxDispatchDelayNs.set(0);
        totalDispatchDelayNs.set(0);
        dispatchDelayCount.set(0);
        maxDriftS = 0;
        totalDriftS = 0;
        driftCount = 0;
        totalAdvanceAllNs = 0;
        maxAdvanceAllNs = 0;
        totalCollectNotesNs = 0;
        maxCollectNotesNs = 0;
        totalDispatchBatchNs = 0;
        maxDispatchBatchNs = 0;
        totalPlayBatchNs = 0;
        maxPlayBatchNs = 0;
        maxBacklog = 0;
        maxBacklogAgeNs = 0;
        droppedNotes = 0;
        coalescedTicks = 0;
    }
}
