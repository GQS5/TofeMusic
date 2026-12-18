package com.tofemusic.api.v1;

/**
 * How a playlist or queue repeats.
 *
 * @since 1.0
 */
public enum RepeatMode {

    /** Play through once, then stop. */
    OFF,

    /** Repeat the current song. */
    ONE,

    /** Start the playlist or queue again after the last song. */
    ALL
}
