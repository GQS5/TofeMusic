package com.tofemusic.engine.sound;

import com.tofemusic.model.Instruments;
import com.tofemusic.model.Note;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Guards against drift between the two instrument tables: the display-name map
 * ({@link Instruments}) and the sound map ({@link SoundMapper}) must agree on
 * the same vanilla ids 0..15 and both must fall back to something sane beyond.
 * Assertions that need the live {@code org.bukkit.Sound} enum are skipped when
 * no server runtime is on the classpath.
 */
class SoundMapperTest {

    @Test
    void vanillaIdsMapToRealSoundsAndCustomIdsFallBack() {
        assumeTrue(hasBukkitSounds(), "org.bukkit.Sound requires a running server runtime");

        for (int id = 0; id < 16; id++) {
            SoundMapper.MappedSound mapped = SoundMapper.map(new Note(id, 45, 0, 1.0f, 0.0f, 0));
            assertNotEquals(SoundMapper.FALLBACK, mapped.sound(), "vanilla id " + id + " must not fall back");
            assertEquals(SoundMapper.INSTRUMENTS.get(id), mapped.sound(), "id " + id);
        }
        SoundMapper.MappedSound custom = SoundMapper.map(new Note(16, 45, 0, 1.0f, 0.0f, 0));
        assertEquals(SoundMapper.FALLBACK, custom.sound(), "custom instrument falls back to harp");
    }

    @Test
    void soundTableKeySetMatchesNameTable() {
        assumeTrue(hasBukkitSounds(), "org.bukkit.Sound requires a running server runtime");

        assertEquals(16, SoundMapper.INSTRUMENTS.size());
        assertEquals(SoundMapper.FALLBACK, SoundMapper.INSTRUMENTS.get(0),
                "instrument 0 (harp) is the documented fallback sound");
        for (int id = 0; id < 16; id++) {
            assertNotEquals("Custom", Instruments.nameOf(id), "vanilla id " + id + " has a real name");
        }
        assertEquals("Custom", Instruments.nameOf(16));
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
