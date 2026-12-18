package com.tofemusic.api.v1.individual;

import java.util.List;
import java.util.Optional;

/**
 * Immutable listening statistics of one player.
 *
 * @param totalListeningMillis accumulated playing time (paused time excluded)
 * @param songsPlayed          lifetime count of song starts
 * @param mostPlayedSong       most-played song id, or null
 * @param mostPlayedSongCount  how often that song was played
 * @param mostPlayedArtist     most-played author, or null
 * @param recentlyPlayed       recently started song ids, newest first (unmodifiable, capped)
 * @since 1.0
 */
public record ListeningStats(long totalListeningMillis, int songsPlayed, String mostPlayedSong,
                             int mostPlayedSongCount, String mostPlayedArtist,
                             List<String> recentlyPlayed) {

    public ListeningStats {
        totalListeningMillis = Math.max(0L, totalListeningMillis);
        songsPlayed = Math.max(0, songsPlayed);
        mostPlayedSongCount = Math.max(0, mostPlayedSongCount);
        recentlyPlayed = recentlyPlayed == null ? List.of() : List.copyOf(recentlyPlayed);
    }

    /** Statistics of a player with no recorded listening. */
    public static ListeningStats empty() {
        return new ListeningStats(0L, 0, null, 0, null, List.of());
    }

    public Optional<String> topSong() {
        return Optional.ofNullable(mostPlayedSong);
    }

    public Optional<String> topArtist() {
        return Optional.ofNullable(mostPlayedArtist);
    }
}
