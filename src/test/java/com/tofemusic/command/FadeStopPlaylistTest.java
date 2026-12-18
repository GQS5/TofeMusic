package com.tofemusic.command;

import com.tofemusic.api.PlaylistListener;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.api.TofeMusicApi;
import com.tofemusic.engine.PlaybackDispatcher;
import com.tofemusic.engine.PlaybackEngine;
import com.tofemusic.engine.SongCache;
import com.tofemusic.engine.SongLibrary;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistSnapshot;
import com.tofemusic.parser.nbs.NbsSongParser;
import com.tofemusic.playback.FadeManager;
import com.tofemusic.playback.PlaybackExperienceConfig;
import com.tofemusic.playlist.PlaylistCoordinator;
import com.tofemusic.playlist.PlaylistStore;
import com.tofemusic.test.FakePlayer;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Guards the /music stop fade path against the playlist race: the delayed
 * fade-timer stop must clear the active playlist even when the current song
 * finishes during the fade, so the coordinator's own delayed auto-advance can
 * never start the next song after the player asked to stop.
 */
class FadeStopPlaylistTest {

    private static final Logger LOGGER = Logger.getLogger("TofeMusic-Test");
    private static final UUID PID = UUID.randomUUID();
    private static final long FADE_MS = 150;
    private static final long COORD_DELAY_MS = 300;

    @TempDir
    Path songsDir;

    @TempDir
    Path playlistsDir;

    private final List<String> events = new ArrayList<>();

    private static TestSongs.NbsSpec spec(String name, int lengthTicks, double tempo) {
        List<int[]> notes = new ArrayList<>();
        for (int t = 0; t < lengthTicks; t++) {
            notes.add(new int[]{t, 0, 0, 45});
        }
        return new TestSongs.NbsSpec(lengthTicks, 1, tempo, name, "test", "test", "test", false, 0, 0, notes);
    }

    private final class Stack implements AutoCloseable {

        final TestSongs.FakePlatform platform = new TestSongs.FakePlatform();
        final TestSongs.CountingNotePlayer player = new TestSongs.CountingNotePlayer();
        final PlaybackDispatcher dispatcher;
        final TofeMusicApi api;
        final PlaylistCoordinator coordinator;
        final FadeManager fadeManager;
        final MusicCommand command;

        Stack(int songCount) throws IOException {
            for (int i = 0; i < songCount; i++) {
                Path file = songsDir.resolve("song" + i + ".nbs");
                try (OutputStream out = Files.newOutputStream(file)) {
                    TestSongs.writeNbs(out, spec("song" + i, 10, 10.0));
                }
            }
            SongLibrary library = new SongLibrary(songsDir, new SongCache(100),
                    List.of(new NbsSongParser()), LOGGER);
            PlaybackEngine engine = new PlaybackEngine(player);
            dispatcher = new PlaybackDispatcher(engine, platform, 1);
            dispatcher.start();
            api = new TofeMusicApi(dispatcher, library);
            PlaylistStore store = new PlaylistStore(playlistsDir, LOGGER);
            store.loadAll();
            coordinator = new PlaylistCoordinator(api, store, LOGGER, null, COORD_DELAY_MS);
            api.addListener(coordinator);
            coordinator.addListener(new PlaylistListener() {
                @Override
                public void onStarted(PlaylistSnapshot snapshot) {
                    events.add("started:" + snapshot.getCurrentSongId());
                }

                @Override
                public void onSongChanged(PlaylistSnapshot snapshot) {
                    events.add("changed:" + snapshot.getCurrentSongId());
                }

                @Override
                public void onStopped(PlaylistSnapshot snapshot) {
                    events.add("stopped:" + snapshot.getCurrentSongId());
                }
            });
            fadeManager = new FadeManager(new PlaybackExperienceConfig(true, FADE_MS));
            Messages messages = Messages.defaults();
            command = new MusicCommand(api, coordinator, platform, messages, "test", 10, LOGGER,
                    p -> false, fadeManager);
        }

        void seedPlaylist(String name, String... songIds) throws Exception {
            assertInstanceOf(PlaylistResult.Created.class, coordinator.create(name).get());
            for (String songId : songIds) {
                assertInstanceOf(PlaylistResult.Added.class, coordinator.addSong(name, songId).get());
            }
        }

        void advance(double seconds) {
            dispatcher.advance(seconds);
        }

