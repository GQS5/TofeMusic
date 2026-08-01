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

class FavoritesServiceTest {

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

    private FavoritesService newService() {
        store = new FavoritesStore(tempDir.resolve("favorites"), LOGGER);
        store.loadAll();
        return new FavoritesService(store);
    }

    @Test
    void toggleAddsAndRemoves() {
        FavoritesService service = newService();
        UUID playerId = UUID.randomUUID();
        assertTrue(service.toggle(playerId, "alpha"), "first toggle adds");
        assertTrue(service.isFavorite(playerId, "alpha"));
        assertFalse(service.toggle(playerId, "alpha"), "second toggle removes");
        assertFalse(service.isFavorite(playerId, "alpha"));
        assertEquals(0, service.count(playerId));
    }

    @Test
    void addAndRemoveReportChange() {
        FavoritesService service = newService();
        UUID playerId = UUID.randomUUID();
        assertTrue(service.add(playerId, "alpha"));
        assertFalse(service.add(playerId, "alpha"), "duplicate add reports no change");
        assertTrue(service.remove(playerId, "alpha"));
        assertFalse(service.remove(playerId, "alpha"), "missing remove reports no change");
    }

    @Test
    void listAndCountReflectStoredState() {
        FavoritesService service = newService();
        UUID playerId = UUID.randomUUID();
        service.add(playerId, "alpha");
        service.add(playerId, "beta");
        assertEquals(2, service.count(playerId));
        assertEquals(Set.of("alpha", "beta"), service.list(playerId));
    }

    @Test
    void persistenceSurvivesServiceRecreation() throws IOException {
        Path dir = tempDir.resolve("favorites");
        UUID playerId = UUID.randomUUID();
        FavoritesService service = new FavoritesService(new FavoritesStore(dir, LOGGER));
        service.add(playerId, "alpha");
        service.add(playerId, "beta");
        service.shutdown();
        assertTrue(Files.isRegularFile(dir.resolve(playerId + ".yml")));

        FavoritesStore reloadedStore = new FavoritesStore(dir, LOGGER);
        reloadedStore.loadAll();
        FavoritesService reloaded = new FavoritesService(reloadedStore);
        assertEquals(Set.of("alpha", "beta"), reloaded.list(playerId));
        assertTrue(reloaded.isFavorite(playerId, "alpha"));
        reloaded.shutdown();
    }

    @Test
    void removePersistsEmptySet() throws IOException {
        Path dir = tempDir.resolve("favorites");
        UUID playerId = UUID.randomUUID();
        FavoritesService service = new FavoritesService(new FavoritesStore(dir, LOGGER));
        service.add(playerId, "alpha");
        service.remove(playerId, "alpha");
        service.shutdown();

        FavoritesStore reloadedStore = new FavoritesStore(dir, LOGGER);
        reloadedStore.loadAll();
        FavoritesService reloaded = new FavoritesService(reloadedStore);
        assertEquals(0, reloaded.count(playerId));
        assertFalse(reloaded.isFavorite(playerId, "alpha"));
        reloaded.shutdown();
    }

    @Test
    void playersAreIndependent() {
        FavoritesService service = newService();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        service.toggle(a, "alpha");
        service.toggle(b, "beta");
        assertTrue(service.isFavorite(a, "alpha"));
        assertFalse(service.isFavorite(a, "beta"));
        assertTrue(service.isFavorite(b, "beta"));
        assertEquals(1, service.count(a));
    }
}
