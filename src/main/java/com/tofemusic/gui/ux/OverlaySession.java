package com.tofemusic.gui.ux;

/**
 * Pure, Bukkit-free per-player overlay state machine: fade in, hold, fade out,
 * then expire. All times are milliseconds supplied by the caller (the global
 * ticker in production, a fake clock in tests).
 */
public final class OverlaySession {

    private final long durationMillis;
    private final long fadeInMillis;
    private final long fadeOutMillis;

    private volatile String songName;
    private volatile String artist;
    private volatile long startedAtMillis;

    public OverlaySession(long durationMillis, long fadeInMillis, long fadeOutMillis) {
        this.durationMillis = Math.max(1, durationMillis);
        this.fadeInMillis = clamp(0, this.durationMillis / 2, fadeInMillis);
        this.fadeOutMillis = clamp(0, this.durationMillis / 2, fadeOutMillis);
    }

    private static long clamp(long min, long max, long value) {
        return Math.max(min, Math.min(max, value));
    }

    /** Starts (or restarts) the overlay for a song. Resets the timer. */
    public synchronized void show(String song, long nowMillis) {
        this.songName = song;
        this.artist = null;
        this.startedAtMillis = nowMillis;
    }

    /** Starts (or restarts) the overlay for a song with artist info. */
    public synchronized void show(String song, String artist, long nowMillis) {
        this.songName = song;
        this.artist = artist;
        this.startedAtMillis = nowMillis;
    }

    /** Dismisses the overlay immediately. */
    public synchronized void hide() {
        this.songName = null;
    }

    public boolean isActive() {
        return songName != null;
    }

    public String songName() {
        return songName;
    }

    public String artist() {
        return artist;
    }

    public long startedAtMillis() {
        return startedAtMillis;
    }

    public synchronized boolean isExpired(long nowMillis) {
        return isActive() && nowMillis - startedAtMillis >= durationMillis;
    }

    /**
     * Fade alpha in [0, 1]: 0 at the instant of show, ramping to 1 over
     * fadeInMillis, holding at 1, ramping back to 0 over fadeOutMillis, and 0
     * once the duration has elapsed.
     */
    public synchronized double alphaAt(long nowMillis) {
        if (songName == null) {
            return 0.0;
        }
        long t = nowMillis - startedAtMillis;
        if (t <= 0 || t >= durationMillis) {
            return 0.0;
        }
        if (t < fadeInMillis) {
            return (double) t / fadeInMillis;
        }
        long fadeOutStart = durationMillis - fadeOutMillis;
        if (t > fadeOutStart) {
            return (double) (durationMillis - t) / fadeOutMillis;
        }
        return 1.0;
    }
}
