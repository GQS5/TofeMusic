package com.tofemusic.engine;

import com.tofemusic.api.CacheStats;
import com.tofemusic.model.Song;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

public final class SongCache {

    private final int maxEntries;
    private final Map<String, Song> cache;
    private final AtomicLong hits = new AtomicLong();
    private final AtomicLong misses = new AtomicLong();
    private final AtomicLong evictions = new AtomicLong();

    public SongCache(int maxEntries) {
        this.maxEntries = Math.max(1, maxEntries);
        this.cache = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Song> eldest) {
                boolean remove = size() > SongCache.this.maxEntries;
                if (remove) {
                    evictions.incrementAndGet();
                }
                return remove;
            }
        };
    }

    public synchronized Optional<Song> get(String songId) {
        Song song = cache.get(songId);
        if (song != null) {
            hits.incrementAndGet();
            return Optional.of(song);
        }
        misses.incrementAndGet();
        return Optional.empty();
    }

    public synchronized void put(String songId, Song song) {
        cache.put(songId, song);
    }

    public synchronized void remove(String songId) {
        cache.remove(songId);
    }

    public synchronized void clear() {
        cache.clear();
    }

    public synchronized int size() {
        return cache.size();
    }

    public int getMaxEntries() {
        return maxEntries;
    }

    public CacheStats stats() {
        return new CacheStats(hits.get(), misses.get(), evictions.get(), size(), maxEntries);
    }
}
