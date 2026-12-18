package com.tofemusic.gui;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.SongLoadResult;
import com.tofemusic.model.Song;

import java.util.Collection;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Read-only view of the song library for browsing: names (in-memory index),
 * cached metadata and asynchronous metadata loading. It has no playback
 * methods - starting, stopping or skipping music is only possible through the
 * module services ({@code IndividualPlaybackService}).
 */
public interface SongCatalog {

    /** Every song id in the library index (in-memory, no I/O). */
    Collection<String> songIds();

    /** Metadata when already cached; never reads a file. */
    Optional<Song> cached(String songId);

    /** Loads metadata asynchronously; empty when the song is missing or unreadable. */
    CompletableFuture<Optional<Song>> load(String songId);

    static SongCatalog of(MusicAPI api) {
        return new SongCatalog() {
            @Override
            public Collection<String> songIds() {
                return api.listSongs();
            }

            @Override
            public Optional<Song> cached(String songId) {
                return api.getCachedSong(songId);
            }

            @Override
            public CompletableFuture<Optional<Song>> load(String songId) {
                return api.loadSong(songId).thenApply(result ->
                        result instanceof SongLoadResult.Loaded(var song)
                                ? Optional.of(song) : Optional.<Song>empty());
            }
        };
    }
}
