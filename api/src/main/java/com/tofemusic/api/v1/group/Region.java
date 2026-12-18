package com.tofemusic.api.v1.group;

import com.tofemusic.api.v1.RepeatMode;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable snapshot of one Music Disco region definition.
 *
 * <h2>Silent region versus region without a playlist</h2>
 * <ul>
 *   <li>{@code silent == true}: a deliberately quiet zone. Neither region
 *       music nor Default Music plays inside it, whatever the playlist.</li>
 *   <li>{@code silent == false} and no playlist: the region exists but has
 *       nothing to play, so Default Music (world, then global) keeps playing
 *       inside it.</li>
 * </ul>
 *
 * @param name      unique lower-case identifier ({@code [a-z0-9_-]{1,32}})
 * @param worldId   the world's UUID
 * @param bounds    the inclusive cuboid
 * @param mode      SYNC or ON_ENTRY
 * @param playlist  the assigned playlist name, or null
 * @param repeat    how the region playlist repeats
 * @param silent    true for a quiet zone (see above)
 * @param createdAt creation time in epoch milliseconds
 * @since 1.0
 */
public record Region(String name, UUID worldId, RegionBounds bounds, PlaybackMode mode,
                     String playlist, RepeatMode repeat, boolean silent, long createdAt) {

    public Region {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(worldId, "worldId");
        Objects.requireNonNull(bounds, "bounds");
        mode = mode == null ? PlaybackMode.SYNC : mode;
        playlist = playlist == null || playlist.isBlank() ? null : playlist;
        repeat = repeat == null ? RepeatMode.OFF : repeat;
    }

    public Optional<String> assignedPlaylist() {
        return Optional.ofNullable(playlist);
    }

    /** True when the block position lies inside this region. */
    public boolean contains(UUID world, int x, int y, int z) {
        return worldId.equals(world) && bounds.contains(x, y, z);
    }

    /** True when the region would play its own music (not silent, has a playlist). */
    public boolean hasSoundtrack() {
        return !silent && playlist != null;
    }
}
