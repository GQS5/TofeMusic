package com.tofemusic.api;

import com.tofemusic.model.Playlist;
import com.tofemusic.model.PlaylistSnapshot;

import java.util.List;

/**
 * Result of a {@link PlaylistAPI} call. Sealed so every outcome is exhaustive
 * and no code path is left to guess: successes carry the affected playlist or
 * snapshot, failures carry the exact reason, and a missing active playback is
 * its own result rather than an ambiguous empty optional.
 */
public sealed interface PlaylistResult permits PlaylistResult.Created, PlaylistResult.Deleted,
        PlaylistResult.Renamed, PlaylistResult.Added, PlaylistResult.Removed, PlaylistResult.Cleared,
        PlaylistResult.Updated, PlaylistResult.Listed, PlaylistResult.Shown, PlaylistResult.Active,
        PlaylistResult.NoActive, PlaylistResult.Started, PlaylistResult.Stopped, PlaylistResult.Paused,
        PlaylistResult.Resumed, PlaylistResult.Advanced, PlaylistResult.NotFound, PlaylistResult.InvalidName,
        PlaylistResult.InvalidPosition, PlaylistResult.EmptyPlaylist, PlaylistResult.MissingSong,
        PlaylistResult.DuplicateSong, PlaylistResult.LimitReached, PlaylistResult.Failed {

    /** A playlist was created, deleted, renamed, added to, removed from, cleared, or reconfigured. */
    record Created(Playlist playlist) implements PlaylistResult {
    }

    record Deleted(Playlist playlist) implements PlaylistResult {
    }

    record Renamed(Playlist playlist) implements PlaylistResult {
    }

    /** {@code position} is the 1-based position of the added/removed entry. */
    record Added(Playlist playlist, int position) implements PlaylistResult {
    }

    record Removed(Playlist playlist, int position) implements PlaylistResult {
    }

    record Cleared(Playlist playlist) implements PlaylistResult {
    }

    record Updated(Playlist playlist) implements PlaylistResult {
    }

    record Listed(List<PlaylistInfo> playlists) implements PlaylistResult {
    }

    record Shown(PlaylistSnapshot snapshot) implements PlaylistResult {
    }

    /** An active playlist snapshot (or its absence) for a player. */
    record Active(PlaylistSnapshot snapshot) implements PlaylistResult {
    }

    record NoActive() implements PlaylistResult {
    }

    /** Playback control results; each carries the resulting snapshot. */
    record Started(PlaylistSnapshot snapshot) implements PlaylistResult {
    }

    record Stopped(PlaylistSnapshot snapshot) implements PlaylistResult {
    }

    record Paused(PlaylistSnapshot snapshot) implements PlaylistResult {
    }

    record Resumed(PlaylistSnapshot snapshot) implements PlaylistResult {
    }

    record Advanced(PlaylistSnapshot snapshot) implements PlaylistResult {
    }

    record NotFound(String playlistName) implements PlaylistResult {
    }

    record InvalidName(String reason) implements PlaylistResult {
    }

    record InvalidPosition(int position) implements PlaylistResult {
    }

    record EmptyPlaylist(String playlistName) implements PlaylistResult {
    }

    record MissingSong(String songId) implements PlaylistResult {
    }

    /** The song is already present in the playlist (compared by normalized id). */
    record DuplicateSong(String playlistName, String songId) implements PlaylistResult {
    }

    /** The server-wide playlist cap was hit; {@code max} is the enforced maximum. */
    record LimitReached(int max) implements PlaylistResult {
    }

    record Failed(String reason) implements PlaylistResult {
    }
}
