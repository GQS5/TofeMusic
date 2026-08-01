package com.tofemusic.gui.ux;

/**
 * Pure, Bukkit-free cyclic gradient. Interpolates between an ordered list of
 * color stops (Color1 -> Color2 -> Color3 -> Color1 -> ...) and advances the
 * phase from wall-clock time, so the same animator can drive many overlays with
 * a single shared time base. Colors are packed as 0xRRGGBB ints.
 */
public final class GradientAnimator {

    private final int[] stops;
    private final long cycleMillis;
    private final long phaseMillis;

    public GradientAnimator(int[] stops, long cycleMillis) {
        this(stops, cycleMillis, 0);
    }

    public GradientAnimator(int[] stops, long cycleMillis, long phaseMillis) {
        if (stops == null || stops.length == 0) {
            throw new IllegalArgumentException("gradient needs at least one color stop");
        }
        this.stops = stops.clone();
        this.cycleMillis = Math.max(1, cycleMillis);
        this.phaseMillis = phaseMillis;
    }

    /** Linear interpolation between two 0xRRGGBB colors; t in [0, 1]. */
    public static int lerp(int from, int to, double t) {
        if (t <= 0.0) {
            return from;
        }
        if (t >= 1.0) {
            return to;
        }
        int r = (from >>> 16) & 0xFF;
        int g = (from >>> 8) & 0xFF;
        int b = from & 0xFF;
        int tr = (to >>> 16) & 0xFF;
        int tg = (to >>> 8) & 0xFF;
        int tb = to & 0xFF;
        int outR = (int) Math.round(r + (tr - r) * t);
        int outG = (int) Math.round(g + (tg - g) * t);
        int outB = (int) Math.round(b + (tb - b) * t);
        return (outR << 16) | (outG << 8) | outB;
    }

    /** Scales each channel by factor (0..1); used for fade in/out dimming. */
    public static int scale(int rgb, double factor) {
        if (factor <= 0.0) {
            return 0;
        }
        if (factor >= 1.0) {
            return rgb;
        }
        int r = (int) Math.round(((rgb >>> 16) & 0xFF) * factor);
        int g = (int) Math.round(((rgb >>> 8) & 0xFF) * factor);
        int b = (int) Math.round((rgb & 0xFF) * factor);
        return (r << 16) | (g << 8) | b;
    }

    /**
     * Normalized position within one cycle at a wall time, in [0, 1). The
     * cycle repeats endlessly, so position(t) == position(t + cycleMillis).
     */
    public double positionAt(long nowMillis) {
        long time = (nowMillis + phaseMillis) % cycleMillis;
        if (time < 0) {
            time += cycleMillis;
        }
        return (double) time / cycleMillis;
    }

    /**
     * Interpolated gradient color at a normalized cycle position. Positions
     * outside [0, 1) wrap. With N stops the color moves through each adjacent
     * pair and wraps back from the last stop to the first.
     */
    public int colorAtPosition(double position) {
        double p = position % 1.0;
        if (p < 0.0) {
            p += 1.0;
        }
        if (stops.length == 1) {
            return stops[0];
        }
        double segment = p * stops.length;
        int index = (int) Math.floor(segment);
        double t = segment - index;
        return lerp(stops[index % stops.length], stops[(index + 1) % stops.length], t);
    }

    /** The gradient color at a wall time (cycling / repeat behavior built in). */
    public int colorAt(long nowMillis) {
        return colorAtPosition(positionAt(nowMillis));
    }

    public int stopCount() {
        return stops.length;
    }
}
