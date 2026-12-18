package com.tofemusic.modules.individual;

import com.tofemusic.model.RepeatMode;
import com.tofemusic.stats.PlayerStats;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The Individual module's developer API, published through the core
 * {@code ServiceRegistry} so other modules or plugins can drive one player's
 * personal playback without touching the engine.
 *
 * <h2>Thread affinity</h2>
 * Every method is safe from any thread, including the server thread, region
 * threads and the playback owner thread:
 * <ul>
 *   <li>In-memory reads ({@link #status}, {@link #queue}, {@link #volume},
 *       {@link #speed}, {@link #repeat}, {@link #favorites}, {@link #statistics})
 *       return immediately and never block on the engine.</li>
 *   <li>Playback calls return a {@link CompletableFuture} that completes on the
 *       playback owner thread (or the calling thread when the request is
 *       rejected immediately). Callers must not block the owner thread waiting
 *       on these futures - inside a playback listener, use the callback.</li>
 *   <li>The service never touches Bukkit {@code Player} state; it only uses
 *       ids, so it is Folia-safe by construction.</li>
 * </ul>
 */
public interface IndividualPlaybackService {

    /** Starts {@code songId} for the player, replacing their Individual session. */
    CompletableFuture<IndividualResult> play(UUID playerId, String songId);

    /** Plays a playlist sequentially through the Individual queue. */
    CompletableFuture<IndividualResult> playPlaylist(UUID playerId, String playlistName);

    /**
     * Appends {@code songId} to the player's queue, or starts it when nothing is
     * playing.
     */
    CompletableFuture<IndividualResult> enqueue(UUID playerId, String songId);

    /** Stops playback and clears the player's Individual session. */
    CompletableFuture<IndividualResult> stop(UUID playerId);

    CompletableFuture<IndividualResult> pause(UUID playerId);

    CompletableFuture<IndividualResult> resume(UUID playerId);

    /** Skips to the next queued song (wraps when repeat is ALL). */
    CompletableFuture<IndividualResult> next(UUID playerId);

    /** Returns to the previous song (the current one goes back in the queue). */
    CompletableFuture<IndividualResult> previous(UUID playerId);

    /** Removes the queued song at the 1-based {@code position}. */
    CompletableFuture<IndividualResult> removeFromQueue(UUID playerId, int position);

    /**
     * Removes the queued song at {@code position} only if it is still
     * {@code expectedSong}, in one step: a song that finished meanwhile cannot
     * make the click remove a different entry.
     */
    default CompletableFuture<IndividualResult> removeFromQueue(UUID playerId, int position, String expectedSong) {
        return removeFromQueue(playerId, position);
    }

    /** Removes every queued song (the current one keeps playing). */
    CompletableFuture<IndividualResult> clearQueue(UUID playerId);

    void fadeIn(UUID playerId);

    void fadeOut(UUID playerId);

    /** Persisted volume, 0-100. */
    int volume(UUID playerId);

    /** Persists a new volume (clamped and rounded by the settings model). */
    void setVolume(UUID playerId, int volume);

    /** Persisted playback speed multiplier. */
    double speed(UUID playerId);

    /** Persists a new playback speed (snapped to an allowed value). */
    void setSpeed(UUID playerId, double speed);

    /** The live repeat mode of the player's session. */
    RepeatMode repeat(UUID playerId);

    /** Sets repeat OFF / ONE / ALL and persists it as the player's preference. */
    RepeatMode setRepeat(UUID playerId, RepeatMode mode);

    /** A best-effort snapshot of the session; empty when the player has none. */
    Optional<IndividualStatus> status(UUID playerId);

    /**
     * The live playback position of the player's Individual session, read from
     * the engine without blocking. Completes with an empty value when the player
     * has no Individual session or nothing is active. Progress displays (the GUI
     * player screen) use this instead of reaching into the engine.
     */
    default CompletableFuture<Optional<IndividualProgress>> progress(UUID playerId) {
        return CompletableFuture.completedFuture(Optional.empty());
    }

    /** The songs waiting behind the current one. */
    List<String> queue(UUID playerId);

    Set<String> favorites(UUID playerId);

    /** Flips a favorite through the shared favorites storage; true when added. */
    boolean toggleFavorite(UUID playerId, String songId);

    /**
     * Adds a favorite; true when it was not a favorite before. The default
     * implementation goes through {@link #toggleFavorite}; the manager writes
     * the favorites storage directly so the check and the change are one step.
     */
    default boolean addFavorite(UUID playerId, String songId) {
        return playerId != null && songId != null
                && !favorites(playerId).contains(songId) && toggleFavorite(playerId, songId);
    }

    /** Removes a favorite; true when it was a favorite before. */
    default boolean removeFavorite(UUID playerId, String songId) {
        return playerId != null && songId != null
                && favorites(playerId).contains(songId) && !toggleFavorite(playerId, songId);
    }

    /** The player's accumulated statistics from the shared stats storage. */
    PlayerStats statistics(UUID playerId);
}
