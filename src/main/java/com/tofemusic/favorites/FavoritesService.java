package com.tofemusic.favorites;

import java.util.Set;
import java.util.UUID;

/**
 * The favorites service: thin, stateful facade over {@link FavoritesStore}.
 * Membership is read from memory synchronously (the store owns the in-memory
 * sets and queues atomic writes), so toggle/check/list are safe to call from
 * the entity thread during GUI rendering.
 */
public final class FavoritesService implements FavoritesAPI {

    private final FavoritesStore store;

    public FavoritesService(FavoritesStore store) {
        this.store = store;
    }

    @Override
    public boolean isFavorite(UUID playerId, String songId) {
        return store.contains(playerId, songId);
    }

    @Override
    public boolean add(UUID playerId, String songId) {
        return store.add(playerId, songId);
    }

    @Override
    public boolean remove(UUID playerId, String songId) {
        return store.remove(playerId, songId);
    }

    @Override
    public boolean toggle(UUID playerId, String songId) {
        return store.toggle(playerId, songId);
    }

    @Override
    public Set<String> list(UUID playerId) {
        return store.list(playerId);
    }

    @Override
    public int count(UUID playerId) {
        return store.count(playerId);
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
