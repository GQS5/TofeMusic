package com.tofemusic.engine.debug;

import java.util.UUID;

/**
 * Pure immutable snapshot of playback profiler data. No Bukkit imports.
 */
public final class PlaybackMetrics {
    private final long tickCount;
    private final long avgTickNs;
    private final long maxTickNs;
    private final long p95TickNs;
    private final long p99TickNs;
    private final long totalNotes;
    private final long maxNotesPerTick;
    private final int maxPlayers;
    private final int maxBatches;
    private final long schedulerDelayMaxNs;
    private final long schedulerDelayAvgNs;
    private final long dispatchDelayMaxNs;
    private final long dispatchDelayAvgNs;
    private final double avgDriftS;
    private final double maxDriftS;
    private final double durationS;
    private final int maxBacklog;
    private final long maxBacklogAgeMs;
    private final long droppedNotes;
    private final long coalescedTicks;

    PlaybackMetrics(long tickCount, long avgTickNs, long maxTickNs, long p95TickNs, long p99TickNs,
                    long totalNotes, long maxNotesPerTick, int maxPlayers, int maxBatches,
                    long schedulerDelayMaxNs, long schedulerDelayAvgNs,
                    long dispatchDelayMaxNs, long dispatchDelayAvgNs,
                    double avgDriftS, double maxDriftS, double durationS,
                    int maxBacklog, long maxBacklogAgeMs, long droppedNotes, long coalescedTicks) {
        this.tickCount = tickCount;
        this.avgTickNs = avgTickNs;
        this.maxTickNs = maxTickNs;
        this.p95TickNs = p95TickNs;
        this.p99TickNs = p99TickNs;
        this.totalNotes = totalNotes;
        this.maxNotesPerTick = maxNotesPerTick;
        this.maxPlayers = maxPlayers;
        this.maxBatches = maxBatches;
        this.schedulerDelayMaxNs = schedulerDelayMaxNs;
        this.schedulerDelayAvgNs = schedulerDelayAvgNs;
        this.dispatchDelayMaxNs = dispatchDelayMaxNs;
        this.dispatchDelayAvgNs = dispatchDelayAvgNs;
        this.avgDriftS = avgDriftS;
        this.maxDriftS = maxDriftS;
        this.durationS = durationS;
        this.maxBacklog = maxBacklog;
        this.maxBacklogAgeMs = maxBacklogAgeMs;
        this.droppedNotes = droppedNotes;
        this.coalescedTicks = coalescedTicks;
    }

    public long tickCount() { return tickCount; }
    public long avgTickNs() { return avgTickNs; }
    public long maxTickNs() { return maxTickNs; }
    public long p95TickNs() { return p95TickNs; }
    public long p99TickNs() { return p99TickNs; }
    public long totalNotes() { return totalNotes; }
    public long maxNotesPerTick() { return maxNotesPerTick; }
    public int maxPlayers() { return maxPlayers; }
    public int maxBatches() { return maxBatches; }
    public long schedulerDelayMaxNs() { return schedulerDelayMaxNs; }
    public long schedulerDelayAvgNs() { return schedulerDelayAvgNs; }
    public long dispatchDelayMaxNs() { return dispatchDelayMaxNs; }
    public long dispatchDelayAvgNs() { return dispatchDelayAvgNs; }
    public double avgDriftS() { return avgDriftS; }
    public double maxDriftS() { return maxDriftS; }
    public double durationS() { return durationS; }
    public int maxBacklog() { return maxBacklog; }
    public long maxBacklogAgeMs() { return maxBacklogAgeMs; }
    public long droppedNotes() { return droppedNotes; }
    public long coalescedTicks() { return coalescedTicks; }

    @Override
    public String toString() {
        return String.format(java.util.Locale.ROOT,
                "PlaybackMetrics{ticks=%d, avgTick=%.1fus, maxTick=%.1fus, p95=%.1fus, p99=%.1fus, "
                        + "totalNotes=%d, maxNotes/tick=%d, maxPlayers=%d, maxBatches=%d, "
                        + "schedDelayMax=%.1fus, schedDelayAvg=%.1fus, "
                        + "dispDelayMax=%.1fus, dispDelayAvg=%.1fus, "
                        + "driftAvg=%.3fms, driftMax=%.3fms, duration=%.1fs, "
                        + "maxBacklog=%d, maxBacklogAgeMs=%d, droppedNotes=%d, coalescedTicks=%d}",
                tickCount, avgTickNs / 1000.0, maxTickNs / 1000.0,
                p95TickNs / 1000.0, p99TickNs / 1000.0,
                totalNotes, maxNotesPerTick, maxPlayers, maxBatches,
                schedulerDelayMaxNs / 1000.0, schedulerDelayAvgNs / 1000.0,
                dispatchDelayMaxNs / 1000.0, dispatchDelayAvgNs / 1000.0,
                avgDriftS * 1000.0, maxDriftS * 1000.0, durationS,
                maxBacklog, maxBacklogAgeMs, droppedNotes, coalescedTicks);
    }
}
