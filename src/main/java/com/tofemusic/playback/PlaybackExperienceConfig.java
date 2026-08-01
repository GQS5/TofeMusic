package com.tofemusic.playback;

public record PlaybackExperienceConfig(
        boolean fadeEnabled,
        long fadeDurationMillis
) {
    public static final long DEFAULT_FADE_DURATION_MS = 2000;

    public PlaybackExperienceConfig {
        if (fadeDurationMillis <= 0) {
            fadeDurationMillis = DEFAULT_FADE_DURATION_MS;
        }
    }

    public static PlaybackExperienceConfig disabled() {
        return new PlaybackExperienceConfig(false, 0);
    }

    public static PlaybackExperienceConfig defaults() {
        return new PlaybackExperienceConfig(true, DEFAULT_FADE_DURATION_MS);
    }
}
