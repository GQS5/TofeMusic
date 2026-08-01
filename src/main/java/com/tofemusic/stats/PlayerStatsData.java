package com.tofemusic.stats;

import com.tofemusic.model.PlaybackState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Mutable per-player accumulation, guarded by its own lock. Playback listener
 * callbacks (owner thread) and GUI snapshot reads (entity thread) both touch
 * the same instance, so every mutation and read is synchronized on {@code this}.
 *
 * <p>Persisted fields (listening time, play counts, recents, first-seen) are
 * serialized by {@link StatsYaml}; the session-tracking fields are runtime-only
 * and never written to disk.
 */
final class PlayerStatsData {

    private final Object lock = new Object();

    private long listeningMillis;
    private int songsPlayed;
    private final Map<String, Integer> songPlays = new HashMap<>();
    private final Map<String, Integer> artistPlays = new HashMap<>();
    private final List<String> recent = new ArrayList<>();
    private final Map<String, Long> firstSeen = new HashMap<>();

    private long sessionStartedAt;
    private String currentSongId;
    private String currentArtist;
    private PlaybackState state = PlaybackState.STOPPED;

    PlayerStatsData() {
    }

    void recordSongStart(String songId, String artist, long nowMillis) {
        synchronized (lock) {
            if (songId == null) {
                return;
            }
            songsPlayed++;
            songPlays.merge(songId, 1, Integer::sum);
            if (artist != null && !artist.isBlank()) {
                artistPlays.merge(artist.trim(), 1, Integer::sum);
            }
            recent.remove(songId);
            recent.add(0, songId);
            while (recent.size() > PlayerStats.RECENT_CAP) {
                recent.remove(recent.size() - 1);
            }
            firstSeen.putIfAbsent(songId, nowMillis);
            sessionStartedAt = nowMillis;
            currentSongId = songId;
            currentArtist = artist == null ? null : artist.trim();
            state = PlaybackState.PLAYING;
        }
    }

    void pause(long nowMillis) {
        synchronized (lock) {
            finalizeElapsed(nowMillis);
            state = PlaybackState.PAUSED;
        }
    }

    void resume(long nowMillis) {
        synchronized (lock) {
            if (state == PlaybackState.PAUSED) {
                sessionStartedAt = nowMillis;
                state = PlaybackState.PLAYING;
            }
        }
    }

    void stop(long nowMillis) {
        synchronized (lock) {
            finalizeElapsed(nowMillis);
            currentSongId = null;
            currentArtist = null;
            state = PlaybackState.STOPPED;
        }
    }

    void finish(long nowMillis) {
        synchronized (lock) {
            finalizeElapsed(nowMillis);
            state = PlaybackState.FINISHED;
        }
    }

    PlayerStats snapshot() {
        synchronized (lock) {
            String mostPlayedSong = null;
            int mostPlayedSongCount = 0;
            for (Map.Entry<String, Integer> entry : songPlays.entrySet()) {
                if (best(entry.getValue(), entry.getKey(), mostPlayedSongCount, mostPlayedSong)) {
                    mostPlayedSong = entry.getKey();
                    mostPlayedSongCount = entry.getValue();
                }
            }
            String mostPlayedArtist = null;
            int mostPlayedArtistCount = 0;
            for (Map.Entry<String, Integer> entry : artistPlays.entrySet()) {
                if (best(entry.getValue(), entry.getKey(), mostPlayedArtistCount, mostPlayedArtist)) {
                    mostPlayedArtist = entry.getKey();
                    mostPlayedArtistCount = entry.getValue();
                }
            }
            return new PlayerStats(listeningMillis, songsPlayed, mostPlayedSong, mostPlayedSongCount,
                    mostPlayedArtist, List.copyOf(recent), new HashMap<>(firstSeen),
                    new PlayerStats.CurrentPlayback(currentSongId, currentArtist, state, sessionStartedAt));
        }
    }

    /** {@code true} when {@code (count, name)} beats {@code (bestCount, bestName)}. */
    private static boolean best(int count, String name, int bestCount, String bestName) {
        if (count != bestCount) {
            return count > bestCount;
        }
        return bestName == null || name.compareToIgnoreCase(bestName) < 0;
    }

    /** Accumulates elapsed playing time since the last start/resume, if any. */
    private void finalizeElapsed(long nowMillis) {
        if (sessionStartedAt > 0) {
            long elapsed = nowMillis - sessionStartedAt;
            if (elapsed > 0) {
                listeningMillis += elapsed;
            }
            sessionStartedAt = 0;
        }
    }

    // ------------------------------------------------------------------
    // Persisted-field accessors (used by StatsYaml)
    // ------------------------------------------------------------------

    long listeningMillis() {
        synchronized (lock) {
            return listeningMillis;
        }
    }

    int songsPlayed() {
        synchronized (lock) {
            return songsPlayed;
        }
    }

    Map<String, Integer> songPlays() {
        synchronized (lock) {
            return new HashMap<>(songPlays);
        }
    }

    Map<String, Integer> artistPlays() {
        synchronized (lock) {
            return new HashMap<>(artistPlays);
        }
    }

    List<String> recentlyPlayed() {
        synchronized (lock) {
            return new ArrayList<>(recent);
        }
    }

    Map<String, Long> firstSeen() {
        synchronized (lock) {
            return new HashMap<>(firstSeen);
        }
    }

    void restore(long listeningMillis, int songsPlayed, Map<String, Integer> songPlays,
                 Map<String, Integer> artistPlays, List<String> recent, Map<String, Long> firstSeen) {
        synchronized (lock) {
            this.listeningMillis = Math.max(0, listeningMillis);
            this.songsPlayed = Math.max(0, songsPlayed);
            this.songPlays.clear();
            if (songPlays != null) {
                songPlays.forEach((k, v) -> this.songPlays.put(k, Math.max(0, v)));
            }
            this.artistPlays.clear();
            if (artistPlays != null) {
                artistPlays.forEach((k, v) -> this.artistPlays.put(k, Math.max(0, v)));
            }
            this.recent.clear();
            if (recent != null) {
                this.recent.addAll(recent);
            }
            this.firstSeen.clear();
            if (firstSeen != null) {
                this.firstSeen.putAll(firstSeen);
            }
        }
    }
}
