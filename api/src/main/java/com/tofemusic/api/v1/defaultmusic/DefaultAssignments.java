package com.tofemusic.api.v1.defaultmusic;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable snapshot of the Default Music assignments: one optional global
 * playlist and optional per-world playlists keyed by world UUID.
 *
 * @param globalPlaylist the global fallback playlist, or null
 * @param worldPlaylists world UUID to playlist name (unmodifiable)
 * @since 1.0
 */
public record DefaultAssignments(String globalPlaylist, Map<UUID, String> worldPlaylists) {

    public DefaultAssignments {
        globalPlaylist = globalPlaylist == null || globalPlaylist.isBlank() ? null : globalPlaylist;
        Map<UUID, String> copy = new LinkedHashMap<>();
        if (worldPlaylists != null) {
            worldPlaylists.forEach((world, playlist) -> {
                if (world != null && playlist != null && !playlist.isBlank()) {
                    copy.put(world, playlist);
                }
            });
        }
        worldPlaylists = Collections.unmodifiableMap(copy);
    }

    public Optional<String> global() {
        return Optional.ofNullable(globalPlaylist);
    }

    public Optional<String> forWorld(UUID worldId) {
        return worldId == null ? Optional.empty() : Optional.ofNullable(worldPlaylists.get(worldId));
    }
}
