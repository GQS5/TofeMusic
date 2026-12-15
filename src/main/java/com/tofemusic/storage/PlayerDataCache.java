package com.tofemusic.storage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Evictable, write-through per-player data cache.
 *
 * <p>Entries are loaded from disk on demand ({@link #preload(UUID)}), mutations
 * issued while the load is still in flight are queued and applied on the I/O
 * thread afterwards, and {@link #unload(UUID)} drops the in-memory entry once
 * pending work is done. This keeps memory proportional to the players that are
 * actually active while never losing a mutation to the load window.</p>
 *
 * <p>All disk work runs on the supplied I/O executor; the cache never performs
 * synchronous I/O on the calling (region/global) thread.</p>
 */
public final class PlayerDataCache<T> {

    private final Map<UUID, T> loaded = new ConcurrentHashMap<>();
    private final Set<UUID> loading = ConcurrentHashMap.newKeySet();
    private final Map<UUID, List<UnaryOperator<T>>> pending = new ConcurrentHashMap<>();
    private final Set<UUID> evictAfterLoad = ConcurrentHashMap.newKeySet();
    private final Object lock = new Object();

    private final Executor ioExecutor;
    private final Function<UUID, T> loader;
    private final Supplier<T> factory;
    private final BiConsumer<UUID, T> saver;

    public PlayerDataCache(Executor ioExecutor, Function<UUID, T> loader, Supplier<T> factory,
                           BiConsumer<UUID, T> saver) {
        this.ioExecutor = ioExecutor;
        this.loader = loader;
        this.factory = factory;
        this.saver = saver;
    }

    /** The in-memory value, or the fallback. Never triggers a load. */
    public T get(UUID playerId, T fallback) {
        if (playerId == null) {
            return fallback;
        }
        T value = loaded.get(playerId);
        return value != null ? value : fallback;
    }

    /**
     * The in-memory value, storing {@code fallback} when the player has no
     * entry and no load is in flight. Safe against a concurrent load: the
     * load's disk value always wins.
     */
    public T getOrStore(UUID playerId, T fallback) {
        if (playerId == null) {
            return fallback;
        }
        synchronized (lock) {
            T value = loaded.get(playerId);
            if (value != null) {
                return value;
            }
            if (loading.contains(playerId)) {
                return fallback;
            }
            loaded.put(playerId, fallback);
            return fallback;
        }
    }

    /** The in-memory value or null, without triggering a load. */
    public T peek(UUID playerId) {
        return playerId == null ? null : loaded.get(playerId);
    }

    public boolean contains(UUID playerId) {
        return playerId != null && loaded.containsKey(playerId);
    }

    public int size() {
        return loaded.size();
    }

    public boolean isLoading(UUID playerId) {
        return playerId != null && loading.contains(playerId);
    }

    /** Puts an already-deserialized value (startup bulk load). */
    public void putLoaded(UUID playerId, T value) {
        if (playerId != null && value != null) {
            loaded.put(playerId, value);
        }
    }

    /**
     * Loads the player's data from disk if it is not in memory. Concurrent
     * calls coalesce into one load.
     */
    public void preload(UUID playerId) {
        if (playerId == null) {
            return;
        }
        synchronized (lock) {
            if (loaded.containsKey(playerId) || !loading.add(playerId)) {
                return;
            }
        }
        ioExecutor.execute(() -> finishLoad(playerId));
    }

    private void finishLoad(UUID playerId) {
        T value = null;
        try {
            value = loader.apply(playerId);
        } catch (RuntimeException ignored) {
            // The loader logs corrupt files itself; fall back to defaults so
            // the player can still use the plugin.
        }
        if (value == null) {
            value = factory.get();
        }
        synchronized (lock) {
            T current = value;
            List<UnaryOperator<T>> operations = pending.remove(playerId);
            if (operations != null) {
                for (UnaryOperator<T> operation : operations) {
                    current = operation.apply(current);
                }
            }
            loaded.put(playerId, current);
            loading.remove(playerId);
            if (operations != null) {
                saver.accept(playerId, current);
            }
            if (evictAfterLoad.remove(playerId)) {
                loaded.remove(playerId);
            }
        }
    }

    /**
     * Applies a mutation now when the value is loaded, or after the pending
     * load otherwise. Returns the new value, or null when the mutation was
     * queued (the caller must not assume the change is visible yet).
     */
    public T mutate(UUID playerId, UnaryOperator<T> operation) {
        if (playerId == null) {
            return null;
        }
        synchronized (lock) {
            T current = loaded.get(playerId);
            if (current != null) {
                T updated = operation.apply(current);
                if (updated != current) {
                    loaded.put(playerId, updated);
                }
                saver.accept(playerId, updated);
                return updated;
            }
            if (loading.contains(playerId)) {
                pending.computeIfAbsent(playerId, ignored -> new CopyOnWriteArrayList<>()).add(operation);
                return null;
            }
            T updated = operation.apply(factory.get());
            loaded.put(playerId, updated);
            saver.accept(playerId, updated);
            return updated;
        }
    }

    /** Directly replaces a loaded value and persists it. */
    public void put(UUID playerId, T value) {
        if (playerId == null || value == null) {
            return;
        }
        synchronized (lock) {
            if (loading.contains(playerId)) {
                pending.computeIfAbsent(playerId, ignored -> new CopyOnWriteArrayList<>())
                        .add(ignored -> value);
                return;
            }
            loaded.put(playerId, value);
        }
        saver.accept(playerId, value);
    }

    /** Drops the player's in-memory entry once pending work has landed. */
    public void unload(UUID playerId) {
        if (playerId == null) {
            return;
        }
        synchronized (lock) {
            if (loading.contains(playerId)) {
                evictAfterLoad.add(playerId);
                return;
            }
            pending.remove(playerId);
            loaded.remove(playerId);
        }
    }

    /** A snapshot of the currently loaded player ids. */
    public List<UUID> loadedIds() {
        return new ArrayList<>(loaded.keySet());
    }
}
