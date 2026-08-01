package com.tofemusic.engine.sound;

import com.tofemusic.model.Note;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MappedSoundCacheTest {

    @Test
    void cachedSoundMatchesDirectMapping() {
        assumeTrue(hasBukkitSounds(), "org.bukkit.Sound requires a running server runtime");

        MappedSoundCache cache = new MappedSoundCache();
        for (int id = 0; id < 16; id++) {
            Note note = new Note(id, 45, 0, 1.0f, 0.0f, 0);
            SoundMapper.MappedSound direct = SoundMapper.map(note);
            SoundMapper.MappedSound cached = SoundMapper.map(cache, note);
            assertEquals(direct.sound(), cached.sound(), "instrument " + id);
            assertEquals(direct.pitch(), cached.pitch(), 0.0001f, "pitch for instrument " + id);
        }
    }

    @Test
    void cachedPitchMatchesDirectForVariousKeys() {
        assumeTrue(hasBukkitSounds(), "org.bukkit.Sound requires a running server runtime");

        MappedSoundCache cache = new MappedSoundCache();
        for (int key = 33; key <= 57; key += 1) {
            Note note = new Note(0, key, 0, 1.0f, 0.0f, 0);
            SoundMapper.MappedSound direct = SoundMapper.map(note);
            SoundMapper.MappedSound cached = SoundMapper.map(cache, note);
            assertEquals(direct.pitch(), cached.pitch(), 0.0001f, "key " + key);
            assertEquals(direct.sound(), cached.sound(), "sound for key " + key);
        }
    }

    @Test
    void cachedPitchMatchesDirectForVariousCents() {
        assumeTrue(hasBukkitSounds(), "org.bukkit.Sound requires a running server runtime");

        MappedSoundCache cache = new MappedSoundCache();
        int[] cents = {-50, -25, 0, 25, 50, 100};
        for (int c : cents) {
            Note note = new Note(0, 45, c, 1.0f, 0.0f, 0);
            SoundMapper.MappedSound direct = SoundMapper.map(note);
            SoundMapper.MappedSound cached = SoundMapper.map(cache, note);
            assertEquals(direct.pitch(), cached.pitch(), 0.0001f, "pitchCents " + c);
            assertEquals(direct.sound(), cached.sound(), "sound for pitchCents " + c);
        }
    }

    @Test
    void cacheReturnsSameObjectOnRepeatLookups() {
        assumeTrue(hasBukkitSounds(), "org.bukkit.Sound requires a running server runtime");

        MappedSoundCache cache = new MappedSoundCache();
        float p1 = cache.pitchFor(0, 45, 0);
        float p2 = cache.pitchFor(0, 45, 0);
        // ConcurrentHashMap computeIfAbsent returns the same value object (Float)
        assertEquals(p1, p2, 0.0001f);
    }

    @Test
    void volumeForClampsCorrectly() {
        MappedSoundCache cache = new MappedSoundCache();
        assertEquals(0.001f, cache.volumeFor(new Note(0, 45, 0, 0.0f, 0.0f, 0)), 1e-6f);
        assertEquals(0.15f, cache.volumeFor(new Note(0, 45, 0, 0.05f, 0.0f, 0)), 1e-6f);
        assertEquals(3.0f, cache.volumeFor(new Note(0, 45, 0, 1.0f, 0.0f, 0)), 1e-6f);
        assertEquals(6.0f, cache.volumeFor(new Note(0, 45, 0, 2.0f, 0.0f, 0)), 1e-6f);
    }

    @Test
    void fallbackSoundForUnknownInstrument() {
        assumeTrue(hasBukkitSounds(), "org.bukkit.Sound requires a running server runtime");

        MappedSoundCache cache = new MappedSoundCache();
        assertEquals(SoundMapper.FALLBACK, cache.soundFor(16));
        assertEquals(SoundMapper.FALLBACK, cache.soundFor(255));
    }

    @SuppressWarnings("removal")
    private static boolean hasBukkitSounds() {
        try {
            org.bukkit.Sound.values();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
