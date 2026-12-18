package com.tofemusic.modules.group;

import java.util.UUID;

/**
 * Serializes Default Music transition work per player onto that player's
 * entity thread (the Folia rule: player-owned work follows the entity, not a
 * fixed region thread). Delayed entries implement the fade wait.
 *
 * <p>Implementations must be safe to call from any thread and must never touch
 * {@code Player} state themselves - production resolves the entity through the
 * online-player supplier and hands the task to the entity scheduler.</p>
 */
public interface TransitionScheduler {

    interface Task {
        void cancel();
    }

    /** Runs {@code task} on the player's entity thread; {@code retired} if the entity is gone. */
    void run(UUID playerId, Runnable task, Runnable retired);

    /** Runs {@code task} after {@code delayMillis} on the player's entity thread. */
    Task schedule(UUID playerId, long delayMillis, Runnable task, Runnable retired);
}
