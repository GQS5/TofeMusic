package com.tofemusic.integration;

import java.util.UUID;

/** Thread-safe answer to "is this player online?" for the public API bridge. */
@FunctionalInterface
public interface PlayerPresence {

    boolean isOnline(UUID playerId);

    /** Treats every player as online (tests and headless wiring). */
    static PlayerPresence everyone() {
        return playerId -> playerId != null;
    }
}
