package com.tofemusic.model;

/**
 * Playlist-wide repeat mode. Independent of any per-song loop metadata: the
 * playlist layer always plays songs with an explicit {@link LoopPolicy} so the
 * engine's {@code onFinish} event stays the source of truth for advancement.
 */
public enum PlaylistRepeat {

    /** Plays the playlist once, then stops at the last song. */
    NONE,
    /** Restarts the playlist from the first song when the last one finishes. */
    ALL,
    /** Loops the current song until the listener changes or stops playback. */
    ONE;

    /** Cycles through NONE -> ONE -> ALL -> NONE. */
    public PlaylistRepeat next() {
        return switch (this) {
            case NONE -> ONE;
            case ONE -> ALL;
            case ALL -> NONE;
        };
    }
}
