package com.tofemusic.stats;

import java.util.UUID;

/**
 * Read-only statistics surface. The GUI consumes immutable {@link PlayerStats}
 * snapshots through this interface; it never sees the tracker's mutable state
 * or the persistence store. Both methods return the same value — the names are
 * provided so callers can be explicit about intent.
 */
public interface StatsAPI {

    /** An immutable snapshot of the player's lifetime statistics. */
    PlayerStats getStats(UUID playerId);

    /** An immutable snapshot of the player's lifetime statistics. */
    PlayerStats getSnapshot(UUID playerId);
}
