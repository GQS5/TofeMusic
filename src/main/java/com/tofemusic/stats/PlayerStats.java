package com.tofemusic.stats;

import com.tofemusic.model.PlaybackState;

import java.util.List;
import java.util.Map;

/**
 * Immutable per-player statistics snapshot. The GUI (and any future
 * command/integration consumer) renders these values without ever seeing the
 * tracker's mutable state. Every collection is defensively copied at
 * construction, so a snapshot can never be mutated after creation.
 *
 * @param totalListeningMillis accumulated playing time (paused time excluded)
 * @param songsPlayed          lifetime play count (each song start counts once)
 * @param mostPlayedSong       the player's most-played song id, or null
 * @param mostPlayedSongCount  how many times that song was played (0 when none)
 * @param mostPlayedArtist     the most-played author name, or null
 * @param recentlyPlayed       song ids most recently started, newest first (capped)
 * @param firstSeen            song id -> first-seen timestamp millis
 * @param currentPlayback      a frozen copy of the playback info last observed
 */
public record PlayerStats(
        long totalListeningMillis,
        int songsPlayed,
        String mostPlayedSong,
        int mostPlayedSongCount,
        String mostPlayedArtist,
        List<String> recentlyPlayed,
        Map<String, Long> firstSeen,
        CurrentPlayback currentPlayback) {

    /** How many recent plays are retained (per-player). */
    public static final int RECENT_CAP = 20;

    public PlayerStats {
        recentlyPlayed = recentlyPlayed == null ? List.of() : List.copyOf(recentlyPlayed);
        firstSeen = firstSeen == null ? Map.of() : Map.copyOf(firstSeen);
        currentPlayback = currentPlayback == null ? CurrentPlayback.none() : currentPlayback;
        mostPlayedSongCount = Math.max(0, mostPlayedSongCount);
    }

    public static PlayerStats empty() {
        return new PlayerStats(0, 0, null, 0, null, List.of(), Map.of(), CurrentPlayback.none());
    }

    /**
     * Frozen view of what was playing when the snapshot was taken. Live values
     * (progress bar, countdown) are rendered from the session by the GUI; this
     * record exists so the snapshot itself carries current playback info.
     */
    public record CurrentPlayback(
            String songId,
            String artist,
            PlaybackState state,
            long startedAtMillis) {

        public CurrentPlayback {
            state = state == null ? PlaybackState.STOPPED : state;
        }

        public static CurrentPlayback none() {
            return new CurrentPlayback(null, null, PlaybackState.STOPPED, 0);
        }

        public boolean isActive() {
            return state == PlaybackState.PLAYING && songId != null;
        }
    }
}
