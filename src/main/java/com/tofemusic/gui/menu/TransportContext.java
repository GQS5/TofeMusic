package com.tofemusic.gui.menu;

import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;

/**
 * The player bar's transport state: what is playing right now and how the
 * permanent bar should behave. Built by the controller from the live session
 * and rendered by {@link TransportBar}.
 */
public record TransportContext(
        PlaybackState state,
        String currentSongId,
        String currentArtist,
        double positionSeconds,
        double lengthSeconds,
        boolean repeatOn,
        boolean playlistActive) {

    public TransportContext {
        state = state == null ? PlaybackState.STOPPED : state;
        positionSeconds = Math.max(0.0, positionSeconds);
        lengthSeconds = Math.max(0.0, lengthSeconds);
    }

    public static TransportContext idle() {
        return new TransportContext(PlaybackState.STOPPED, null, null, 0, 0, false, false);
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

    /** True when the repeat state is on, treating the legacy ALL mode as on. */
    public static boolean repeatOn(RepeatMode mode) {
        return mode != null && mode != RepeatMode.NONE;
    }
}
