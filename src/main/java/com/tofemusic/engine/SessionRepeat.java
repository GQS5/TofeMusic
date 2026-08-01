package com.tofemusic.engine;

import com.tofemusic.model.RepeatMode;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player session-level repeat registry, owned by the API layer. This is
 * deliberately a separate, new component: {@link PlaybackEngine} and
 * {@link SessionState} are untouched, and the seam stays pure (no Bukkit, no
 * engine-internal state). Modes live in memory only, so a server restart
 * returns every player to {@link RepeatMode#NONE}.
 */
public final class SessionRepeat {

    private final Map<UUID, RepeatMode> modes = new ConcurrentHashMap<>();

    /** The stored mode for a player, defaulting to {@link RepeatMode#NONE}. */
    public RepeatMode get(UUID playerId) {
        if (playerId == null) {
            return RepeatMode.NONE;
        }
        return modes.getOrDefault(playerId, RepeatMode.NONE);
    }

    /** Stores the mode (null and unknown players resolve to {@code NONE}). */
    public RepeatMode set(UUID playerId, RepeatMode mode) {
        if (playerId == null) {
            return RepeatMode.NONE;
        }
        RepeatMode effective = mode == null ? RepeatMode.NONE : mode;
        if (effective == RepeatMode.NONE) {
            modes.remove(playerId);
        } else {
            modes.put(playerId, effective);
        }
        return effective;
    }

    /** Advances the player's mode through {@code NONE -> ONE -> ALL -> NONE}. */
    public RepeatMode cycle(UUID playerId) {
        return set(playerId, get(playerId).next());
    }

    /** Number of players with a non-{@code NONE} mode stored. */
    public int size() {
        return modes.size();
    }

    /** Removes all per-player state for the given player. */
    public void clear(UUID playerId) {
        if (playerId != null) {
            modes.remove(playerId);
        }
    }
}
