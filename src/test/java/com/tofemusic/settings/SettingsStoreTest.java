package com.tofemusic.settings;

import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Persistence tests for {@link SettingsStore}: per-player round trips, atomic
 * writes, malformed-file tolerance, and player independence.
 */
class SettingsStoreTest {

    private static final Logger LOGGER = Logger.getLogger("TofeMusic-Test");

    @TempDir
    Path tempDir;

    private SettingsStore store;

    @AfterEach
    void tearDown() {
        if (store != null) {
            store.shutdown();
        }
    }

    private Path settingsDir() {
        return tempDir.resolve("settings");
    }

    private SettingsStore newStore() {
        return newStore(24);
    }

    private SettingsStore newStore(int defaultPageSize) {
        store = new SettingsStore(settingsDir(), LOGGER, defaultPageSize);
        store.loadAll();
        return store;
    }

    @Test
    void roundTripPersistsAndReloadsAllFields() throws IOException {
        UUID playerId = UUID.randomUUID();
        SettingsStore store = newStore();
        store.put(playerId, new PlayerSettings(70, 1.25, RepeatMode.ALL, true, false,
                OverlayStyle.BOSSBAR, true, true, 18));
        store.flush();

        assertTrue(Files.isRegularFile(settingsDir().resolve(playerId + ".yml")));

        SettingsStore reloaded = newStore();
        assertEquals(new PlayerSettings(70, 1.25, RepeatMode.ALL, true, false,
                OverlayStyle.BOSSBAR, true, true, 18), reloaded.get(playerId));
    }

    @Test
    void playersAreStoredIndependently() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        SettingsStore store = newStore();
        store.put(a, new PlayerSettings(10, 0.5, RepeatMode.NONE, false, true,
                OverlayStyle.ACTIONBAR, false, false, 12));
        store.put(b, new PlayerSettings(100, 2.0, RepeatMode.ONE, true, false,
                OverlayStyle.OFF, true, false, 36));
        store.flush();

        assertEquals(10, store.get(a).volume());
        assertEquals(100, store.get(b).volume());
        assertEquals(RepeatMode.NONE, store.get(a).repeatMode());
        assertEquals(RepeatMode.ONE, store.get(b).repeatMode());
        assertEquals(0.5, store.get(a).playbackSpeed());
        assertEquals(2.0, store.get(b).playbackSpeed());
    }

    @Test
    void atomicWritesLeaveNoTempFilesBehind() throws IOException {
        UUID playerId = UUID.randomUUID();
        SettingsStore store = newStore();
        store.put(playerId, PlayerSettings.defaults());
        store.flush();

        try (var stream = Files.list(settingsDir())) {
            assertFalse(stream.anyMatch(p -> p.getFileName().toString().contains(".tmp.")),
                    "no leftover temp files after an atomic write");
        }
    }

    @Test
    void malformedFileIsSkippedWithoutThrowing() throws IOException {
        Files.createDirectories(settingsDir());
        Files.writeString(settingsDir().resolve(UUID.randomUUID() + ".yml"), "volume: not-a-number\n");
        SettingsStore store = newStore();
        assertEquals(0, store.size());
    }

    @Test
    void nonUuidFileIsSkippedWithoutThrowing() throws IOException {
        Files.createDirectories(settingsDir());
        Files.writeString(settingsDir().resolve("notes.txt"), "not settings");
        newStore();
    }

    @Test
    void unknownPlayerFallsBackToDefaultsWithConfiguredPageSize() {
        SettingsStore store = newStore(12);
        assertFalse(store.contains(UUID.randomUUID()));
        assertNull(store.get(UUID.randomUUID()));
        assertEquals(9, store.getOrCreate(UUID.randomUUID()).pageSize(),
                "new players inherit the server-configured page size, snapped to a whole row");
    }

    @Test
    void putWithNullPlayerOrNullValueIsNoop() {
        SettingsStore store = newStore();
        store.put(null, PlayerSettings.defaults());
        store.put(UUID.randomUUID(), null);
        store.flush();
        assertEquals(0, store.size());
    }
}
