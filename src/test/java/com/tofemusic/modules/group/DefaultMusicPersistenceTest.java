package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.core.storage.StorageDomain;
import com.tofemusic.core.storage.StorageManager;
import com.tofemusic.core.storage.YamlStore;
import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Default Music persistence through the shared {@link StorageManager}: atomic
 * writes, explicit results, corrupt-data preservation and world UUID identity.
 */
class DefaultMusicPersistenceTest {

    private static final Logger LOGGER = Logger.getLogger("default-music-persistence-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    @TempDir
    Path temp;

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final DefaultMusicTestSupport.ManualTransitionScheduler scheduler =
            new DefaultMusicTestSupport.ManualTransitionScheduler();
    private final GroupRegionManager regions = new GroupRegionManager(10, 100_000, LOGGER);
    private final GroupSessionManager sessions = new GroupSessionManager(engine,
            name -> java.util.concurrent.CompletableFuture.completedFuture(List.of()), LOGGER);
    private final PlaylistAPI playlists = DefaultMusicTestSupport.playlists(Map.of(
            "calm", List.of("song-a"),
            "forest", List.of("song-c"),
            "empty", List.of()));
    private final UUID worldA = UUID.randomUUID();
    private final UUID worldB = UUID.randomUUID();

    private StorageManager storage;
    private Path root;

    @BeforeEach
    void setUp() throws IOException {
        root = temp.resolve("data");
        storage = new StorageManager(root, LOGGER);
        storage.start();
    }

    @AfterEach
    void tearDown() {
        if (storage != null) {
            storage.close();
        }
    }

    private DefaultMusicManager manager() {
        return new DefaultMusicManager(engine, playlists, regions, sessions,
                DefaultMusicTestSupport.DIRECT, List::of, DefaultMusicConfig.defaults(),
                LOGGER, scheduler);
    }

    private DefaultMusicManager loadedManager(YamlStore store) {
        DefaultMusicManager manager = manager();
        manager.attach(store);
        store.loadAsync().join();
        manager.applyLoaded(store.data());
        return manager;
    }

    @Test
    void assignmentsAndConfigRoundTrip() {
        YamlStore store = storage.store(StorageDomain.DEFAULT_MUSIC);
        DefaultMusicManager manager = loadedManager(store);
        manager.setGlobalPlaylist("calm").join();
        manager.setWorldPlaylist(worldA, "forest").join();
        manager.setFadeMillis(1500).join();
        manager.setRepeat(RepeatMode.ONE).join();

        store.loadAsync().join();
        DefaultMusicManager reloaded = loadedManager(store);

        assertEquals("calm", reloaded.assignments().globalPlaylist());
        assertEquals("forest", reloaded.assignments().forWorld(worldA).orElseThrow());
        assertEquals(1500L, reloaded.config().fadeMillis());
        assertEquals(RepeatMode.ONE, reloaded.config().repeat());
    }

    @Test
    void worldAssignmentsKeepTheirUuidIdentityAcrossReload() {
        YamlStore store = storage.store(StorageDomain.DEFAULT_MUSIC);
        DefaultMusicManager manager = loadedManager(store);
        manager.setGlobalPlaylist("calm").join();
        manager.setWorldPlaylist(worldA, "forest").join();

        DefaultMusicManager reloaded = loadedManager(store);

        assertEquals("forest", reloaded.resolve(worldA).playlist());
        assertEquals("calm", reloaded.resolve(worldB).playlist(),
                "a different world UUID never inherits the assignment");
    }

    @Test
    void anUnknownPlaylistReferenceIsRejected() {
        YamlStore store = storage.store(StorageDomain.DEFAULT_MUSIC);
        DefaultMusicManager manager = loadedManager(store);

        DefaultMusicResult missing = manager.setGlobalPlaylist("nope").join();
        DefaultMusicResult empty = manager.setGlobalPlaylist("empty").join();

        assertEquals(DefaultMusicResult.Reason.PLAYLIST_NOT_FOUND,
                assertInstanceOf(DefaultMusicResult.Rejected.class, missing).reason());
        assertEquals(DefaultMusicResult.Reason.PLAYLIST_EMPTY,
                assertInstanceOf(DefaultMusicResult.Rejected.class, empty).reason());
        assertNull(manager.assignments().globalPlaylist());
    }

    @Test
    void aStructurallyBrokenSectionDisablesSavingAndKeepsTheFile() {
        YamlStore store = storage.store(StorageDomain.DEFAULT_MUSIC);
        store.data().set(DefaultMusicManager.ROOT, "not-a-map");
        assertTrue(store.saveAsync().join().saved());
        DefaultMusicManager manager = loadedManager(store);

        assertFalse(manager.isWritable());
        DefaultMusicResult result = manager.setGlobalPlaylist("calm").join();

        assertInstanceOf(DefaultMusicResult.Rejected.class, result);
        assertEquals("not-a-map", store.data().getString(DefaultMusicManager.ROOT));
    }

    @Test
    void anInvalidWorldKeyIsReportedButKeptInTheFile() {
        YamlStore store = storage.store(StorageDomain.DEFAULT_MUSIC);
        store.data().set(DefaultMusicManager.WORLDS_PATH + ".not-a-uuid", "calm");
        assertTrue(store.saveAsync().join().saved());
        DefaultMusicManager manager = loadedManager(store);

        assertTrue(manager.assignments().worldPlaylists().isEmpty());
        assertTrue(manager.isWritable());
        assertEquals("calm",
                store.data().getString(DefaultMusicManager.WORLDS_PATH + ".not-a-uuid"),
                "the stored entry was never deleted");
    }

    @Test
    void aFailedWriteRollsTheMemoryChangeBack() throws IOException {
        YamlStore store = storage.store(StorageDomain.DEFAULT_MUSIC);
        DefaultMusicManager manager = loadedManager(store);
        Files.createDirectories(root.resolve("default-music.yml.tmp"));

        DefaultMusicResult result = manager.setGlobalPlaylist("calm").join();

        assertInstanceOf(DefaultMusicResult.Rejected.class, result);
        assertNull(manager.assignments().globalPlaylist(),
                "memory and disk never disagree");
    }

    @Test
    void anUnreadableFileIsNeverOverwritten() throws IOException {
        Files.createDirectories(root);
        Path file = root.resolve("default-music.yml");
        Files.writeString(file, "a: [unclosed\n");
        YamlStore store = storage.store(StorageDomain.DEFAULT_MUSIC);
        assertTrue(store.loadAsync().join().isFailure());
        DefaultMusicManager manager = manager();
        manager.attach(store);

        DefaultMusicResult result = manager.setGlobalPlaylist("calm").join();

        assertInstanceOf(DefaultMusicResult.Rejected.class, result);
        assertEquals("a: [unclosed\n", Files.readString(file), "every byte is preserved");
    }

    @Test
    void withoutStorageTheAssignmentStillAppliesInMemory() {
        DefaultMusicManager manager = loadedManagerWithoutStore();

        DefaultMusicResult result = manager.setGlobalPlaylist("calm").join();

        assertInstanceOf(DefaultMusicResult.Applied.class, result);
        assertEquals("calm", manager.assignments().globalPlaylist());
    }

    private DefaultMusicManager loadedManagerWithoutStore() {
        DefaultMusicManager manager = manager();
        manager.applyDefaults();
        return manager;
    }
}
