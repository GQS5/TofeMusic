package com.tofemusic.gui.menu;

import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;

/**
 * The player bar's transport state: what is playing right now and how the
 * permanent bar should behave. Built by the controller from the live session +
 * active playlist snapshot and rendered by {@link TransportBar}.
 */
public record TransportContext(
        PlaybackState state,
        String currentSongId,
        boolean playlistActive,
        PlaylistRepeat playlistRepeat,
        boolean playlistShuffle,
        boolean currentSongFavorite,
        double positionSeconds,
        double lengthSeconds) {

    public TransportContext {
        state = state == null ? PlaybackState.STOPPED : state;
        playlistRepeat = playlistRepeat == null ? PlaylistRepeat.NONE : playlistRepeat;
        positionSeconds = Math.max(0.0, positionSeconds);
        lengthSeconds = Math.max(0.0, lengthSeconds);
    }

    public static TransportContext idle() {
        return new TransportContext(PlaybackState.STOPPED, null, false, PlaylistRepeat.NONE, false, false, 0, 0);
    }

    public boolean isPlaying() {
        return state == PlaybackState.PLAYING;
    }

    public boolean isPaused() {
        return state == PlaybackState.PAUSED;
    }

    /** True when anything is currently playing or paused (direct or playlist). */
    public boolean hasActiveSession() {
        return playlistActive || isPlaying() || isPaused();
    }
}
