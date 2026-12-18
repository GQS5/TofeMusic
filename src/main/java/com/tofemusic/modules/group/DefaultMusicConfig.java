package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;

/**
 * Persisted configuration of the Default Music system: how long a transition
 * waits for the engine's fade envelope, and how the default playlist repeats.
 *
 * <p>The fade duration is the scheduling delay used between "fade the outgoing
 * source out" and "stop it / start the next one". The audible gain envelope is
 * produced by the playback engine's fade manager; both are seeded from the
 * same {@code playback.fade.duration} setting, so they line up by default. A
 * value of {@code 0} disables fades and transitions become immediate handoffs.
 * The value is clamped to {@link #MAX_FADE_MILLIS} so a bad file cannot stall a
 * player's music for minutes.</p>
 */
public record DefaultMusicConfig(long fadeMillis, RepeatMode repeat) {

    public static final long DEFAULT_FADE_MILLIS = 2000L;
    public static final long MAX_FADE_MILLIS = 30_000L;

    public DefaultMusicConfig {
        fadeMillis = Math.max(0L, Math.min(MAX_FADE_MILLIS, fadeMillis));
        repeat = repeat == null ? RepeatMode.ALL : repeat;
    }

    public static DefaultMusicConfig defaults() {
        return new DefaultMusicConfig(DEFAULT_FADE_MILLIS, RepeatMode.ALL);
    }

    public double fadeSeconds() {
        return fadeMillis / 1000.0;
    }

    public DefaultMusicConfig withFadeMillis(long millis) {
        return new DefaultMusicConfig(millis, repeat);
    }

    public DefaultMusicConfig withRepeat(RepeatMode mode) {
        return new DefaultMusicConfig(fadeMillis, mode);
    }

    /** Parses {@code off/none}, {@code one} or {@code all}; null when unknown. */
    public static RepeatMode parseRepeat(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "off", "none" -> RepeatMode.NONE;
            case "one" -> RepeatMode.ONE;
            case "all" -> RepeatMode.ALL;
            default -> null;
        };
    }
}
