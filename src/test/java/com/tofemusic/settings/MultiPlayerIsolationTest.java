package com.tofemusic.settings;

import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class MultiPlayerIsolationTest {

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

    @Test
    void twoPlayersHaveIndependentSettings() {
        store = new SettingsStore(tempDir, LOGGER, 24);
        service = new SettingsService(store);
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();

        store.put(alice, new PlayerSettings(20, 0.5, RepeatMode.NONE, false, true,
                OverlayStyle.ACTIONBAR, false, true, 24));
        store.put(bob, new PlayerSettings(80, 2.0, RepeatMode.NONE, false, true,
                OverlayStyle.ACTIONBAR, false, true, 24));

        assertEquals(20, service.getSettings(alice).volume());
        assertEquals(0.5, service.getSettings(alice).playbackSpeed(), 0.001);
        assertEquals(80, service.getSettings(bob).volume());
        assertEquals(2.0, service.getSettings(bob).playbackSpeed(), 0.001);
    }

    @Test
    void settingsSnapshotsAreImmutableAndIndependent() {
        store = new SettingsStore(tempDir, LOGGER, 24);
        service = new SettingsService(store);
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();

        store.put(alice, new PlayerSettings(100, 1.0, RepeatMode.ONE, true, true,
                OverlayStyle.ACTIONBAR, false, true, 24));
        store.put(bob, new PlayerSettings(100, 1.0, RepeatMode.ALL, false, true,
                OverlayStyle.ACTIONBAR, false, true, 24));

        PlayerSettings aliceSnapshot = service.getSettings(alice);
        PlayerSettings bobSnapshot = service.getSettings(bob);

        assertEquals(RepeatMode.ONE, aliceSnapshot.repeatMode());
        assertNotEquals(aliceSnapshot.repeatMode(), bobSnapshot.repeatMode());
        assertEquals(false, bobSnapshot.shuffle());
    }

    @Test
    void cyclingSettingOnOnePlayerDoesNotAffectOther() {
        store = new SettingsStore(tempDir, LOGGER, 24);
        service = new SettingsService(store);
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();

        store.put(alice, new PlayerSettings(30, 1.0, RepeatMode.NONE, false, true,
                OverlayStyle.ACTIONBAR, false, true, 24));
        store.put(bob, new PlayerSettings(70, 1.0, RepeatMode.NONE, false, true,
                OverlayStyle.ACTIONBAR, false, true, 24));

        PlayerSettings cycled = service.next(alice, SettingKey.VOLUME);
        assertEquals(40, cycled.volume());
        assertEquals(70, service.getSettings(bob).volume());
    }

    @Test
    void defaultSettingsAreIdenticalForNewPlayers() {
        store = new SettingsStore(tempDir, LOGGER, 36);
        service = new SettingsService(store);
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();

        assertEquals(PlayerSettings.defaults(), service.getSettings(alice));
        assertEquals(service.getSettings(alice), service.getSettings(bob));
    }
}
