package com.tofemusic.api.v1.defaultmusic;

import com.tofemusic.api.v1.RepeatMode;

/**
 * Immutable Default Music configuration.
 *
 * @param fadeMillis duration of each fade step in milliseconds; 0 means
 *                   immediate handoffs. Clamped to {@link #MAX_FADE_MILLIS}.
 * @param repeat     how default playlists repeat
 * @since 1.0
 */
public record DefaultMusicSettings(long fadeMillis, RepeatMode repeat) {

    /** The largest accepted fade duration. */
    public static final long MAX_FADE_MILLIS = 30_000L;

    public DefaultMusicSettings {
        fadeMillis = Math.max(0L, Math.min(MAX_FADE_MILLIS, fadeMillis));
        repeat = repeat == null ? RepeatMode.ALL : repeat;
    }
}
