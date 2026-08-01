package com.tofemusic.engine.sound;

import com.tofemusic.model.Note;
import org.bukkit.Sound;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Memoized wrapper around {@link SoundMapper} so that the per-note
 * {@link Math#pow} calls and {@code MappedSound} allocations happen at most
 * once per unique (instrument, key, pitchCents) tuple, not once per every
 * note dispatched every tick. The volume is still computed from the raw
 * note because it can vary per file.
 *
 * <p>The cache is a simple {@link ConcurrentHashMap} because lookups happen
 * on the entity region thread (from {@link BukkitNotePlayer}) while
 * population shares a per-player lock that prevents contention.</p>
 */
public final class MappedSoundCache {

    private static final int CENTER_KEY = 45;

    private final Map<Long, Sound> instrumentCache = new ConcurrentHashMap<>();
    private final Map<Long, Float> pitchCache = new ConcurrentHashMap<>();

    public MappedSoundCache() {
    }

    /**
     * Returns a precomputed (sound, pitch) pair; volume is always derived
     * from the raw note because it is song-specific.
     */
    public Sound soundFor(int instrumentId) {
        long key = instrumentId;
        return instrumentCache.computeIfAbsent(key, id -> SoundMapper.INSTRUMENTS.getOrDefault(instrumentId, SoundMapper.FALLBACK));
    }

    public float pitchFor(int instrumentId, int key, int pitchCents) {
        long cacheKey = instrumentPitchKey(instrumentId, key, pitchCents);
        return pitchCache.computeIfAbsent(cacheKey, k -> computePitch(key, pitchCents));
    }

    public float volumeFor(Note note) {
        return Math.max(0.001f, 3.0f * note.volume());
    }

    private static float computePitch(int key, int pitchCents) {
        double pitch = Math.pow(2.0, (key - CENTER_KEY) / 12.0);
        if (pitchCents != 0) {
            pitch *= Math.pow(2.0, pitchCents / 1200.0);
        }
        return (float) Math.max(0.5, Math.min(2.0, pitch));
    }

    private static long instrumentPitchKey(int instrumentId, int key, int pitchCents) {
        return ((long) instrumentId << 48) | ((long) (key & 0xFFFF) << 32) | (pitchCents & 0xFFFFFFFFL);
    }
}
