package com.tofemusic.api.v1.individual;

import com.tofemusic.api.v1.MusicService;
import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.ServiceUnavailableException;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/**
 * Personal playback for one player at a time, available only in Individual
 * mode. Players are identified by UUID; no {@code Player} object is ever
 * needed or touched.
 *
 * <h2>Three kinds of method</h2>
 * <ol>
 *   <li><b>Asynchronous operations</b> return a {@link CompletionStage} of
 *       {@link IndividualResult}. They may be called from any thread and never
 *       block it. The stage never completes exceptionally: every failure is an
 *       {@link IndividualResult.Rejected}. Argument, availability and
 *       online-player checks complete the stage immediately on the calling
 *       thread, and so do the in-memory queue edits ({@code removeFromQueue},
 *       {@code clearQueue}). Playback changes complete later on TofeMusic's
 *       playback owner thread; playlist reads may complete on the storage
 *       thread. Treat the completion thread as unspecified and never as a
 *       player's entity thread.</li>
 *   <li><b>Synchronous operations</b> ({@code setVolume}, {@code setSpeed},
 *       {@code setRepeat}, {@code fadeIn}, {@code fadeOut},
 *       {@code addFavorite}, {@code removeFavorite}) apply the change in memory
 *       and return the {@link IndividualResult} directly. Persistence to disk
 *       happens in the background; a later write failure is logged by
 *       TofeMusic and not reported to the caller.</li>
 *   <li><b>Queries</b> read in-memory state, never block and may be called
 *       from any thread. They throw {@link ServiceUnavailableException} when
 *       the handle is invalid and {@link NullPointerException} for a null
 *       player id.</li>
 * </ol>
 *
 * <h2>Online players only</h2>
 * <p>A player's session, preferences, favorites and statistics are loaded
 * while they are online. Every operation for an offline player is rejected
 * with {@link IndividualResult.Reason#PLAYER_OFFLINE}; queries for an offline
 * player return empty values or defaults.</p>
 *
 * <h2>Follow-up work</h2>
 * <p>Completion callbacks do not run on the player's entity thread. To touch
 * the {@code Player} afterwards (send a message, open an inventory), schedule
 * it yourself, for example with {@code player.getScheduler().run(...)}, which
 * works on Paper and Folia. Never call {@code join()} or {@code get()} on a
 * returned stage from a server, region or entity thread.</p>
 *
 * @since 1.0
 */
public interface IndividualMusicService extends MusicService {

    // ------------------------------------------------------------------
    // Asynchronous playback operations
    // ------------------------------------------------------------------

    /**
     * Starts {@code songId} for the player, replacing their current Individual
     * session. Completes with {@link IndividualResult.Playing} or a rejection
     * ({@code UNKNOWN_SONG}, {@code PLAYBACK_FAILED}, {@code REPLACED}, ...).
     */
    CompletionStage<IndividualResult> play(UUID playerId, String songId);

    /**
     * Plays a playlist in order through the player's queue. Completes with
     * {@link IndividualResult.Playing} for the first song, or
     * {@code PLAYLIST_NOT_FOUND} / {@code PLAYLIST_EMPTY}.
     */
    CompletionStage<IndividualResult> playPlaylist(UUID playerId, String playlistName);

    /**
     * Appends a song to the player's queue; starts it when nothing is playing.
     * Completes with {@link IndividualResult.Queued} or
     * {@link IndividualResult.Playing}.
     */
    CompletionStage<IndividualResult> enqueue(UUID playerId, String songId);

    /** Stops playback and ends the session. Completes with {@link IndividualResult.Stopped}. */
    CompletionStage<IndividualResult> stop(UUID playerId);

    /** Pauses. Completes with {@link IndividualResult.Paused} or {@code NOTHING_PLAYING}. */
    CompletionStage<IndividualResult> pause(UUID playerId);

    /** Resumes. Completes with {@link IndividualResult.Resumed} or {@code NOTHING_PLAYING}. */
    CompletionStage<IndividualResult> resume(UUID playerId);

    /**
     * Skips to the next queued song (wraps around when repeat is ALL).
     * Completes with {@link IndividualResult.Playing}, {@code NO_SESSION} or
     * {@code EMPTY_QUEUE}.
     */
    CompletionStage<IndividualResult> next(UUID playerId);

    /**
     * Returns to the previous song; the current one goes back to the front of
     * the queue. Completes with {@link IndividualResult.Playing},
     * {@code NO_SESSION} or {@code EMPTY_QUEUE}.
     */
    CompletionStage<IndividualResult> previous(UUID playerId);

    /**
     * Removes the queued song at the 1-based {@code position}. Completes with
     * {@link IndividualResult.Removed} or {@code INVALID_ARGUMENT}.
     */
    CompletionStage<IndividualResult> removeFromQueue(UUID playerId, int position);

    /** Empties the queue; the current song keeps playing. Completes with {@link IndividualResult.Cleared}. */
    CompletionStage<IndividualResult> clearQueue(UUID playerId);

    /**
     * Reads the live playback position without blocking. Completes with an
     * empty value when nothing is playing, the player is offline, or the
     * module went away while the read was in flight. Never completes
     * exceptionally.
     *
     * @throws ServiceUnavailableException when the handle is already invalid
     */
    CompletionStage<Optional<PlaybackProgress>> progress(UUID playerId);

    // ------------------------------------------------------------------
    // Synchronous operations
    // ------------------------------------------------------------------

    /** Sets the volume preference (clamped to 0-100). Returns {@link IndividualResult.VolumeSet}. */
    IndividualResult setVolume(UUID playerId, int volume);

    /** Sets the speed preference (snapped to an allowed step). Returns {@link IndividualResult.SpeedSet}. */
    IndividualResult setSpeed(UUID playerId, double speed);

    /** Sets the repeat mode of the session and stores it as the player's preference. */
    IndividualResult setRepeat(UUID playerId, RepeatMode repeat);

    /** Starts a fade-in of the current playback. Returns {@link IndividualResult.FadeRequested}. */
    IndividualResult fadeIn(UUID playerId);

    /** Starts a fade-out of the current playback. Returns {@link IndividualResult.FadeRequested}. */
    IndividualResult fadeOut(UUID playerId);

    /** Adds a favorite. Returns {@link IndividualResult.FavoriteSet}. */
    IndividualResult addFavorite(UUID playerId, String songId);

    /** Removes a favorite. Returns {@link IndividualResult.FavoriteSet}. */
    IndividualResult removeFavorite(UUID playerId, String songId);

    // ------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------

    /** A snapshot of the player's session; empty when they have none. */
    Optional<PlaybackStatus> status(UUID playerId);

    /** The songs waiting behind the current one (unmodifiable). */
    List<String> queue(UUID playerId);

    /** The volume preference, 0-100. */
    int volume(UUID playerId);

    /** The speed preference. */
    double speed(UUID playerId);

    /** The live repeat mode of the player's session. */
    RepeatMode repeat(UUID playerId);

    /** The player's favorite song ids (unmodifiable). */
    Set<String> favorites(UUID playerId);

    /** True when the song is one of the player's favorites. */
    boolean isFavorite(UUID playerId, String songId);

    /** The player's listening statistics. */
    ListeningStats statistics(UUID playerId);
}
