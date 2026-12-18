package com.tofemusic.playlist;

import com.tofemusic.model.Playlist;
import com.tofemusic.model.PlaylistRepeat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R-05 regression: explicit create outcomes and observable write failures. */
class PlaylistCreateOutcomeTest {

    private static final Logger LOGGER = Logger.getLogger("playlist-create-outcome-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    @TempDir
    Path temp;

    private PlaylistStore store;

    @AfterEach
    void tearDown() {
        if (store != null) {
            store.shutdown();
        }
    }

    private static Playlist playlist(String name) {
        return new Playlist(name, List.of(), PlaylistRepeat.NONE, false);
    }

    @Test
    void aDamagedFileIsReportedAsAConflict() throws IOException {
        Path dir = temp.resolve("playlists");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("chill.yml"), "name: [unclosed\nsongs: 7\n");
        store = new PlaylistStore(dir, LOGGER);
        store.loadAll();

        assertEquals(PlaylistStore.CreateOutcome.DAMAGED_FILE, store.create(null, playlist("Chill")));
        assertTrue(store.damagedFiles().containsKey(dir.resolve("chill.yml")));
        assertEquals(PlaylistStore.CreateOutcome.CREATED, store.create(null, playlist("Party")));
        assertEquals(PlaylistStore.CreateOutcome.EXISTS, store.create(null, playlist("party")));
    }

    @Test
    void aFailedWriteIsCountedAndLogged() throws IOException {
        Path dir = temp.resolve("playlists");
        store = new PlaylistStore(dir, LOGGER);
        store.loadAll();
        Files.delete(dir);
        Files.writeString(dir, "not a directory");

        store.create(null, playlist("Party"));
        store.flush();

        assertEquals(1, store.failedWrites());
    }
}
