package com.tofemusic.core.storage;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageManagerTest {

    @TempDir
    Path temp;

    private final Logger logger = Logger.getLogger("storage-test");
    private Path root;

    @BeforeEach
    void setUp() {
        logger.setLevel(Level.OFF);
        root = temp.resolve("data");
    }

    private StorageManager storage() throws IOException {
        StorageManager storage = new StorageManager(root, logger);
        storage.start();
        return storage;
    }

    @Test
    void loadsAnExistingFile() throws IOException {
        Files.createDirectories(root);
        Files.writeString(root.resolve("settings.yml"), "volume: 50\n");
        try (StorageManager storage = storage()) {
            YamlStore store = storage.store(StorageDomain.SETTINGS);
            YamlStore.LoadResult result = store.loadAsync().join();

            assertEquals(YamlStore.LoadResult.Kind.LOADED, result.kind());
            assertEquals(50, store.data().getInt("volume"));
            assertTrue(store.isLoaded());
            assertFalse(store.isCorrupt());
        }
    }

    @Test
    void missingFileIsEmptyAndSavable() throws IOException {
        try (StorageManager storage = storage()) {
            YamlStore store = storage.store(StorageDomain.FAVORITES);
            assertEquals(YamlStore.LoadResult.Kind.MISSING, store.loadAsync().join().kind());

            store.data().set("songs", List.of("a", "b"));
            YamlStore.SaveResult save = store.saveAsync().join();

            assertTrue(save.saved());
            assertTrue(Files.exists(store.file()));
        }
    }

    @Test
    void corruptFileIsNeverOverwritten() throws IOException {
        Files.createDirectories(root);
        Path file = root.resolve("settings.yml");
        Files.writeString(file, "a: [unclosed\n");
        try (StorageManager storage = storage()) {
            YamlStore store = storage.store(StorageDomain.SETTINGS);

            YamlStore.LoadResult load = store.loadAsync().join();
            assertTrue(load.isFailure(), "the parse failure is reported");
            assertTrue(store.isCorrupt());

            YamlStore.SaveResult save = store.saveAsync().join();
            assertFalse(save.saved(), "saving is refused while the file is unreadable");
            assertEquals("a: [unclosed\n", Files.readString(file),
                    "the unreadable file keeps every byte");
        }
    }

    @Test
    void previousGoodDataSurvivesACorruptReload() throws IOException {
        Files.createDirectories(root);
        Path file = root.resolve("settings.yml");
        Files.writeString(file, "name: good\n");
        try (StorageManager storage = storage()) {
            YamlStore store = storage.store(StorageDomain.SETTINGS);
            store.loadAsync().join();
            assertEquals("good", store.data().getString("name"));

            Files.writeString(file, "broken: [\n");
            store.loadAsync().join();

            assertEquals("good", store.data().getString("name"),
                    "a failed read never replaces good data with an empty config");
        }
    }

    @Test
    void savesAreAtomicAndLeaveNoTempFile() throws IOException {
        try (StorageManager storage = storage()) {
            YamlStore store = storage.store(StorageDomain.SETTINGS);
            store.data().set("x", 1);
            assertTrue(store.saveAsync().join().saved());

            assertFalse(Files.exists(store.file().resolveSibling("settings.yml.tmp")),
                    "the temp file is moved into place");
            YamlConfiguration reloaded = YamlConfiguration.loadConfiguration(store.file().toFile());
            assertEquals(1, reloaded.getInt("x"));
        }
    }

    @Test
    void saveFailuresAreReported() throws IOException {
        try (StorageManager storage = storage()) {
            YamlStore store = storage.store(StorageDomain.SETTINGS);
            Files.createDirectories(root.resolve("settings.yml.tmp"));
            store.data().set("x", 1);

            YamlStore.SaveResult save = store.saveAsync().join();

            assertFalse(save.saved());
            assertNotNull(save.cause(), "the I/O failure is surfaced, not swallowed");
        }
    }

    @Test
    void saveAllReportsEveryDomain() throws IOException {
        try (StorageManager storage = storage()) {
            storage.store(StorageDomain.SETTINGS);
            storage.store(StorageDomain.STATS);

            Map<StorageDomain, YamlStore.SaveResult> results = storage.saveAll().join();

            assertTrue(results.containsKey(StorageDomain.SETTINGS));
            assertTrue(results.containsKey(StorageDomain.STATS));
            assertTrue(results.get(StorageDomain.SETTINGS).saved());
        }
    }

    @Test
    void closeIsIdempotentAndRejectsFurtherUse() throws IOException {
        StorageManager storage = storage();
        storage.close();
        storage.close();

        assertTrue(storage.isClosed());
        assertThrows(IllegalStateException.class, () -> storage.store(StorageDomain.PLAYERS));
    }
}
