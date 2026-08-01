package com.tofemusic.model;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * A single ordered item in a {@link Playlist}. The {@code entryId} is stable
 * for the lifetime of the playlist (persisted to disk) so commands can address
 * entries by position or id even when the same song appears more than once.
 * The {@code songId} is the normalized library song id.
 */
public record PlaylistEntry(UUID entryId, String songId) {

    public PlaylistEntry {
        Objects.requireNonNull(entryId, "entryId");
        songId = normalizeSongId(songId);
    }

    public static PlaylistEntry of(String songId) {
        return new PlaylistEntry(UUID.randomUUID(), songId);
    }

    public static PlaylistEntry of(UUID entryId, String songId) {
        return new PlaylistEntry(entryId, songId);
    }

    private static String normalizeSongId(String songId) {
        return songId == null ? "" : songId.trim().toLowerCase(Locale.ROOT);
    }
}
