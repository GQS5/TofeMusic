package com.tofemusic.playlist;

import com.tofemusic.model.Playlist;
import com.tofemusic.model.PlaylistEntry;
import com.tofemusic.model.PlaylistRepeat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaylistStoreTest {

    private static final Logger LOGGER = Logger.getLogger("TofeMusic-Test");

    @TempDir
    Path tempDir;

    private Path playlistsDir() {
        return tempDir.resolve("playlists");
    }

    private PlaylistStore newStore() {
        PlaylistStore store = new PlaylistStore(playlistsDir(), LOGGER);
        store.loadAll();
        return store;
    }

    private static Playlist playlist(String name, List<PlaylistEntry> entries) {
        return new Playlist(name, entries, PlaylistRepeat.NONE, false);
    }

    @Test
    void createPersistsAndReloads() {
        PlaylistStore store = newStore();
        assertTrue(store.createIfAbsent(playlist("Roadtrip", List.of(PlaylistEntry.of("alpha")))));
        store.flush();
        assertTrue(Files.isRegularFile(playlistsDir().resolve("roadtrip.yml")));

        PlaylistStore reloaded = newStore();
        Optional<Playlist> loaded = reloaded.get("ROADTRIP");
        assertTrue(loaded.isPresent());
        assertEquals("Roadtrip", loaded.get().getName());
        assertEquals(List.of("alpha"), loaded.get().getSongIds());
    }

    @Test
    void createRejectsDuplicateNameCaseInsensitively() {
        PlaylistStore store = newStore();
        assertTrue(store.createIfAbsent(playlist("Roadtrip", List.of())));
        assertFalse(store.createIfAbsent(playlist("roadtrip", List.of())));
        assertEquals(1, store.size());
        store.flush();
    }

    @Test
    void saveUpdatesExistingPlaylist() {
        PlaylistStore store = newStore();
        store.createIfAbsent(playlist("p", List.of(PlaylistEntry.of("alpha"))));
        store.save(playlist("p", List.of(PlaylistEntry.of("beta"), PlaylistEntry.of("gamma"))));
        store.flush();

        PlaylistStore reloaded = newStore();
        Optional<Playlist> loaded = reloaded.get("p");
        assertTrue(loaded.isPresent());
        assertEquals(List.of("beta", "gamma"), loaded.get().getSongIds());
    }

    @Test
    void deleteRemovesEntryAndFile() throws IOException {
        PlaylistStore store = newStore();
        store.createIfAbsent(playlist("gone", List.of(PlaylistEntry.of("alpha"))));
        store.flush();
        assertTrue(store.delete("gone").isPresent());
        store.flush();
        assertFalse(store.get("gone").isPresent());
        assertFalse(Files.exists(playlistsDir().resolve("gone.yml")));
    }

    @Test
    void deleteMissingReturnsEmpty() {
        PlaylistStore store = newStore();
        assertTrue(store.delete("nope").isEmpty());
    }

    @Test
    void collisionsAllocateDistinctFiles() throws IOException {
        PlaylistStore store = newStore();
        store.createIfAbsent(playlist("a-b", List.of()));
        store.createIfAbsent(playlist("A B", List.of()));
        store.flush();
        assertEquals(2, store.size());
        assertTrue(Files.exists(playlistsDir().resolve("a-b.yml")), "first keeps the plain slug");
        long files = Files.list(playlistsDir()).filter(Files::isRegularFile).count();
        assertEquals(2, files, "both playlists must land in distinct files");
    }

    @Test
    void corruptFileIsSkippedWithoutThrowing() throws IOException {
        Files.createDirectories(playlistsDir());
        Files.writeString(playlistsDir().resolve("broken.yml"), "name: p\nbogus: yes\n");
        PlaylistStore store = newStore();
        assertEquals(0, store.size());
        assertFalse(store.get("p").isPresent());
    }

    @Test
    void renameMovesKeyAndFile() {
        PlaylistStore store = newStore();
        store.createIfAbsent(playlist("old", List.of(PlaylistEntry.of("alpha"))));
        assertTrue(store.rename("old", playlist("new name", List.of(PlaylistEntry.of("alpha")))));
        store.flush();
        assertTrue(store.get("old").isEmpty());
        assertTrue(store.get("new name").isPresent());
        assertTrue(Files.exists(playlistsDir().resolve("new-name.yml")));
        assertFalse(Files.exists(playlistsDir().resolve("old.yml")));
    }

    @Test
    void renameMissingReturnsFalse() {
        PlaylistStore store = newStore();
        assertFalse(store.rename("missing", playlist("moved", List.of())));
    }

    @Test
    void allReturnsSortedNames() {
        PlaylistStore store = newStore();
        store.createIfAbsent(playlist("zeta", List.of()));
        store.createIfAbsent(playlist("Alpha", List.of()));
        store.createIfAbsent(playlist("mid", List.of()));
        List<Playlist> all = store.all();
        assertEquals(List.of("Alpha", "mid", "zeta"), all.stream().map(Playlist::getName).toList());
        store.flush();
    }
}
