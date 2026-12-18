package com.tofemusic.api.v1;

/**
 * The state of a playback timeline.
 *
 * <p>New constants may be added in a minor API version; keep a
 * {@code default} branch when switching on this enum.</p>
 *
 * @since 1.0
 */
public enum PlaybackState {

    /** Notes are being sent to the listener(s). */
    PLAYING,

    /** The timeline is held at its position. */
    PAUSED,

    /** Playback was stopped, or nothing is playing. */
    STOPPED,

    /** The song reached its end. */
    FINISHED
}
