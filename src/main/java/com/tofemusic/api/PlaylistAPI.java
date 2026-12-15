package com.tofemusic.api;

import com.tofemusic.model.PlaylistRepeat;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The playlist feature surface: persistence CRUD, queries, and per-player
 * playback control. Every method returns a {@link PlaylistResult} (as a future
 * where I/O or engine work is involved) so failures are explicit and never
 * swallowed into ambiguous empty values.
 */
public interface PlaylistAPI {

    CompletableFuture<PlaylistResult> create(String name);

    CompletableFuture<PlaylistResult> delete(String name);

    CompletableFuture<PlaylistResult> rename(String from, String to);

    CompletableFuture<PlaylistResult> addSong(String name, String songId);

    /** Removes the entry at the 1-based {@code position}. */
    CompletableFuture<PlaylistResult> removeSong(String name, int position);

    CompletableFuture<PlaylistResult> clear(String name);

    /**
     * Atomically replaces the playlist's songs with {@code orderedIds},
     * preserving the given order and persisting exactly once. The update
     * either fully lands or leaves the playlist untouched (a missing song
     * aborts the whole call before anything is written).
     */
    CompletableFuture<PlaylistResult> setSongs(String name, java.util.List<String> orderedIds);

    CompletableFuture<PlaylistResult> setRepeat(String name, PlaylistRepeat repeat);

    CompletableFuture<PlaylistResult> setShuffle(String name, boolean shuffle);

    CompletableFuture<PlaylistResult> list();

    /** Synchronous, in-memory-only names for tab completion (never hits disk). */
    java.util.List<String> playlistNames();

    CompletableFuture<PlaylistResult> show(String name);

    CompletableFuture<PlaylistResult> getActive(UUID playerId);

    CompletableFuture<PlaylistResult> start(UUID playerId, String name);

    /** Starts a playlist at a 1-based song index (clamped to the playlist bounds). */
    default CompletableFuture<PlaylistResult> startAt(UUID playerId, String name, int index) {
        return start(playerId, name);
    }

    CompletableFuture<PlaylistResult> stop(UUID playerId);

    CompletableFuture<PlaylistResult> pause(UUID playerId);

    CompletableFuture<PlaylistResult> resume(UUID playerId);

    CompletableFuture<PlaylistResult> next(UUID playerId);

    CompletableFuture<PlaylistResult> previous(UUID playerId);

    void addListener(PlaylistListener listener);

    void removeListener(PlaylistListener listener);

    /**
     * A view of this API scoped to one player's personal playlists. The
     * default returns the same instance for simple implementations; the
     * production coordinator returns an owner-bound view.
     */
    default PlaylistAPI forPlayer(UUID playerId) {
        return this;
    }
}
