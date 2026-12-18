package com.tofemusic.settings;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * R-01 regression: settings on disk are never replaced by defaults. Uses the
 * real store on a temp directory and only its long-standing public methods.
 */
class SettingsDataIntegrityTest {

    private static final Logger LOGGER = Logger.getLogger("TofeMusic-Test");

    @TempDir
    Path tempDir;

    private final List<SettingsStore> stores = new ArrayList<>();

    @AfterEach
    void tearDown() {
        stores.forEach(SettingsStore::shutdown);
    }

    private Path dir() {
        return tempDir.resolve("settings");
    }

    private SettingsStore open() {
        SettingsStore store = new SettingsStore(dir(), LOGGER, 24);
        stores.add(store);
        store.loadAll();
        return store;
    }

    /** Writes custom settings (volume 30, speed 2.0) for the player and closes the store. */
    private void seed(UUID playerId) {
        SettingsStore seed = new SettingsStore(dir(), LOGGER, 24);
        seed.loadAll();
        seed.put(playerId, PlayerSettings.defaults(24).withVolume(30).withSpeed(2.0));
        seed.shutdown();
    }

    private PlayerSettings reload(UUID playerId) {
        SettingsStore store = open();
        return store.get(playerId);
    }

    @Test
    void corruptFileIsNotOverwrittenByAChange() throws IOException {
        Files.createDirectories(dir());
        UUID playerId = UUID.randomUUID();
        Path file = dir().resolve(playerId + ".yml");
        Files.writeString(file, "volume: not-a-number\n");
        byte[] original = Files.readAllBytes(file);

        SettingsStore store = open();
        store.update(playerId, s -> s.withVolume(50));
        store.flush();
        store.flush();

        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    void fileCorruptedWhileOfflineIsNotOverwritten() throws IOException {
        UUID playerId = UUID.randomUUID();
        seed(playerId);
        SettingsStore store = open();
        store.unload(playerId);
        Path file = dir().resolve(playerId + ".yml");
        Files.writeString(file, "volume: [broken\n");
        byte[] original = Files.readAllBytes(file);

        store.update(playerId, s -> s.withVolume(50));
        store.flush();
        store.flush();

        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    void queryBeforePreloadDoesNotHideTheFileValues() {
        UUID playerId = UUID.randomUUID();
        seed(playerId);
        SettingsStore store = open();
        store.unload(playerId);

        // An API query for the offline player, then the player joins.
        store.getOrCreate(playerId);
        store.preload(playerId);
        store.flush();
        store.update(playerId, s -> s.withVolume(50));
        store.flush();
        store.flush();

        PlayerSettings onDisk = reload(playerId);
        assertNotNull(onDisk);
        assertEquals(50, onDisk.volume());
        assertEquals(2.0, onDisk.playbackSpeed(), 1e-9);
    }

    @Test
    void updateBeforeLoadIsAppliedToTheFileValue() {
        UUID playerId = UUID.randomUUID();
        seed(playerId);
        SettingsStore store = open();
        store.unload(playerId);

        // A mutation for a player whose data is not in memory (API, offline).
        store.update(playerId, s -> s.withVolume(50));
        store.flush();
        store.flush();

        PlayerSettings onDisk = reload(playerId);
        assertNotNull(onDisk);
        assertEquals(50, onDisk.volume());
        assertEquals(2.0, onDisk.playbackSpeed(), 1e-9);
    }

    @Test
    void confirmedMissingFileStartsFromDefaults() {
        SettingsStore store = open();
        UUID playerId = UUID.randomUUID();

        PlayerSettings updated = store.update(playerId, s -> s.withVolume(70));
        store.flush();

        assertNotNull(updated);
        PlayerSettings onDisk = reload(playerId);
        assertEquals(PlayerSettings.defaults(24).withVolume(70), onDisk);
    }
}
