package com.tofemusic.modules.group;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.api.TofeMusicApi;
import com.tofemusic.core.engine.NativeMusicEngineService;
import com.tofemusic.engine.PlaybackDispatcher;
import com.tofemusic.engine.PlaybackEngine;
import com.tofemusic.engine.SongCache;
import com.tofemusic.engine.SongLibrary;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.parser.nbs.NbsSongParser;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * R-08: a shared SYNC timeline runs at 1.0x for everyone. One participant's
 * personal 2.0x speed must not finish the song early for the whole region.
 * Runs on the real engine, dispatcher, API and engine service.
 */
@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class SyncSpeedIsolationTest {

    private static final Logger LOGGER = Logger.getLogger("sync-speed-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    @TempDir
    Path songsDir;

    private final UUID fast = UUID.randomUUID();
    private final UUID normal = UUID.randomUUID();
    private PlaybackDispatcher dispatcher;
    private TofeMusicApi api;
    private SyncRegionSession session;

    @BeforeEach
    void setUp() throws IOException {
        for (String name : List.of("first", "second")) {
            List<int[]> notes = new ArrayList<>();
            for (int t = 0; t < 20; t++) {
                notes.add(new int[]{t, 0, 0, 45});
            }
            try (OutputStream out = Files.newOutputStream(songsDir.resolve(name + ".nbs"))) {
                // 20 ticks at 10 ticks per second: two seconds long.
                TestSongs.writeNbs(out, new TestSongs.NbsSpec(20, 1, 10.0, name, "test", "test", "test",
                        false, 0, 0, notes));
            }
        }
        Map<UUID, Double> speeds = Map.of(fast, 2.0, normal, 1.0);
        SettingsAPI settings = (SettingsAPI) Proxy.newProxyInstance(SettingsAPI.class.getClassLoader(),
                new Class<?>[]{SettingsAPI.class}, (target, method, args) -> switch (method.getName()) {
                    case "getSettings", "getSnapshot" ->
                            PlayerSettings.defaults().withSpeed(speeds.getOrDefault((UUID) args[0], 1.0));
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        SongLibrary library = new SongLibrary(songsDir, new SongCache(10), List.of(new NbsSongParser()), LOGGER);
        dispatcher = new PlaybackDispatcher(new PlaybackEngine(new TestSongs.CountingNotePlayer(), settings),
                new TestSongs.FakePlatform(), 1);
        dispatcher.start();
        api = new TofeMusicApi(dispatcher, library);
        NativeMusicEngineService engine = new NativeMusicEngineService(api);
        session = new SyncRegionSession("arena", RepeatMode.ALL, engine, LOGGER);
        engine.observe(new PlaybackListener() {
            @Override
            public void onFinish(PlaybackSession finished) {
                session.handleFinish(finished.getId());
            }
        });
    }

    @AfterEach
    void tearDown() {
        api.shutdown();
    }

    private void awaitBothPlaying(String song) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            boolean ready = api.getSession(fast).map(s -> s.getSong().id().equals(song)).orElse(false)
                    && api.getSession(normal).map(s -> s.getSong().id().equals(song)).orElse(false);
            if (ready) {
                return;
            }
            Thread.sleep(10);
        }
        fail("both participants should be playing " + song);
    }

    @Test
    void aFastListenerDoesNotEndTheSharedSongEarly() throws Exception {
        session.enter(fast, List.of("first", "second"));
        session.enter(normal, List.of("first", "second"));
        awaitBothPlaying("first");

        // 1.2 s of song time: 12 of 20 ticks at 1.0x, but 24 ticks at 2.0x.
        dispatcher.advance(1.2);
        dispatcher.submit(() -> null);

        assertEquals("first", session.currentSong(),
                "the region must still be on its first song after 60% of its length");
        assertEquals("first", api.getSession(fast).orElseThrow().getSong().id(),
                "the fast listener hears the shared timeline, not their personal speed");
    }

    @Test
    void theSharedSongStillAdvancesAtItsRealLength() throws Exception {
        session.enter(fast, List.of("first", "second"));
        session.enter(normal, List.of("first", "second"));
        awaitBothPlaying("first");

        dispatcher.advance(2.1);
        dispatcher.submit(() -> null);

        assertEquals("second", session.currentSong(), "the song ends at its real length");
    }
}
