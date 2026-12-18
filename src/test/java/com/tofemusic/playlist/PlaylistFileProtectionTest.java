package com.tofemusic.playlist;

import com.tofemusic.model.Playlist;
import com.tofemusic.model.PlaylistRepeat;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-05 regression: creating or renaming a playlist never replaces a playlist
 * file that exists on disk. Uses only long-standing store methods.
 */
class PlaylistFileProtectionTest {

    private static final Logger LOGGER = Logger.getLogger("playlist-file-protection-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    @TempDir
    Path temp;

    private final List<PlaylistStore> stores = new ArrayList<>();

    @AfterEach
    void tearDown() {
        stores.forEach(PlaylistStore::shutdown);
    }

    private Path dir() {
        return temp.resolve("playlists");
    }

    private PlaylistStore open() {
        PlaylistStore store = new PlaylistStore(dir(), LOGGER);
        stores.add(store);
        store.loadAll();
        return store;
    }

    private static Playlist playlist(String name) {
        return new Playlist(name, List.of(), PlaylistRepeat.NONE, false);
    }

    private Path write(String fileName, String content) throws IOException {
        Files.createDirectories(dir());
        Path file = dir().resolve(fileName);
        Files.writeString(file, content);
        return file;
    }

    @Test
    void anExistingValidPlaylistIsNotRecreated() {
        PlaylistStore first = open();
        assertTrue(first.createIfAbsent(playlist("Chill")));
        first.flush();

        PlaylistStore store = open();
        assertFalse(store.createIfAbsent(playlist("chill")));
    }

    @Test
    void aMissingPlaylistIsCreated() {
        PlaylistStore store = open();
        assertTrue(store.createIfAbsent(playlist("Chill")));
        store.flush();
        assertTrue(Files.isRegularFile(dir().resolve("chill.yml")));
    }

    @Test
    void aCorruptFileIsNeverReplacedByCreate() throws IOException {
        Path file = write("chill.yml", "name: [unclosed\nsongs: 7\n");
        byte[] original = Files.readAllBytes(file);
        PlaylistStore store = open();

        boolean created = store.createIfAbsent(playlist("Chill"));
        store.flush();

        assertFalse(created, "a damaged file must block the name, not be replaced");
        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    void aCorruptFileIsNeverReplacedByRenameOrSave() throws IOException {
        Path file = write("chill.yml", "name: [unclosed\nsongs: 7\n");
        byte[] original = Files.readAllBytes(file);
        PlaylistStore store = open();
        store.createIfAbsent(playlist("Party"));
        store.rename(PlaylistStore.SERVER_OWNER, "Party", playlist("Chill"));
        store.save(playlist("Chill"));
        store.flush();

        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    void aTemporarilyLockedFileIsNotReplaced() throws IOException {
        Path file = write("chill.yml", PlaylistYaml.serialize(playlist("Chill")));
        byte[] original = Files.readAllBytes(file);
        PlaylistStore store;
        // On Windows the lock makes the read fail; elsewhere the file loads.
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE);
             FileLock ignored = channel.lock()) {
            store = open();
        }

        assertFalse(store.createIfAbsent(playlist("Chill")));
        store.flush();
        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    void aDuplicateNameFileKeepsItsBytes() throws IOException {
        write("a.yml", PlaylistYaml.serialize(playlist("Chill")));
        Path duplicate = write("b.yml", PlaylistYaml.serialize(playlist("Chill")));
        byte[] original = Files.readAllBytes(duplicate);
        PlaylistStore store = open();

        // "B" maps to b.yml, which holds the skipped duplicate.
        assertTrue(store.createIfAbsent(playlist("B")));
        store.flush();

        assertArrayEquals(original, Files.readAllBytes(duplicate));
        assertTrue(Files.isRegularFile(dir().resolve("b-2.yml")));
    }

    @Test
    void concurrentCreatesOfTheSameNameMakeOnePlaylist() throws InterruptedException {
        PlaylistStore store = open();
        int threads = 8;
        AtomicInteger created = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        for (int i = 0; i < threads; i++) {
            pool.execute(() -> {
                try {
                    start.await();
                } catch (InterruptedException e) {
                    return;
                }
                if (store.createIfAbsent(playlist(Math.random() < 0.5 ? "Party" : "PARTY"))) {
                    created.incrementAndGet();
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        store.flush();

        assertEquals(1, created.get());
        assertEquals(1, store.size());
        assertTrue(Files.isRegularFile(dir().resolve("party.yml")));
        assertFalse(Files.exists(dir().resolve("party-2.yml")));
    }
}
