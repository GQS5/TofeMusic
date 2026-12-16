package com.tofemusic.settings;

import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Behavior tests for {@link SettingsService} and {@link PlayerSettings}:
 * forward/reverse cycling, volume bounds, boolean toggles, snapshot
 * immutability, and persistence through the store.
 */
class SettingsServiceTest {

    private static final Logger LOGGER = Logger.getLogger("TofeMusic-Test");

    @TempDir
    Path tempDir;

    private SettingsStore store;
    private SettingsService service;

    @AfterEach
    void tearDown() {
        if (store != null) {
            store.shutdown();
        }
    }

    private SettingsService newService() {
        return newService(24);
    }

    private SettingsService newService(int defaultPageSize) {
        store = new SettingsStore(tempDir.resolve("settings"), LOGGER, defaultPageSize);
        store.loadAll();
        service = new SettingsService(store);
        return service;
    }

    private UUID playerId() {
        return UUID.randomUUID();
    }

    @Test
    void unsetPlayerGetsDefaults() {
        SettingsService service = newService();
        assertEquals(PlayerSettings.defaults(24), service.getSettings(playerId()));
    }

    @Test
    void volumeAdvancesInTenPercentStepsAndClampsAtBounds() {
        SettingsService service = newService();
        UUID id = playerId();

        PlayerSettings s = service.next(id, SettingKey.VOLUME);
        assertEquals(100, s.volume(), "default 100 clamps at the max");

        PlayerSettings low = service.previous(id, SettingKey.VOLUME);
        assertEquals(90, low.volume());

        PlayerSettings zero = PlayerSettings.defaults();
        for (int i = 0; i < 20; i++) {
            zero = service.previous(id, SettingKey.VOLUME);
        }
        assertEquals(0, zero.volume(), "previous clamps at the min");

        PlayerSettings backToTen = service.next(id, SettingKey.VOLUME);
        assertEquals(10, backToTen.volume(), "next steps back up from 0");
    }

    @Test
    void volumeCyclesBetweenBounds() {
        SettingsService service = newService();
        UUID id = playerId();
        PlayerSettings s = PlayerSettings.defaults();
        for (int i = 0; i < 10; i++) {
            s = service.next(id, SettingKey.VOLUME);
        }
        assertEquals(100, s.volume(), "100 reaches the max after ten nexts");
        PlayerSettings again = service.next(id, SettingKey.VOLUME);
        assertEquals(100, again.volume(), "100 stays clamped at the max");
    }

    @Test
    void speedCyclesForwardAndWraps() {
        SettingsService service = newService();
        UUID id = playerId();

        PlayerSettings s = service.next(id, SettingKey.SPEED);
        assertEquals(1.25, s.playbackSpeed(), "default 1.0 -> 1.25");

        s = service.next(id, SettingKey.SPEED);
        assertEquals(1.5, s.playbackSpeed());

        s = service.next(id, SettingKey.SPEED);
        assertEquals(2.0, s.playbackSpeed());

        s = service.next(id, SettingKey.SPEED);
        assertEquals(0.5, s.playbackSpeed(), "2.0 wraps around to 0.5");
    }

    @Test
    void speedCyclesBackwardAndWraps() {
        SettingsService service = newService();
        UUID id = playerId();

        PlayerSettings s = service.previous(id, SettingKey.SPEED);
        assertEquals(0.75, s.playbackSpeed(), "default 1.0 -> 0.75");

        s = service.previous(id, SettingKey.SPEED);
        assertEquals(0.5, s.playbackSpeed());

        s = service.previous(id, SettingKey.SPEED);
        assertEquals(2.0, s.playbackSpeed(), "0.5 wraps around to 2.0");
    }

    @Test
    void speedStaysWithinAllowedSet() {
        SettingsService service = newService();
        UUID id = playerId();
        PlayerSettings s = PlayerSettings.defaults();
        for (int i = 0; i < 30; i++) {
            s = service.next(id, SettingKey.SPEED);
            assertTrue(PlayerSettings.SPEEDS.contains(s.playbackSpeed()), "speed stays in the set");
        }
        for (int i = 0; i < 30; i++) {
            s = service.previous(id, SettingKey.SPEED);
            assertTrue(PlayerSettings.SPEEDS.contains(s.playbackSpeed()), "speed stays in the set");
        }
    }

    @Test
    void repeatCyclesForwardAndBackward() {
        SettingsService service = newService();
        UUID id = playerId();

        PlayerSettings s = service.next(id, SettingKey.REPEAT);
        assertEquals(RepeatMode.ONE, s.repeatMode(), "Off -> One");

        s = service.next(id, SettingKey.REPEAT);
        assertEquals(RepeatMode.ALL, s.repeatMode(), "One -> All");

        s = service.next(id, SettingKey.REPEAT);
        assertEquals(RepeatMode.NONE, s.repeatMode(), "All -> Off");

        s = service.previous(id, SettingKey.REPEAT);
        assertEquals(RepeatMode.ALL, s.repeatMode(), "backward from Off -> All");
    }

