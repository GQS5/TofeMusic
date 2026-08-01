package com.tofemusic.model;

/**
 * Session-level repeat mode for single-song playback, independent of any
 * per-song {@link LoopPolicy} and of the playlist-level
 * {@link PlaylistRepeat}. Stored per player by the engine seam; the Songs GUI
 * cycles through the three states with {@link #next()}.
 */
public enum RepeatMode {

    /** Plays the song once, then stops. */
    NONE,

    /** Repeats the current song forever (restarts when it finishes). */
    ONE,

    /** Like {@link #ONE} for a single-song session; restarts on finish. */
    ALL;

    /** The next mode in the {@code NONE -> ONE -> ALL -> NONE} cycle. */
    public RepeatMode next() {
        return switch (this) {
            case NONE -> ONE;
            case ONE -> ALL;
            case ALL -> NONE;
        };
    }
}
