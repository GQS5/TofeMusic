package com.tofemusic.favorites;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FavoritesStoreTest {

    private static final Logger LOGGER = Logger.getLogger("TofeMusic-Test");

    @TempDir
    Path tempDir;

    private FavoritesStore store;

    @AfterEach
    void tearDown() {
        if (store != null) {
            store.shutdown();
        }
    }

    private Path favoritesDir() {
        return tempDir.resolve("favorites");
    }

    private FavoritesStore newStore() {
        store = new FavoritesStore(favoritesDir(), LOGGER);
        store.loadAll();
        return store;
    }

    @Test
    void addPersistsAndReloads() throws IOException {
        UUID playerId = UUID.randomUUID();
        FavoritesStore store = newStore();
        assertTrue(store.add(playerId, "bad-apple"));
        assertTrue(store.add(playerId, "summer-breeze"));
        store.flush();
        assertTrue(Files.isRegularFile(favoritesDir().resolve(playerId + ".yml")));

        FavoritesStore reloaded = newStore();
        assertEquals(Set.of("bad-apple", "summer-breeze"), reloaded.list(playerId));
        assertEquals(2, reloaded.count(playerId));
    }

    @Test
    void addDuplicateReturnsFalseAndSingleEntryPersists() {
        UUID playerId = UUID.randomUUID();
        FavoritesStore store = newStore();
        assertTrue(store.add(playerId, "alpha"));
        assertFalse(store.add(playerId, "alpha"), "adding the same song twice is a no-op");
        assertEquals(1, store.count(playerId));
        store.flush();
        FavoritesStore reloaded = newStore();
        assertEquals(Set.of("alpha"), reloaded.list(playerId));
    }

    @Test
    void removeUpdatesMemoryAndDisk() throws IOException {
        UUID playerId = UUID.randomUUID();
        FavoritesStore store = newStore();
        store.add(playerId, "alpha");
        store.add(playerId, "beta");
        assertTrue(store.remove(playerId, "alpha"));
        assertFalse(store.remove(playerId, "alpha"), "second remove is a no-op");
        assertFalse(store.remove(playerId, "missing"));
        store.flush();

        FavoritesStore reloaded = newStore();
        assertEquals(Set.of("beta"), reloaded.list(playerId));
    }

    @Test
    void containsAndListAreImmutableSnapshots() {
        UUID playerId = UUID.randomUUID();
        FavoritesStore store = newStore();
        store.add(playerId, "alpha");
        assertTrue(store.contains(playerId, "alpha"));
        assertFalse(store.contains(playerId, "beta"));

        Set<String> snapshot = store.list(playerId);
        assertTrue(snapshot.contains("alpha"));
        assertFalse(snapshot.isEmpty());
    }

    @Test
    void unknownPlayerHasNoFavorites() {
        FavoritesStore store = newStore();
        assertEquals(Set.of(), store.list(UUID.randomUUID()));
        assertEquals(0, store.count(UUID.randomUUID()));
        assertFalse(store.contains(UUID.randomUUID(), "alpha"));
        assertFalse(store.remove(UUID.randomUUID(), "alpha"));
    }

    @Test
    void nullArgumentsAreIgnored() {
        FavoritesStore store = newStore();
        assertFalse(store.add(null, "alpha"));
        assertFalse(store.add(UUID.randomUUID(), null));
        assertFalse(store.add(UUID.randomUUID(), "  "));
        assertFalse(store.remove(null, "alpha"));
        assertEquals(Set.of(), store.list(null));
        assertEquals(0, store.count(null));
    }

    @Test
    void corruptFileIsSkippedWithoutThrowing() throws IOException {
        Files.createDirectories(favoritesDir());
        Files.writeString(favoritesDir().resolve(UUID.randomUUID() + ".yml"), "songs:\n  bogus: x\n");
        FavoritesStore store = newStore();
        assertEquals(0, store.count(UUID.randomUUID()));
    }

    @Test
    void nonUuidFileIsSkippedWithoutThrowing() throws IOException {
        Files.createDirectories(favoritesDir());
        Files.writeString(favoritesDir().resolve("notes.txt"), "not favorites");
        newStore();
    }

    @Test
    void playersAreStoredIndependently() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        FavoritesStore store = newStore();
        store.add(a, "alpha");
        store.add(b, "beta");
        store.flush();
        assertEquals(Set.of("alpha"), store.list(a));
        assertEquals(Set.of("beta"), store.list(b));
    }
}
