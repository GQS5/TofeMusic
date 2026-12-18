package com.tofemusic.api.v1.defaultmusic;

import java.util.Optional;

/**
 * Which default playlist applies to a world, and why. Regions are not part of
 * this answer; see {@link DefaultMusicService#currentSource}.
 *
 * @param playlist the playlist that applies, or null for silence
 * @param origin   where the answer came from
 * @since 1.0
 */
public record Resolution(String playlist, Origin origin) {

    /** Where a resolved default playlist came from. */
    public enum Origin {
        /** The world-specific assignment. */
        WORLD,
        /** The global assignment (no world assignment exists). */
        GLOBAL,
        /** No assignment: silence outside regions. */
        NONE
    }

    public Resolution {
        playlist = playlist == null || playlist.isBlank() ? null : playlist;
        origin = playlist == null ? Origin.NONE : (origin == null ? Origin.NONE : origin);
    }

    public Optional<String> resolvedPlaylist() {
        return Optional.ofNullable(playlist);
    }

    public boolean hasPlaylist() {
        return playlist != null;
    }
}
