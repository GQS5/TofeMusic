package com.tofemusic.gui.view;

import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;

import java.util.List;

/**
 * Immutable snapshot the player screen renders from: the current song and its
 * live position, the repeat mode, the queue behind it and who owns the music.
 *
 * @param source       who owns the player's music right now
 * @param sourceName   region or default playlist name for managed sources, else null
 * @param songId       current song, or null when idle
 * @param artist       song author, or null when unknown
 * @param state        live playback state
 * @param position     elapsed seconds
 * @param length       total seconds (0 when unknown)
 * @param repeat       repeat mode of the source
 * @param queue        upcoming Individual songs in order (empty for managed sources)
 * @param historySize  how many songs Previous can reach
 * @param loading      true until the first live read arrives
 */
public record NowPlayingData(Source source, String sourceName, String songId, String artist,
                             PlaybackState state, double position, double length, RepeatMode repeat,
                             List<String> queue, int historySize, boolean loading) {

    /** Who owns the music the screen describes. */
    public enum Source {
        /** The player's own Individual session: every control is available. */
        INDIVIDUAL,
        /** A Music Disco region: read-only, the server owns it. */
        REGION,
        /** The ambient default playlist: read-only, the server owns it. */
        DEFAULT,
        /** Nothing owns the player's music. */
        NONE
    }

    public NowPlayingData {
        source = source == null ? Source.NONE : source;
        state = state == null ? PlaybackState.STOPPED : state;
        repeat = repeat == null ? RepeatMode.NONE : repeat;
        queue = queue == null ? List.of() : List.copyOf(queue);
        position = Math.max(0.0, position);
        length = Math.max(0.0, length);
        historySize = Math.max(0, historySize);
    }

    public static NowPlayingData empty() {
        return new NowPlayingData(Source.NONE, null, null, null, PlaybackState.STOPPED, 0, 0,
                RepeatMode.NONE, List.of(), 0, false);
    }

    public static NowPlayingData loadingState() {
        return new NowPlayingData(Source.NONE, null, null, null, PlaybackState.STOPPED, 0, 0,
                RepeatMode.NONE, List.of(), 0, true);
    }

    /** True when the player can drive this playback from the GUI. */
    public boolean controllable() {
        return source == Source.INDIVIDUAL;
    }

    public boolean isActive() {
        return songId != null && (state == PlaybackState.PLAYING || state == PlaybackState.PAUSED);
    }

    public boolean isPaused() {
        return state == PlaybackState.PAUSED;
    }

    /** Fraction of the song played, 0..1. */
    public double progress() {
        return length <= 0 ? 0.0 : Math.max(0.0, Math.min(1.0, position / length));
    }
}
