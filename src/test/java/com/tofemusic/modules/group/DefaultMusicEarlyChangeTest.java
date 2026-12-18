package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.core.storage.StorageDomain;
import com.tofemusic.core.storage.StorageManager;
import com.tofemusic.core.storage.YamlStore;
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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * R-04 (S6-02) regression: a Default Music change made before
 * {@code default-music.yml} finished loading never replaces the file.
 */
class DefaultMusicEarlyChangeTest {

    private static final Logger LOGGER = Logger.getLogger("default-music-early-change-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    @TempDir
    Path temp;

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final GroupRegionManager regions = new GroupRegionManager(10, 100_000, LOGGER);
    private final GroupSessionManager sessions = new GroupSessionManager(engine,
            name -> java.util.concurrent.CompletableFuture.completedFuture(List.of()), LOGGER);
    private final PlaylistAPI playlists = DefaultMusicTestSupport.playlists(Map.of(
            "calm", List.of("song-a"), "forest", List.of("song-c")));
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
        storage.close();
    }

    @Test
    void aChangeBeforeTheLoadIsRefusedAndTheFileSurvives() throws IOException {
        UUID world = UUID.randomUUID();
        YamlStore store = storage.store(StorageDomain.DEFAULT_MUSIC);
        Path file = store.file();
        Files.createDirectories(file.getParent());
        Files.writeString(file, "default-music:\n  worlds:\n    " + world + ": forest\n  fade-ms: 2500\n");
        byte[] original = Files.readAllBytes(file);
        DefaultMusicManager manager = new DefaultMusicManager(engine, playlists, regions, sessions,
                DefaultMusicTestSupport.DIRECT, List::of, DefaultMusicConfig.defaults(), LOGGER,
                new DefaultMusicTestSupport.ManualTransitionScheduler());
        manager.attach(store);

        DefaultMusicResult early = manager.setGlobalPlaylist("calm").join();

        DefaultMusicResult.Rejected rejected = assertInstanceOf(DefaultMusicResult.Rejected.class, early);
        assertEquals(DefaultMusicResult.Reason.NOT_READY, rejected.reason());
        assertArrayEquals(original, Files.readAllBytes(file));

        store.loadAsync().join();
        manager.applyLoaded(store.data());
        assertEquals("forest", manager.assignments().forWorld(world).orElseThrow());
        manager.setGlobalPlaylist("calm").join();
        assertEquals("forest", YamlStoreView.read(file).getString(DefaultMusicManager.WORLDS_PATH + "." + world));
    }

    /** Reads a YAML file the same way the server does. */
    static final class YamlStoreView {
        static org.bukkit.configuration.file.YamlConfiguration read(Path file) {
            return org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file.toFile());
        }
    }
}
