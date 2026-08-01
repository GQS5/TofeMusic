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

    Collection<String> listSongs();
}
