package com.tofemusic.modules.group;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable default-playlist assignment: one optional global fallback and
 * optional per-world playlists keyed by the world's stable UUID (never its
 * display name - renaming a world folder must not move an assignment).
 *
 * <p>Precedence is documented on {@link DefaultMusicResolver}: a world
 * assignment overrides the global one; with neither, players hear silence
 * outside Music Disco regions.</p>
 */
public record DefaultMusicAssignment(String globalPlaylist, Map<UUID, String> worldPlaylists) {

    public DefaultMusicAssignment {
        globalPlaylist = normalize(globalPlaylist);
        Map<UUID, String> copy = new LinkedHashMap<>();
        if (worldPlaylists != null) {
            worldPlaylists.forEach((worldId, playlist) -> {
                String normalized = normalize(playlist);
                if (worldId != null && normalized != null) {
                    copy.put(worldId, normalized);
                }
            });
        }
        worldPlaylists = Collections.unmodifiableMap(copy);
    }

    public static DefaultMusicAssignment empty() {
        return new DefaultMusicAssignment(null, Map.of());
    }

    public Optional<String> global() {
        return Optional.ofNullable(globalPlaylist);
    }

    public Optional<String> forWorld(UUID worldId) {
        return worldId == null ? Optional.empty() : Optional.ofNullable(worldPlaylists.get(worldId));
    }

    public boolean isEmpty() {
        return globalPlaylist == null && worldPlaylists.isEmpty();
    }

    public DefaultMusicAssignment withGlobal(String playlist) {
        return new DefaultMusicAssignment(playlist, worldPlaylists);
    }

    public DefaultMusicAssignment withoutGlobal() {
        return new DefaultMusicAssignment(null, worldPlaylists);
    }

    public DefaultMusicAssignment withWorld(UUID worldId, String playlist) {
        if (worldId == null || normalize(playlist) == null) {
            return this;
        }
        Map<UUID, String> updated = new LinkedHashMap<>(worldPlaylists);
        updated.put(worldId, normalize(playlist));
        return new DefaultMusicAssignment(globalPlaylist, updated);
    }

    public DefaultMusicAssignment withoutWorld(UUID worldId) {
        if (worldId == null || !worldPlaylists.containsKey(worldId)) {
            return this;
        }
        Map<UUID, String> updated = new LinkedHashMap<>(worldPlaylists);
        updated.remove(worldId);
        return new DefaultMusicAssignment(globalPlaylist, updated);
    }

    /** Trims a playlist name; blank and null become null (no assignment). */
    public static String normalize(String playlist) {
        if (playlist == null) {
            return null;
        }
        String trimmed = playlist.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public String describe() {
        StringBuilder text = new StringBuilder();
        text.append("global=").append(globalPlaylist == null ? "-" : globalPlaylist);
        for (Map.Entry<UUID, String> entry : worldPlaylists.entrySet()) {
            text.append(" world=").append(entry.getKey()).append(':').append(entry.getValue());
        }
        return text.toString();
    }
}
