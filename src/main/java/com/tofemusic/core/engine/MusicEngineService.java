package com.tofemusic.core.engine;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The only way modules touch playback. It speaks in the public MusicAPI
 * vocabulary (song ids, states, receipts) and never exposes engine threads,
 * sessions or internal state, so modules can play, stop and observe music
 * without reaching into the engine.
 *
 * <p>Every method is safe to call from any thread: reads and writes are
 * dispatched internally to the playback owner. {@link #observe} callbacks run
 * on the playback owner thread, so they must stay short and must not block.</p>
 *
 * <p>Group sessions (shared or per-player independent) are a separate future
 * contract; see {@link GroupSessionService}.</p>
 */
public interface MusicEngineService {

    /** Starts {@code songId} for one player, replacing their current session. */
    CompletableFuture<Receipt> play(UUID playerId, String songId, PlaybackOptions options);

    /**
     * Starts {@code songId} at {@code startTick} ticks into the song, skipping
     * earlier notes. Used by Group SYNC sessions for listeners joining a song
     * that is already playing.
     */
    default CompletableFuture<Receipt> playAt(UUID playerId, String songId, PlaybackOptions options,
                                              double startTick) {
        return play(playerId, songId, options);
    }

    /** Stops whatever the player is listening to; true when a session ended. */
    CompletableFuture<Boolean> stop(UUID playerId);

    /**
     * Stops the player's playback only while {@code sessionId} is the session
     * playing. Use it for late or stale paths: it never stops a newer session
     * and never cancels a newer pending start.
     */
    CompletableFuture<Boolean> stopSession(UUID playerId, UUID sessionId);

    /** Pauses the player's session; true when it is now paused. */
    CompletableFuture<Boolean> pause(UUID playerId);

    /** Resumes the player's paused session; true when it is now playing. */
    CompletableFuture<Boolean> resume(UUID playerId);

    /** The player's live playback snapshot, empty when nothing is active. */
    CompletableFuture<Optional<Status>> status(UUID playerId);

    /**
     * Registers a playback observer. The returned handle removes the listener;
     * tracking it as a module resource guarantees that. Callbacks arrive on the
     * playback owner thread.
     */
    AutoCloseable observe(PlaybackListener listener);

    /** The player's session repeat mode. */
    RepeatMode repeat(UUID playerId);

    /** Stores the player's session repeat mode; returns the stored mode. */
    RepeatMode setRepeat(UUID playerId, RepeatMode mode);

    /** Every song id in the library (in-memory, safe for completion). */
    Collection<String> songIds();

    /** The parsed song when it is already cached; never loads from disk. */
    default Optional<com.tofemusic.model.Song> cachedSong(String songId) {
        return Optional.empty();
    }

    /** Starts a fade-in (a no-op when fades are disabled). */
    void fadeIn(UUID playerId);

    /** Starts a fade-out (a no-op when fades are disabled). */
    void fadeOut(UUID playerId);

    /** Cancels an in-flight fade. */
    void cancelFade(UUID playerId);

    /** Cheap engine-wide counters for module reports. */
    Snapshot snapshot();

    /** Per-call playback options. */
    /**
     * {@code personalSpeed}: whether the listener's personal speed setting
     * applies. Sessions on a shared timeline use {@link #managed()} and run at
     * 1.0×, so one listener's speed can never end the song for everybody.
     */
    record PlaybackOptions(boolean loop, boolean personalSpeed) {

        public PlaybackOptions(boolean loop) {
            this(loop, true);
        }

        /** One play at a fixed 1.0× speed (Group and Default Music sessions). */
        public static PlaybackOptions managed() {
            return new PlaybackOptions(false, false);
        }

        public static PlaybackOptions once() {
            return new PlaybackOptions(false);
        }

        public static PlaybackOptions looping() {
            return new PlaybackOptions(true);
        }
    }

    /** What happened to a play request. */
    sealed interface Receipt permits Started, Rejected, Superseded {

        String songId();
    }

    /**
     * The session started. {@code sessionId} identifies that engine session,
     * so a module can ignore callbacks from a session it no longer owns.
     */
    record Started(String songId, UUID sessionId) implements Receipt {
    }

    record Rejected(String songId, String reason) implements Receipt {
    }

    /**
     * A newer play or stop request for the same player (from any owner) was
     * made while this one was loading, so nothing was started for it.
     */
    record Superseded(String songId) implements Receipt {
    }

    /** Live state of one player's playback. */
    record Status(String songId, String artist, PlaybackState state,
                  double positionSeconds, double lengthSeconds) {

        public boolean isActive() {
            return state == PlaybackState.PLAYING || state == PlaybackState.PAUSED;
        }
    }

    /** Engine-wide counters, never internal details. */
    record Snapshot(int activeSessions, long notesPlayed, int cachedSongs) {
    }
}
