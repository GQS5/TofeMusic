package com.tofemusic.engine;

import com.tofemusic.api.CacheStats;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SongCacheTest {

    @Test
    void evictsOldestEntry() {
        SongCache cache = new SongCache(2);
        cache.put("a", TestSongs.syntheticSong("a", 1, 10.0));
        cache.put("b", TestSongs.syntheticSong("b", 1, 10.0));
        cache.put("c", TestSongs.syntheticSong("c", 1, 10.0));

        assertEquals(2, cache.size());
        assertTrue(cache.get("a").isEmpty(), "oldest entry evicted");
        assertTrue(cache.get("b").isPresent());
        assertTrue(cache.get("c").isPresent());
        assertTrue(cache.stats().evictions() >= 1);
    }

    @Test
    void tracksHitsAndMisses() {
        SongCache cache = new SongCache(2);
        cache.put("a", TestSongs.syntheticSong("a", 1, 10.0));

        assertTrue(cache.get("a").isPresent());
        assertTrue(cache.get("missing").isEmpty());

        CacheStats stats = cache.stats();
        assertEquals(1, stats.hits());
        assertEquals(1, stats.misses());
        assertEquals(0.5, stats.hitRate());
    }
}
