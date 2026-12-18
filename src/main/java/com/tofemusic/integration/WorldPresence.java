package com.tofemusic.integration;

import java.util.UUID;

/** Answers "is a world with this UUID loaded?" for argument validation. */
@FunctionalInterface
public interface WorldPresence {

    boolean exists(UUID worldId);

    /** Accepts every non-null world (tests and headless wiring). */
    static WorldPresence any() {
        return worldId -> worldId != null;
    }
}
