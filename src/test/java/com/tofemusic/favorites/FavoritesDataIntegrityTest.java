package com.tofemusic.favorites;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R-01 regression: favorites on disk are never replaced by an empty set. */
class FavoritesDataIntegrityTest {

    private static final Logger LOGGER = Logger.getLogger("TofeMusic-Test");

    @TempDir
    Path tempDir;

    private final List<FavoritesStore> stores = new ArrayList<>();

    @AfterEach
    void tearDown() {
        stores.forEach(FavoritesStore::shutdown);
    }

    private Path dir() {
        return tempDir.resolve("favorites");
    }

    private FavoritesStore open() {
        FavoritesStore store = new FavoritesStore(dir(), LOGGER);
        stores.add(store);
        store.loadAll();
        return store;
    }

    private void seed(UUID playerId, String... songs) {
        FavoritesStore seed = new FavoritesStore(dir(), LOGGER);
        seed.loadAll();
        for (String song : songs) {
            seed.add(playerId, song);
        }
        seed.shutdown();
    }

    @Test
    void corruptFileSurvivesAToggle() throws IOException {
        Files.createDirectories(dir());
        UUID playerId = UUID.randomUUID();
        Path file = dir().resolve(playerId + ".yml");
        Files.writeString(file, "songs:\n  bogus: x\n");
        byte[] original = Files.readAllBytes(file);

        FavoritesStore store = open();
        store.toggle(playerId, "newsong");
        store.flush();
        store.flush();

        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    void favoritesSurviveATemporarilyLockedFile() throws IOException {
        UUID playerId = UUID.randomUUID();
        seed(playerId, "alpha", "beta");
        FavoritesStore store = open();
        store.unload(playerId);
        Path file = dir().resolve(playerId + ".yml");

        // On Windows the lock makes reads fail; elsewhere locks are advisory
        // and the read succeeds. Either way the existing favorites must survive.
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE);
             FileLock ignored = channel.lock()) {
            store.toggle(playerId, "gamma");
            store.flush();
            store.flush();
            store.flush();
        }
        store.flush();

        FavoritesStore reloaded = open();
        reloaded.preload(playerId);
        reloaded.flush();
        Set<String> onDisk = reloaded.list(playerId);
        assertTrue(onDisk.containsAll(Set.of("alpha", "beta")), "existing favorites lost: " + onDisk);
    }

    @Test
    void toggleForAnOfflinePlayerKeepsExistingFavorites() {
        UUID playerId = UUID.randomUUID();
        seed(playerId, "alpha");
        FavoritesStore store = open();
        store.unload(playerId);

        store.toggle(playerId, "beta");
        store.flush();
        store.flush();

        FavoritesStore reloaded = open();
        assertEquals(Set.of("alpha", "beta"), reloaded.list(playerId));
    }
}
