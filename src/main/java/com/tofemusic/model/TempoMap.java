package com.tofemusic.model;

import java.util.NavigableMap;

public final class TempoMap {

    private static final long[] EMPTY_TICKS = new long[0];
    private static final double[] EMPTY_TEMPOS = new double[0];

    private final double defaultTicksPerSecond;
    private final long[] changeTicks;
    private final double[] ticksPerSecond;

    private TempoMap(double defaultTicksPerSecond, long[] changeTicks, double[] ticksPerSecond) {
        this.defaultTicksPerSecond = defaultTicksPerSecond;
        this.changeTicks = changeTicks;
        this.ticksPerSecond = ticksPerSecond;
    }

    public static TempoMap constant(double ticksPerSecond) {
        double safe = ticksPerSecond > 0 ? ticksPerSecond : 10.0;
        return new TempoMap(safe, EMPTY_TICKS, EMPTY_TEMPOS);
    }

    public static TempoMap withChanges(double defaultTicksPerSecond, NavigableMap<Long, Double> changes) {
        int size = changes.size();
        long[] ticks = new long[size];
        double[] tempos = new double[size];
        int i = 0;
        for (var entry : changes.entrySet()) {
            ticks[i] = entry.getKey();
            tempos[i] = entry.getValue() > 0 ? entry.getValue() : defaultTicksPerSecond;
            i++;
        }
        double safe = defaultTicksPerSecond > 0 ? defaultTicksPerSecond : 10.0;
        return new TempoMap(safe, ticks, tempos);
    }

    public double getTicksPerSecondAt(double tick) {
        int low = 0;
        int high = changeTicks.length - 1;
        int result = -1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (changeTicks[mid] <= tick) {
                result = mid;
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        return result >= 0 ? ticksPerSecond[result] : defaultTicksPerSecond;
    }

    /**
     * Total real seconds required to advance from tick 0 to {@code endTick},
     * integrating over tempo changes.
     */
    public double secondsFor(double endTick) {
        if (endTick <= 0) {
            return 0.0;
        }
        double seconds = 0.0;
        double previousTick = 0.0;
        double previousTempo = defaultTicksPerSecond;
        int i = 0;
        while (i < changeTicks.length && changeTicks[i] < endTick) {
            double segmentEnd = changeTicks[i];
            if (segmentEnd > previousTick) {
                seconds += (segmentEnd - previousTick) / previousTempo;
            }
            previousTempo = ticksPerSecond[i];
            previousTick = segmentEnd;
            i++;
        }
        if (endTick > previousTick) {
            seconds += (endTick - previousTick) / previousTempo;
        }
        return seconds;
    }

    /**
     * Advances {@code startTick} by {@code deltaSeconds} of real time,
     * integrating over tempo changes instead of assuming the tempo at the
     * start holds for the whole step. Never returns a negative tick.
     */
    public double advance(double startTick, double deltaSeconds) {
        double position = Math.max(0.0, startTick);
        if (deltaSeconds <= 0) {
            return position;
        }
        double remaining = deltaSeconds;
        // At most one iteration per tempo segment (plus the tail segment).
        for (int guard = 0; guard <= changeTicks.length; guard++) {
            double tempo = getTicksPerSecondAt(position);
            double segmentEnd = nextChangeAfter(position);
            double secondsToEnd = Double.isInfinite(segmentEnd)
                    ? Double.POSITIVE_INFINITY
                    : (segmentEnd - position) / tempo;
            if (remaining < secondsToEnd) {
                return position + remaining * tempo;
            }
            remaining -= secondsToEnd;
            position = segmentEnd;
            if (remaining <= 0) {
                return position;
            }
        }
        return position;
    }

    /** The first tempo-change tick strictly after {@code tick}, or +infinity. */
    private double nextChangeAfter(double tick) {
        int low = 0;
        int high = changeTicks.length - 1;
        int result = changeTicks.length;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (changeTicks[mid] > tick) {
                result = mid;
                high = mid - 1;
            } else {
                low = mid + 1;
            }
        }
        return result < changeTicks.length ? changeTicks[result] : Double.POSITIVE_INFINITY;
    }

    public double getDefaultTicksPerSecond() {
        return defaultTicksPerSecond;
    }
}
