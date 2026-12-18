package com.tofemusic.api;

import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface MusicAPI extends PlaybackOwner {

    /**
     * Asynchronously loads a song by name. The returned future never fails;
     * failures are reported through {@link SongLoadResult}. Parsing happens off
     * the calling thread and is single-flight per song id.
     */
    CompletableFuture<SongLoadResult> loadSong(String songName);

    Optional<Song> getCachedSong(String songName);

    Collection<String> listSongs();

    /** Plays with the loop policy embedded in the song metadata. */
    CompletableFuture<PlaybackStartResult> play(UUID playerId, String songName);

    CompletableFuture<PlaybackStartResult> play(UUID playerId, String songName, boolean loop);

    /**
     * Plays a song starting at {@code startTick} ticks (skipping earlier notes).
     * Platforms without seek support fall back to a normal start.
     */
    default CompletableFuture<PlaybackStartResult> play(UUID playerId, String songName, boolean loop,
                                                        double startTick) {
        return play(playerId, songName, loop);
    }

    /**
     * Like {@link #play(UUID, String, boolean, double)}; with
     * {@code personalSpeed} false the session runs at 1.0× regardless of the
     * listener's speed setting (shared timelines: Group and Default Music).
     */
    default CompletableFuture<PlaybackStartResult> play(UUID playerId, String songName, boolean loop,
                                                        double startTick, boolean personalSpeed) {
        return play(playerId, songName, loop, startTick);
    }

    /** Starts a session for an already-parsed song on the playback owner thread. */
    Optional<PlaybackSession> play(UUID playerId, Song song, LoopPolicy loopPolicy);

    /**
     * Non-blocking variant of {@link #play(UUID, Song, LoopPolicy)}. Safe to
     * call from the playback owner thread (e.g. inside a {@link PlaybackListener}
     * callback): the task is queued and the future completes on the owner thread.
     */
    CompletableFuture<PlaybackSession> playAsync(UUID playerId, Song song, LoopPolicy loopPolicy);

    /** Seek variant of {@link #playAsync(UUID, Song, LoopPolicy)}; defaults to a normal start. */
    default CompletableFuture<PlaybackSession> playAsync(UUID playerId, Song song, LoopPolicy loopPolicy,
                                                         double startTick) {
        return playAsync(playerId, song, loopPolicy);
    }

    boolean pause(UUID playerId);

    boolean resume(UUID playerId);

    boolean stop(UUID playerId);

    /** Non-blocking variants; the future completes on the playback owner thread. */
    CompletableFuture<Boolean> pauseAsync(UUID playerId);

    CompletableFuture<Boolean> resumeAsync(UUID playerId);

    CompletableFuture<Boolean> stopAsync(UUID playerId);

    /**
     * The player's newest playback request ticket. Capture it before a delayed
     * action and pass it to {@link #stopIfCurrent} so the action cannot stop
     * playback that a newer request started.
     */
    default long currentRequest(UUID playerId) {
        return 0L;
    }

    /**
     * The player left: drops their request ticket. Any start still pending for
     * them is already obsolete and stays so.
     */
    default void releaseRequests(UUID playerId) {
    }

    /** Stops the player's playback only if no newer play or stop request was made since {@code ticket}. */
    default CompletableFuture<Boolean> stopIfCurrent(UUID playerId, long ticket) {
        return currentRequest(playerId) == ticket ? stopAsync(playerId) : CompletableFuture.completedFuture(false);
    }

    /** Stops the player's playback only while {@code sessionId} is the session playing. */
    default CompletableFuture<Boolean> stopSession(UUID playerId, UUID sessionId) {
        return getSessionAsync(playerId).thenCompose(current -> current.isPresent() && sessionId != null
                && sessionId.equals(current.get().getId())
                ? stopAsync(playerId) : CompletableFuture.completedFuture(false));
    }

    void stopAll();

    Optional<PlaybackSession> getSession(UUID playerId);

    /**
     * Non-blocking read of the player's current session; the future completes on
     * the playback owner thread. Unlike {@link #getSession(UUID)} it never waits
     * on the owner thread, so it is safe to call from the server's main/global
     * thread (GUI ticker, overlay). Implementations backed by the engine override
     * this with a truly asynchronous read.
     */
    default CompletableFuture<Optional<PlaybackSession>> getSessionAsync(UUID playerId) {
        return CompletableFuture.completedFuture(getSession(playerId));
    }

    /** The player's session-level repeat mode (defaults to {@link RepeatMode#NONE}). */
    RepeatMode getRepeat(UUID playerId);

    /** Stores a session-level repeat mode; returns the stored mode. */
    RepeatMode setRepeat(UUID playerId, RepeatMode mode);

    /** Advances the player's repeat mode through NONE -> ONE -> ALL -> NONE. */
    RepeatMode cycleRepeat(UUID playerId);

    Set<UUID> getActivePlayers();

    int getActiveSessionCount();

    int getCachedSongCount();

    CacheStats getCacheStats();

    long getTotalNotesPlayed();

    void addListener(PlaybackListener listener);

    void removeListener(PlaybackListener listener);

    void reloadSongs();

    void shutdown();
}
