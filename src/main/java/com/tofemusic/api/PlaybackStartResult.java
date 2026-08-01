package com.tofemusic.api;

import com.tofemusic.model.PlaybackSession;

/**
 * Result of starting playback by song name. Exposes why playback could not
 * start instead of returning an ambiguous empty optional.
 */
public sealed interface PlaybackStartResult permits PlaybackStartResult.Started, PlaybackStartResult.NotFound, PlaybackStartResult.ParseFailed {

    record Started(PlaybackSession session) implements PlaybackStartResult {
    }

    record NotFound(String songName) implements PlaybackStartResult {
    }

    record ParseFailed(String songId, String message) implements PlaybackStartResult {
    }
}
