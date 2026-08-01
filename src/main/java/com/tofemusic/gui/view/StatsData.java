package com.tofemusic.gui.view;

import com.tofemusic.model.PlaybackState;
import com.tofemusic.stats.PlayerStats;

/**
 * Immutable snapshot of the Statistics menu's data. The accumulated statistics
 * come from a {@link PlayerStats} snapshot (consumed via {@code StatsAPI});
 * the playback fields are live values taken from the player's current session
 * and are refreshed by the single global GUI ticker. The playlist count is
 * fetched from {@code PlaylistAPI.list()} when the view opens. Views are pure
 * render functions over this snapshot; all provisioning lives in the controller.
 */
public record StatsData(
        PlayerStats stats,
        String currentSongId,
        String currentArtist,
        PlaybackState state,
        long startedAtMillis,
        double positionSeconds,
        double lengthSeconds,
        int playlistCount,
        boolean loading,
        String error) {

    public StatsData {
        stats = stats == null ? PlayerStats.empty() : stats;
        state = state == null ? PlaybackState.STOPPED : state;
        positionSeconds = Math.max(0.0, positionSeconds);
        lengthSeconds = Math.max(0.0, lengthSeconds);
    }

    public static StatsData empty() {
        return new StatsData(PlayerStats.empty(), null, null, PlaybackState.STOPPED, 0, 0, 0, 0, false, null);
    }

    public static StatsData loadingState() {
        return new StatsData(PlayerStats.empty(), null, null, PlaybackState.STOPPED, 0, 0, 0, 0, true, null);
    }

    public static StatsData error(String message) {
        return new StatsData(PlayerStats.empty(), null, null, PlaybackState.STOPPED, 0, 0, 0, 0, false, message);
    }

    public static StatsData of(PlayerStats stats, String currentSongId, String currentArtist,
                               PlaybackState state, long startedAtMillis, double positionSeconds,
                               double lengthSeconds, int playlistCount) {
        return new StatsData(stats, currentSongId, currentArtist, state, startedAtMillis,
                positionSeconds, lengthSeconds, playlistCount, false, null);
    }

    public boolean hasError() {
        return error != null;
    }

    public boolean isLoading() {
        return loading && !hasError();
    }

    /** Whether a song is actively playing (drives the live progress rows). */
    public boolean isPlaying() {
        return state == PlaybackState.PLAYING && currentSongId != null && lengthSeconds > 0;
    }

    /** Progress as a 0.0..1.0 fraction of the current song. */
    public double progress() {
        if (!isPlaying() || lengthSeconds <= 0) {
            return 0.0;
        }
        return Math.min(1.0, positionSeconds / lengthSeconds);
    }

    /** Remaining playing time in seconds (0 when nothing is playing). */
    public double remainingSeconds() {
        if (!isPlaying()) {
            return 0.0;
        }
        return Math.max(0.0, lengthSeconds - positionSeconds);
    }
}