    @Test
    void overlayStyleCyclesForwardAndWraps() {
        SettingsService service = newService();
        UUID id = playerId();

        PlayerSettings s = service.next(id, SettingKey.OVERLAY_STYLE);
        assertEquals(OverlayStyle.OFF, s.overlayStyle());

        s = service.next(id, SettingKey.OVERLAY_STYLE);
        assertEquals(OverlayStyle.ACTIONBAR, s.overlayStyle());

        s = service.next(id, SettingKey.OVERLAY_STYLE);
        assertEquals(OverlayStyle.BOSSBAR, s.overlayStyle(), "ACTIONBAR wraps to BOSSBAR");

        s = service.previous(id, SettingKey.OVERLAY_STYLE);
        assertEquals(OverlayStyle.ACTIONBAR, s.overlayStyle(), "backward from BOSSBAR -> ACTIONBAR");
    }

    @Test
    void pageSizeCyclesThroughConfiguredValuesAndWraps() {
        SettingsService service = newService();
        UUID id = playerId();

        PlayerSettings s = service.next(id, SettingKey.PAGE_SIZE);
        assertEquals(27, s.pageSize(), "the configured default (24 -> 18) advances to the next size");

        s = service.next(id, SettingKey.PAGE_SIZE);
        assertEquals(36, s.pageSize(), "page size advances through the allowed values");

        s = service.next(id, SettingKey.PAGE_SIZE);
        assertEquals(9, s.pageSize(), "page size wraps back to the smallest value");

        s = service.previous(id, SettingKey.PAGE_SIZE);
        assertEquals(36, s.pageSize(), "backward cycling reverses the step");
    }

    @Test
    void booleanSettingsToggleInBothDirections() {
        SettingsService service = newService();
        UUID id = playerId();

        for (SettingKey key : new SettingKey[]{
                SettingKey.SHUFFLE, SettingKey.OVERLAY_ENABLED,
                SettingKey.AUTO_RESUME, SettingKey.AUTO_PLAY_NEXT}) {
            boolean initial = booleanOf(service.getSettings(id), key);
            PlayerSettings flipped = service.next(id, key);
            PlayerSettings restored = service.next(id, key);
            PlayerSettings flippedAgain = service.previous(id, key);
            assertEquals(!initial, booleanOf(flipped, key), key + " toggles with next");
            assertEquals(initial, booleanOf(restored, key), key + " toggles back with next");
            assertEquals(!initial, booleanOf(flippedAgain, key), key + " toggles again with previous");
        }
    }

    private static boolean booleanOf(PlayerSettings s, SettingKey key) {
        return switch (key) {
            case SHUFFLE -> s.shuffle();
            case OVERLAY_ENABLED -> s.overlayEnabled();
            case AUTO_RESUME -> s.autoResume();
            case AUTO_PLAY_NEXT -> s.autoPlayNext();
            default -> throw new IllegalArgumentException(key.name());
        };
    }

    @Test
    void changesReturnNewImmutableSnapshots() {
        SettingsService service = newService();
        UUID id = playerId();

        PlayerSettings before = service.getSettings(id);
        PlayerSettings after = service.next(id, SettingKey.VOLUME);

        assertNotSame(before, after, "next returns a new snapshot");
        assertEquals(PlayerSettings.defaults(24), before, "the original snapshot is untouched");

        PlayerSettings again = service.next(id, SettingKey.VOLUME);
        assertEquals(after.volume(), again.volume(), "stored snapshot advances from the previous change");
    }

    @Test
    void changesPersistAndReload() {
        UUID id = playerId();
        SettingsService service = newService();
        service.next(id, SettingKey.VOLUME);   // 100 (clamped)
        service.previous(id, SettingKey.VOLUME); // 90
        service.next(id, SettingKey.SPEED);    // 1.25
        service.next(id, SettingKey.SHUFFLE);  // true
        store.flush();

        SettingsService reloaded = newService();
        PlayerSettings s = reloaded.getSettings(id);
        assertEquals(90, s.volume());
        assertEquals(1.25, s.playbackSpeed());
        assertTrue(s.shuffle());
    }

    @Test
    void snapshotImmutableAcrossMutations() {
        SettingsService service = newService();
        UUID id = playerId();
        PlayerSettings snapshot = service.getSettings(id);
        service.next(id, SettingKey.SPEED);
        service.next(id, SettingKey.SPEED);
        assertEquals(PlayerSettings.defaults(24), snapshot,
                "a snapshot taken before mutations never changes");
    }
}
