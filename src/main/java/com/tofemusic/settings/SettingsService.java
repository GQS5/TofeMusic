package com.tofemusic.settings;

import java.util.UUID;

/**
 * The settings service: thin, stateful facade over {@link SettingsStore}.
 * Reads come from memory synchronously (the store owns the in-memory
 * snapshots and queues atomic writes), so {@code get}/{@code next}/
 * {@code previous} are safe to call from the entity thread during GUI
 * rendering. Every change updates in-memory state immediately, queues a write,
 * and returns the fresh immutable snapshot.
 */
public final class SettingsService implements SettingsAPI {

    private final SettingsStore store;

    public SettingsService(SettingsStore store) {
        this.store = store;
    }

    @Override
    public PlayerSettings getSettings(UUID playerId) {
        return store.getOrCreate(playerId);
    }

    @Override
    public PlayerSettings getSnapshot(UUID playerId) {
        return getSettings(playerId);
    }

    @Override
    public PlayerSettings next(UUID playerId, SettingKey key) {
        PlayerSettings updated = store.update(playerId, current -> current.next(key));
        return updated != null ? updated : store.getOrCreate(playerId);
    }

    @Override
    public PlayerSettings previous(UUID playerId, SettingKey key) {
        PlayerSettings updated = store.update(playerId, current -> current.previous(key));
        return updated != null ? updated : store.getOrCreate(playerId);
    }

    @Override
    public PlayerSettings update(UUID playerId, java.util.function.UnaryOperator<PlayerSettings> change) {
        if (change == null) {
            return store.getOrCreate(playerId);
        }
        PlayerSettings updated = store.update(playerId, change);
        return updated != null ? updated : store.getOrCreate(playerId);
    }

    /** Loads the player's data into memory (called on join). */
    public void preload(UUID playerId) {
        store.preload(playerId);
    }

    /** Drops the player's in-memory data after pending work landed (called on quit). */
    public void unload(UUID playerId) {
        store.unload(playerId);
    }

    /** Flushes pending writes and shuts down the persistence I/O thread. */
    public void shutdown() {
        store.shutdown();
    }
}
