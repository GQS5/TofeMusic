package com.tofemusic.engine.sound;

import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;
import com.tofemusic.settings.SettingsAPI;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VolumeSettingsTest {

    private static final UUID PID = UUID.randomUUID();

    @Test
    void volume100ProducesFullMultiplier() {
        PlayerSettings settings = new PlayerSettings(100, 1.0, null, false, true, null, false, false, 24);
        assertEquals(100, settings.volume());
        float multiplier = settings.volume() / 100.0f;
        assertEquals(1.0f, multiplier, 0.0001f);
    }

    @Test
    void volume50ProducesHalfMultiplier() {
        PlayerSettings settings = new PlayerSettings(50, 1.0, null, false, true, null, false, false, 24);
        assertEquals(50, settings.volume());
        float multiplier = settings.volume() / 100.0f;
        assertEquals(0.5f, multiplier, 0.0001f);
    }

    @Test
    void volume0ProducesZeroMultiplier() {
        PlayerSettings settings = new PlayerSettings(0, 1.0, null, false, true, null, false, false, 24);
        assertEquals(0, settings.volume());
        float multiplier = settings.volume() / 100.0f;
        assertEquals(0.0f, multiplier, 0.0001f);
    }

    @Test
    void volumeBoundsAreEnforced() {
        PlayerSettings maxed = new PlayerSettings(200, 1.0, null, false, true, null, false, false, 24);
        assertEquals(100, maxed.volume(), "volume clamped at 100%");
        PlayerSettings minned = new PlayerSettings(-50, 1.0, null, false, true, null, false, false, 24);
        assertEquals(0, minned.volume(), "volume clamped at 0%");
    }

    @Test
    void mutedVolumeProducesMutedOutput() {
        PlayerSettings muted = new PlayerSettings(0, 1.0, null, false, true, null, false, false, 24);
        float multiplier = muted.volume() / 100.0f;
        assertEquals(0.0f, multiplier, 0.0001f);
        assertTrue(multiplier <= 0.0f, "multiplier must be 0 for muted");
    }

    @Test
    void playerVolumeDoesNotAffectRawNoteVolume() {
        MappedSoundCache cache = new MappedSoundCache();
        float rawVolume = cache.volumeFor(new com.tofemusic.model.Note(0, 45, 0, 1.0f, 0.0f, 0));
        assertEquals(3.0f, rawVolume, 0.0001f, "raw note volume unchanged without multiplier");

        PlayerSettings settings = new PlayerSettings(50, 1.0, null, false, true, null, false, false, 24);
        float playerMultiplier = settings.volume() / 100.0f;
        float finalVolume = rawVolume * playerMultiplier;
        assertEquals(1.5f, finalVolume, 0.0001f, "volume at 50% is half the raw");
    }

    @Test
    void settingsApiGetSettingsReturnsCorrectVolume() {
        Map<UUID, PlayerSettings> store = new ConcurrentHashMap<>();
        store.put(PID, new PlayerSettings(70, 1.0, null, false, true, null, false, false, 24));
        SettingsAPI api = new SettingsAPI() {
            @Override
            public PlayerSettings getSettings(UUID playerId) {
                return store.getOrDefault(playerId, PlayerSettings.defaults());
            }

            @Override
            public PlayerSettings getSnapshot(UUID playerId) {
                return getSettings(playerId);
            }

            @Override
            public PlayerSettings next(UUID playerId, SettingKey key) {
                return getSettings(playerId).next(key);
            }

            @Override
            public PlayerSettings previous(UUID playerId, SettingKey key) {
                return getSettings(playerId).previous(key);
            }
        };

        assertEquals(70, api.getSettings(PID).volume());
        assertEquals(100, api.getSettings(UUID.randomUUID()).volume(), "unknown player gets default 100%");
    }
}
