package com.tofemusic.api;

import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.Song;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The narrow slice of the engine the playlist layer is allowed to touch:
 * async song loading, non-blocking playback control, and session reads.
 * {@link MusicAPI} extends this so the playlist package never needs to see the
 * full engine surface (or its internals).
 */
public interface PlaybackOwner {

    CompletableFuture<SongLoadResult> loadSong(String songName);

    /** Non-blocking start for an already-parsed song; completes on the owner thread. */
    CompletableFuture<PlaybackSession> playAsync(UUID playerId, Song song, LoopPolicy loopPolicy);

    /** Non-blocking transitions; each future completes on the playback owner thread. */
    CompletableFuture<Boolean> pauseAsync(UUID playerId);

    CompletableFuture<Boolean> resumeAsync(UUID playerId);

    CompletableFuture<Boolean> stopAsync(UUID playerId);

    Optional<PlaybackSession> getSession(UUID playerId);

    /**
     * Non-blocking session read. Production implementations override this;
     * the default is a synchronous fallback for simple/test owners and must
     * not be called from a server region thread when it blocks.
     */
    default CompletableFuture<Optional<PlaybackSession>> getSessionAsync(UUID playerId) {
        return CompletableFuture.completedFuture(getSession(playerId));
    }

    /** True when the caller already runs on the playback owner thread. */
    default boolean isOwnerThread() {
        return true;
    }

    /** Runs {@code task} on the playback owner thread (inline by default). */
    default void executeOnOwner(Runnable task) {
        task.run();
    }

    Collection<String> listSongs();
}
