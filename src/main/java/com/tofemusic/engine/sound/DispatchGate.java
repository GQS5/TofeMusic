package com.tofemusic.engine.sound;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Invalidates sound batches that were queued on a player's entity thread but
 * have not run yet. Stopping a session bumps the player's generation, so a
 * pending task captured before the stop becomes a no-op instead of playing
 * notes after the music was stopped.
 *
 * <p>The check and the sound itself run under the same per-player monitor that
 * {@link #cancel(UUID)} takes. That closes the race where a stop lands between
 * "generation is still valid" and the actual {@code playSound}: once
 * {@code cancel} returns, no further note can start. A cancel may wait for at
 * most the one note already being sent, never for entity-thread work beyond it.
 */
public final class DispatchGate {

    private final Map<UUID, AtomicLong> generations = new ConcurrentHashMap<>();

    /** The generation a newly scheduled batch belongs to. */
    public long current(UUID playerId) {
        return generations.computeIfAbsent(playerId, ignored -> new AtomicLong()).get();
    }

    /**
     * Runs {@code note} only if {@code generation} is still the player's
     * current generation, atomically with respect to {@link #cancel(UUID)}.
     *
     * @return true when the note ran, false when the batch was cancelled
     */
    public boolean runIfCurrent(UUID playerId, long generation, Runnable note) {
        AtomicLong current = generations.computeIfAbsent(playerId, ignored -> new AtomicLong());
        synchronized (current) {
            if (current.get() != generation) {
                return false;
            }
            note.run();
            return true;
        }
    }

    /**
     * Invalidates every batch scheduled before this call. Blocks only while a
     * note is being sent, so no sound can start after this method returns.
     */
    public void cancel(UUID playerId) {
        AtomicLong current = generations.computeIfAbsent(playerId, ignored -> new AtomicLong());
        synchronized (current) {
            current.incrementAndGet();
        }
    }

    /** True when a batch captured with {@code generation} may still play. */
    public boolean isCurrent(UUID playerId, long generation) {
        return current(playerId) == generation;
    }
}
