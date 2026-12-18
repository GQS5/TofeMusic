package com.tofemusic.gui.menu;

import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;

/**
 * The player bar's transport state: what is playing right now and how the
 * permanent bar should behave. Built by the controller from the Individual
 * service (or, in Group mode, from the read-only region/default source) and
 * rendered by {@link TransportBar}.
 *
 * @param playlistActive legacy flag: an older playlist-session transport; kept
 *                       for compatibility, it also enables both skip buttons
 * @param canPrevious    Previous has somewhere to go (Individual history)
 * @param canNext        Next has somewhere to go (queued songs or repeat ALL)
 * @param controllable   the player controls this playback (Individual mode);
 *                       false for region/default music, which the server owns
 */
public record TransportContext(
        PlaybackState state,
        String currentSongId,
        String currentArtist,
        double positionSeconds,
        double lengthSeconds,
        boolean repeatOn,
        boolean playlistActive,
        boolean canPrevious,
        boolean canNext,
        boolean controllable) {

    public TransportContext {
        state = state == null ? PlaybackState.STOPPED : state;
        positionSeconds = Math.max(0.0, positionSeconds);
        lengthSeconds = Math.max(0.0, lengthSeconds);
    }

    /** Compatibility shape: skip buttons follow {@code playlistActive}, always controllable. */
    public TransportContext(PlaybackState state, String currentSongId, String currentArtist,
                            double positionSeconds, double lengthSeconds, boolean repeatOn,
                            boolean playlistActive) {
        this(state, currentSongId, currentArtist, positionSeconds, lengthSeconds, repeatOn,
                playlistActive, playlistActive, playlistActive, true);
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