        void awaitActiveSong(String songId) {
            awaitTrue(() -> {
                try {
                    PlaylistResult r = coordinator.getActive(PID).get();
                    Optional<PlaybackSession> session = api.getSession(PID);
                    if (!(r instanceof PlaylistResult.Active(var s))) {
                        return false;
                    }
                    return songId.equals(s.getCurrentSongId())
                            && session.isPresent()
                            && songId.equals(session.get().getSong().id())
                            && session.get().getState() == PlaybackState.PLAYING;
                } catch (Exception e) {
                    return false;
                }
            }, "waiting for active song " + songId);
        }

        @Override
        public void close() {
            coordinator.shutdown();
            api.shutdown();
            fadeManager.shutdown();
        }
    }

    private static void awaitTrue(Callable<Boolean> condition, String message) {
        long deadline = System.currentTimeMillis() + 5000;
        Throwable last = null;
        while (System.currentTimeMillis() < deadline) {
            try {
                if (Boolean.TRUE.equals(condition.call())) {
                    return;
                }
            } catch (Exception e) {
                last = e;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                fail("interrupted while awaiting: " + message);
            }
        }
        fail(message + (last == null ? "" : ": " + last));
    }

    @Test
    void fadeStopDuringShortSongStillClearsPlaylist() throws Exception {
        try (Stack stack = new Stack(2)) {
            stack.seedPlaylist("p", "song0", "song1");
            stack.coordinator.start(PID, "p").get();
            stack.awaitActiveSong("song0");

            // The production /music stop fade path.
            stack.command.onCommand(FakePlayer.of(PID).player(), null, "music", new String[]{"stop"});

            // song0 (1s) finishes while the fade is still in progress.
            stack.advance(1.2);

            // Wait out the fade timer (150ms) and the coordinator's delayed advance (300ms).
            Thread.sleep(FADE_MS + COORD_DELAY_MS + 200);

            assertInstanceOf(PlaylistResult.NoActive.class, stack.coordinator.getActive(PID).get(),
                    "fade stop must clear the active playlist even when the song ends during the fade");
            assertTrue(stack.api.getSession(PID).isEmpty(), "engine session stopped after the fade");
            assertTrue(events.stream().anyMatch(e -> e.startsWith("stopped")),
                    "onStopped fired for the stop: " + events);
            assertFalse(events.stream().anyMatch(e -> e.startsWith("changed")),
                    "no song auto-advanced after the stop: " + events);
        }
    }

    @Test
    void fadeStopWhileSongStillPlayingClearsPlaylistOnce() throws Exception {
        try (Stack stack = new Stack(2)) {
            stack.seedPlaylist("p", "song0", "song1");
            stack.coordinator.start(PID, "p").get();
            stack.awaitActiveSong("song0");

            stack.command.onCommand(FakePlayer.of(PID).player(), null, "music", new String[]{"stop"});
            Thread.sleep(FADE_MS + COORD_DELAY_MS + 200);

            assertInstanceOf(PlaylistResult.NoActive.class, stack.coordinator.getActive(PID).get(),
                    "playlist cleared after the fade completes");
            assertTrue(stack.api.getSession(PID).isEmpty(), "engine session stopped after the fade");
            assertEquals(1, events.stream().filter(e -> e.startsWith("stopped")).count(),
                    "exactly one stopped event, no duplicate clears: " + events);
        }
    }

    /**
     * R-03 / S1-02: a song started while the stop fade runs must survive the
     * delayed stop. The fade timer may only end the playback it was asked to
     * end, never a newer request.
     */
    @Test
    void playDuringStopFadeIsNotCancelledByTheDelayedStop() throws Exception {
        try (Stack stack = new Stack(2)) {
            stack.api.play(PID, "song0", true).get(5, TimeUnit.SECONDS);
            awaitTrue(() -> stack.api.getSession(PID).isPresent(), "song0 started");

            stack.command.onCommand(FakePlayer.of(PID).player(), null, "music", new String[]{"stop"});
            // The player picks another song while the fade-out is still running.
            stack.api.play(PID, "song1", true).get(5, TimeUnit.SECONDS);

            Thread.sleep(FADE_MS + 250);

            Optional<PlaybackSession> session = stack.api.getSession(PID);
            assertTrue(session.isPresent(), "the delayed fade stop must not stop the newer song");
            assertEquals("song1", session.get().getSong().id());
        }
    }
}
