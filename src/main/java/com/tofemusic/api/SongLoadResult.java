package com.tofemusic.api;

import com.tofemusic.model.Song;

/**
 * Result of a song load that distinguishes the failure modes a bare
 * {@code Optional} conflated: not found versus parse/IO failure.
 */
public sealed interface SongLoadResult permits SongLoadResult.Loaded, SongLoadResult.NotFound, SongLoadResult.ParseFailed {

    record Loaded(Song song) implements SongLoadResult {
    }

    record NotFound() implements SongLoadResult {
    }

    record ParseFailed(String songId, String message) implements SongLoadResult {
    }
}
