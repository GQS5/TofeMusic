package com.tofemusic.api;

import com.tofemusic.model.PlaylistSnapshot;

/**
 * Listens for playlist-level playback transitions. All methods fire on the
 * playback owner thread (from the coordinator reacting to engine events), so
 * listeners must not block; they share the single playback thread.
 */
public interface PlaylistListener {

    /** The first song of a playlist began playing. */
    default void onStarted(PlaylistSnapshot snapshot) {
    }

    /** Playback advanced to the next song in the playlist. */
    default void onSongChanged(PlaylistSnapshot snapshot) {
    }

    /** Playback stopped: end of playlist, manual stop, or an interruption. */
    default void onStopped(PlaylistSnapshot snapshot) {
    }

    /** A playlist operation failed; {@code reason} is a message key. */
    default void onError(PlaylistSnapshot snapshot, String reason) {
    }
}
