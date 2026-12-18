package com.tofemusic.modules.individual;

import com.tofemusic.model.PlaybackState;

/**
 * Live position of one player's Individual playback, for progress displays.
 * Immutable, so it can cross threads safely.
 *
 * @param songId          the song the engine is playing for the player
 * @param artist          the song author, or null when unknown
 * @param state           live engine state
 * @param positionSeconds elapsed time in seconds
 * @param lengthSeconds   total song length in seconds (0 when unknown)
 */
public record IndividualProgress(String songId, String artist, PlaybackState state,
                                 double positionSeconds, double lengthSeconds) {

    public IndividualProgress {
        state = state == null ? PlaybackState.STOPPED : state;
        positionSeconds = Math.max(0.0, positionSeconds);
        lengthSeconds = Math.max(0.0, lengthSeconds);
    }
}
