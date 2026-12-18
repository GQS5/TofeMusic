package com.tofemusic.api.v1.individual;

import com.tofemusic.api.v1.PlaybackState;

import java.util.Objects;
import java.util.Optional;

/**
 * Live position of one player's playback. Immutable.
 *
 * @param songId          the song being played
 * @param artist          the song author, or null when unknown
 * @param state           live playback state
 * @param positionSeconds elapsed time in seconds
 * @param lengthSeconds   total length in seconds, 0 when unknown
 * @since 1.0
 */
public record PlaybackProgress(String songId, String artist, PlaybackState state,
                               double positionSeconds, double lengthSeconds) {

    public PlaybackProgress {
        Objects.requireNonNull(songId, "songId");
        state = state == null ? PlaybackState.STOPPED : state;
        positionSeconds = Math.max(0.0, positionSeconds);
        lengthSeconds = Math.max(0.0, lengthSeconds);
    }

    public Optional<String> author() {
        return Optional.ofNullable(artist);
    }

    /** Progress between 0 and 1, or 0 when the length is unknown. */
    public double fraction() {
        return lengthSeconds <= 0.0 ? 0.0 : Math.min(1.0, positionSeconds / lengthSeconds);
    }
}
