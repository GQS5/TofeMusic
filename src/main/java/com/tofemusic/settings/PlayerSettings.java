package com.tofemusic.settings;

import com.tofemusic.model.RepeatMode;

import java.util.List;

/**
 * Immutable per-player settings snapshot. Every field is a value type and the
 * record normalizes its inputs, so a snapshot can never hold an out-of-domain
 * value (volume is clamped to 0-100 and rounded to a 10% step, speed snaps to
 * the nearest allowed value, page size snaps to the allowed page-size cycle).
 *
 * <p>{@link #next}/{@link #previous} return new snapshots and never mutate
 * {@code this} — the same pattern as {@link RepeatMode#next()}. Boolean
 * settings toggle in both directions; the cyclic settings (speed, repeat,
 * overlay style, page size) wrap around; volume is clamped at its bounds.
 */
public record PlayerSettings(
        int volume,
        double playbackSpeed,
        RepeatMode repeatMode,
        boolean shuffle,
        boolean overlayEnabled,
        OverlayStyle overlayStyle,
        boolean autoResume,
        boolean autoPlayNext,
        int pageSize,
        boolean actionBarEnabled,
        boolean discoEnabled) {

    public static final int VOLUME_MIN = 0;
    public static final int VOLUME_MAX = 100;
    public static final int VOLUME_STEP = 10;

    /** The allowed playback-speed values, in cycle order. */
    public static final List<Double> SPEEDS = List.of(0.5, 0.75, 1.0, 1.25, 1.5, 2.0);

    /** The allowed per-player page-size values, in cycle order (whole content rows). */
    public static final List<Integer> PAGE_SIZES = List.of(9, 18, 27, 36);

    public PlayerSettings {
        volume = normalizeVolume(volume);
        playbackSpeed = nearestSpeed(playbackSpeed);
        repeatMode = repeatMode == null ? RepeatMode.NONE : repeatMode;
        overlayStyle = overlayStyle == null ? OverlayStyle.BOSSBAR : overlayStyle;
        pageSize = nearestPageSize(pageSize);
    }

    public PlayerSettings(int volume, double playbackSpeed, RepeatMode repeatMode, boolean shuffle,
                          boolean overlayEnabled, OverlayStyle overlayStyle, boolean autoResume,
                          boolean autoPlayNext, int pageSize) {
        this(volume, playbackSpeed, repeatMode, shuffle, overlayEnabled, overlayStyle,
                autoResume, autoPlayNext, pageSize, true, true);
    }

    /** Defaults used by {@code PlayerSettings.defaults()}. */
    private static final int DEFAULT_PAGE_SIZE = 36;

    public static PlayerSettings defaults() {
        return defaults(DEFAULT_PAGE_SIZE);
    }

    /** Defaults with the server-configured page size for new players. */
    public static PlayerSettings defaults(int pageSize) {
        return defaults(pageSize, OverlayStyle.BOSSBAR);
    }

    /** Defaults with the server-configured page size and overlay channel. */
    public static PlayerSettings defaults(int pageSize, OverlayStyle overlayStyle) {
        return new PlayerSettings(VOLUME_MAX, 1.0, RepeatMode.NONE, false, true,
                overlayStyle == null ? OverlayStyle.BOSSBAR : overlayStyle, false, false, pageSize, true, true);
    }

    /** The next snapshot when the given setting is advanced (left-click). */
    public PlayerSettings next(SettingKey key) {
        return switch (key) {
            case VOLUME -> withVolume(Math.min(VOLUME_MAX, volume + VOLUME_STEP));
            case SPEED -> withSpeed(cycleForward(playbackSpeed, SPEEDS));
            case REPEAT -> withRepeat(repeatMode.next());
            case SHUFFLE -> withShuffle(!shuffle);
            case OVERLAY_ENABLED -> withOverlayEnabled(!overlayEnabled);
            case OVERLAY_STYLE -> withOverlayStyle(cycleForward(overlayStyle, OverlayStyle.values()));
            case AUTO_RESUME -> withAutoResume(!autoResume);
            case AUTO_PLAY_NEXT -> withAutoPlayNext(!autoPlayNext);
            case PAGE_SIZE -> withPageSize(cycleForward(pageSize, PAGE_SIZES));
            case ACTION_BAR -> withActionBarEnabled(!actionBarEnabled);
            case DISCO -> withDiscoEnabled(!discoEnabled);
        };
    }

    /**
     * The previous snapshot when the setting is reversed (right-click). Boolean
     * settings toggle just like {@link #next}; cyclic settings wrap backwards.
     */
    public PlayerSettings previous(SettingKey key) {
        return switch (key) {
            case VOLUME -> withVolume(Math.max(VOLUME_MIN, volume - VOLUME_STEP));
            case SPEED -> withSpeed(cycleBackward(playbackSpeed, SPEEDS));
            case REPEAT -> withRepeat(previousRepeat(repeatMode));
            case SHUFFLE -> withShuffle(!shuffle);
            case OVERLAY_ENABLED -> withOverlayEnabled(!overlayEnabled);
            case OVERLAY_STYLE -> withOverlayStyle(cycleBackward(overlayStyle, OverlayStyle.values()));
            case AUTO_RESUME -> withAutoResume(!autoResume);
            case AUTO_PLAY_NEXT -> withAutoPlayNext(!autoPlayNext);
            case PAGE_SIZE -> withPageSize(cycleBackward(pageSize, PAGE_SIZES));
            case ACTION_BAR -> withActionBarEnabled(!actionBarEnabled);
            case DISCO -> withDiscoEnabled(!discoEnabled);
        };
    }

    private PlayerSettings withVolume(int volume) {
        return new PlayerSettings(volume, playbackSpeed, repeatMode, shuffle, overlayEnabled,
                overlayStyle, autoResume, autoPlayNext, pageSize, actionBarEnabled, discoEnabled);
    }

    private PlayerSettings withSpeed(double playbackSpeed) {
        return new PlayerSettings(volume, playbackSpeed, repeatMode, shuffle, overlayEnabled,
                overlayStyle, autoResume, autoPlayNext, pageSize, actionBarEnabled, discoEnabled);
    }

    private PlayerSettings withRepeat(RepeatMode repeatMode) {
        return new PlayerSettings(volume, playbackSpeed, repeatMode, shuffle, overlayEnabled,
                overlayStyle, autoResume, autoPlayNext, pageSize, actionBarEnabled, discoEnabled);
    }

    private PlayerSettings withShuffle(boolean shuffle) {
        return new PlayerSettings(volume, playbackSpeed, repeatMode, shuffle, overlayEnabled,
                overlayStyle, autoResume, autoPlayNext, pageSize, actionBarEnabled, discoEnabled);
    }

    private PlayerSettings withOverlayEnabled(boolean overlayEnabled) {
        return new PlayerSettings(volume, playbackSpeed, repeatMode, shuffle, overlayEnabled,
                overlayStyle, autoResume, autoPlayNext, pageSize, actionBarEnabled, discoEnabled);
    }

    private PlayerSettings withOverlayStyle(OverlayStyle overlayStyle) {
        return new PlayerSettings(volume, playbackSpeed, repeatMode, shuffle, overlayEnabled,
                overlayStyle, autoResume, autoPlayNext, pageSize, actionBarEnabled, discoEnabled);
    }

    private PlayerSettings withAutoResume(boolean autoResume) {
        return new PlayerSettings(volume, playbackSpeed, repeatMode, shuffle, overlayEnabled,
                overlayStyle, autoResume, autoPlayNext, pageSize, actionBarEnabled, discoEnabled);
    }

    private PlayerSettings withAutoPlayNext(boolean autoPlayNext) {
        return new PlayerSettings(volume, playbackSpeed, repeatMode, shuffle, overlayEnabled,
                overlayStyle, autoResume, autoPlayNext, pageSize, actionBarEnabled, discoEnabled);
    }

    private PlayerSettings withPageSize(int pageSize) {
        return new PlayerSettings(volume, playbackSpeed, repeatMode, shuffle, overlayEnabled,
                overlayStyle, autoResume, autoPlayNext, pageSize, actionBarEnabled, discoEnabled);
    }

    private PlayerSettings withActionBarEnabled(boolean actionBarEnabled) {
        return new PlayerSettings(volume, playbackSpeed, repeatMode, shuffle, overlayEnabled,
                overlayStyle, autoResume, autoPlayNext, pageSize, actionBarEnabled, discoEnabled);
    }

    private PlayerSettings withDiscoEnabled(boolean discoEnabled) {
        return new PlayerSettings(volume, playbackSpeed, repeatMode, shuffle, overlayEnabled,
                overlayStyle, autoResume, autoPlayNext, pageSize, actionBarEnabled, discoEnabled);
    }

    private static RepeatMode previousRepeat(RepeatMode mode) {
        return switch (mode) {
            case NONE -> RepeatMode.ALL;
            case ONE -> RepeatMode.NONE;
            case ALL -> RepeatMode.ONE;
        };
    }

    private static double cycleForward(double current, List<Double> values) {
        int idx = nearestIndex(current, values);
        return values.get(Math.floorMod(idx + 1, values.size()));
    }

    private static double cycleBackward(double current, List<Double> values) {
        int idx = nearestIndex(current, values);
        return values.get(Math.floorMod(idx - 1, values.size()));
    }

    private static int cycleForward(int current, List<Integer> values) {
        int idx = nearestIndex(current, values);
        return values.get(Math.floorMod(idx + 1, values.size()));
    }

    private static int cycleBackward(int current, List<Integer> values) {
        int idx = nearestIndex(current, values);
        return values.get(Math.floorMod(idx - 1, values.size()));
    }

    private static <T> T cycleForward(T current, T[] values) {
        int idx = indexOf(current, values);
        return values[Math.floorMod(idx + 1, values.length)];
    }

    private static <T> T cycleBackward(T current, T[] values) {
        int idx = indexOf(current, values);
        return values[Math.floorMod(idx - 1, values.length)];
    }

    private static <T> int indexOf(T needle, T[] values) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(needle)) {
                return i;
            }
        }
        return 0;
    }

    private static int nearestIndex(double value, List<Double> values) {
        int best = 0;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < values.size(); i++) {
            double dist = Math.abs(values.get(i) - value);
            if (dist < bestDist) {
                bestDist = dist;
                best = i;
            }
        }
        return best;
    }

    private static int nearestIndex(int value, List<Integer> values) {
        int best = 0;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < values.size(); i++) {
            int dist = Math.abs(values.get(i) - value);
            if (dist < bestDist) {
                bestDist = dist;
                best = i;
            }
        }
        return best;
    }

    /**
     * Snaps a page size down to a supported value: never larger than what was
     * asked for, so a server-configured cap is never exceeded.
     */
    private static int nearestPageSize(int value) {
        int best = PAGE_SIZES.get(0);
        for (int size : PAGE_SIZES) {
            if (size <= value) {
                best = size;
            }
        }
        return best;
    }

    private static int normalizeVolume(int value) {
        if (value <= VOLUME_MIN) {
            return VOLUME_MIN;
        }
        if (value >= VOLUME_MAX) {
            return VOLUME_MAX;
        }
        return Math.round(value / (float) VOLUME_STEP) * VOLUME_STEP;
    }

    private static double nearestSpeed(double value) {
        return SPEEDS.get(nearestIndex(value, SPEEDS));
    }
}
