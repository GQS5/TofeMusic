package com.tofemusic.api;

import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.Song;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface MusicAPI {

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

    boolean pause(UUID playerId);

    boolean resume(UUID playerId);

    boolean stop(UUID playerId);

    void stopAll();

    Optional<PlaybackSession> getSession(UUID playerId);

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
