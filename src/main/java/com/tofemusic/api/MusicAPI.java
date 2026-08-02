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

    /** Starts a session for an already-parsed song on the playback owner thread. */
    Optional<PlaybackSession> play(UUID playerId, Song song, LoopPolicy loopPolicy);

    /**
     * Non-blocking variant of {@link #play(UUID, Song, LoopPolicy)}. Safe to
     * call from the playback owner thread (e.g. inside a {@link PlaybackListener}
     * callback): the task is queued and the future completes on the owner thread.
     */
    CompletableFuture<PlaybackSession> playAsync(UUID playerId, Song song, LoopPolicy loopPolicy);

    boolean pause(UUID playerId);

    boolean resume(UUID playerId);

    boolean stop(UUID playerId);

    /** Non-blocking variants; the future completes on the playback owner thread. */
    CompletableFuture<Boolean> pauseAsync(UUID playerId);

    CompletableFuture<Boolean> resumeAsync(UUID playerId);

    CompletableFuture<Boolean> stopAsync(UUID playerId);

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
