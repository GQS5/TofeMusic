package com.tofemusic.engine;

import com.tofemusic.api.SongLoadResult;
import com.tofemusic.parser.nbs.NbsSongParser;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-12: a load that finishes before its completion hook is registered must
 * not pin an in-flight entry. Otherwise a song added later stays "not found"
 * until a restart. Missing songs resolve almost instantly, which is exactly
 * the case that used to break, so many of them are requested.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class SongLibraryInflightTest {

    private static final Logger LOGGER = Logger.getLogger("song-library-inflight-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    @TempDir
    Path songsDir;

    @Test
    void songsAddedAfterAMissIndexAndLoad() throws Exception {
        SongLibrary library = new SongLibrary(songsDir, new SongCache(1000), List.of(new NbsSongParser()), LOGGER);
        int count = 400;
        for (int i = 0; i < count; i++) {
            SongLoadResult miss = library.loadAsync("late" + i).get(5, TimeUnit.SECONDS);
            assertTrue(miss instanceof SongLoadResult.NotFound, "not on disk yet: " + miss);
        }

        for (int i = 0; i < count; i++) {
            List<int[]> notes = new ArrayList<>();
            notes.add(new int[]{0, 0, 0, 45});
            try (OutputStream out = Files.newOutputStream(songsDir.resolve("late" + i + ".nbs"))) {
                TestSongs.writeNbs(out, new TestSongs.NbsSpec(1, 1, 10.0, "late" + i, "test", "test", "test",
                        false, 0, 0, notes));
            }
        }
        library.rescan();

        int loaded = 0;
        for (int i = 0; i < count; i++) {
            if (library.loadAsync("late" + i).get(5, TimeUnit.SECONDS) instanceof SongLoadResult.Loaded) {
                loaded++;
            }
        }
        assertEquals(count, loaded, "every song added after a miss must load");
    }
}
