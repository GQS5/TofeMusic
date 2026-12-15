package com.tofemusic.playlist;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistListener;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.api.TofeMusicApi;
import com.tofemusic.engine.PlaybackDispatcher;
import com.tofemusic.engine.PlaybackEngine;
import com.tofemusic.engine.SongCache;
import com.tofemusic.engine.SongLibrary;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Playlist;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaylistSnapshot;
import com.tofemusic.parser.nbs.NbsSongParser;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;
import com.tofemusic.settings.SettingsAPI;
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
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * End-to-end playlist behavior through the real engine stack: synthetic .nbs
 * files, a real {@link SongLibrary}, the single-owner {@link PlaybackDispatcher}
 * and a seeded coordinator. Advancement is driven deterministically via
 * {@link PlaybackDispatcher#advance(double)}.
 */
class PlaylistCoordinatorTest {

    private static final Logger LOGGER = Logger.getLogger("TofeMusic-Test");
    private static final UUID PID = UUID.randomUUID();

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

    private final class Fixture implements AutoCloseable {

        final TestSongs.FakePlatform platform = new TestSongs.FakePlatform();
        final TestSongs.CountingNotePlayer player = new TestSongs.CountingNotePlayer();
        final PlaybackDispatcher dispatcher;
        final TofeMusicApi api;
        final PlaylistStore store;
        final PlaylistCoordinator coordinator;

        Fixture(int songCount) throws IOException {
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
            store = new PlaylistStore(playlistsDir, LOGGER);
            store.loadAll();
            coordinator = new PlaylistCoordinator(api, store, LOGGER, new Random(42));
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

                @Override
                public void onError(PlaylistSnapshot snapshot, String reason) {
                    events.add("error:" + reason);
                }
            });
        }

        PlaylistResult await(PlaylistResult result) {
            return result;
        }

        void advance(double seconds) {
            dispatcher.advance(seconds);
        }

        @Override
        public void close() {
            coordinator.shutdown();
            api.shutdown();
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

    private static PlaylistSnapshot activeSnapshot(Fixture fixture) throws Exception {
        return ((PlaylistResult.Active) fixture.coordinator.getActive(PID).get()).snapshot();
    }

    private static PlaylistSnapshot activeSongIs(Fixture fixture, String songId) throws Exception {
        PlaylistResult result = fixture.coordinator.getActive(PID).get(5, TimeUnit.SECONDS);
        Optional<PlaybackSession> session = fixture.api.getSession(PID);
        if (result instanceof PlaylistResult.Active(var snapshot)
                && songId.equals(snapshot.getCurrentSongId())
                && session.isPresent()
                && songId.equals(session.get().getSong().id())
                && session.get().getState() == PlaybackState.PLAYING) {
            return snapshot;
        }
        return null;
    }

    private void seedPlaylist(Fixture fixture, String name, String... songIds) throws Exception {
        assertInstanceOf(PlaylistResult.Created.class, fixture.coordinator.create(name).get());
        for (String songId : songIds) {
            assertInstanceOf(PlaylistResult.Added.class, fixture.coordinator.addSong(name, songId).get());
        }
    }

    // ------------------------------------------------------------------

    @Test
    void addingDuplicateSongFailsAndKeepsPlaylistUnchanged() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0");

            PlaylistResult result = fixture.coordinator.addSong("p", "song0").get();
            assertInstanceOf(PlaylistResult.DuplicateSong.class, result, "exact duplicate rejected");
            assertEquals("song0", ((PlaylistResult.DuplicateSong) result).songId(), "carries the canonical song id");

            PlaylistResult.Shown shown = (PlaylistResult.Shown) fixture.coordinator.show("p").get();
            assertEquals(List.of("song0"), shown.snapshot().getEffectiveOrder(), "playlist unchanged");
        }
    }

    @Test
    void duplicateDetectionIgnoresCase() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0");

            PlaylistResult result = fixture.coordinator.addSong("p", "SONG0").get();
            assertInstanceOf(PlaylistResult.DuplicateSong.class, result, "case difference rejected as duplicate");

            PlaylistResult.Shown shown = (PlaylistResult.Shown) fixture.coordinator.show("p").get();
            assertEquals(List.of("song0"), shown.snapshot().getEffectiveOrder());
        }
    }

    @Test
    void duplicateDetectionIgnoresNbsExtension() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0");

            PlaylistResult result = fixture.coordinator.addSong("p", "song0.nbs").get();
            assertInstanceOf(PlaylistResult.DuplicateSong.class, result, ".nbs extension rejected as duplicate");

            PlaylistResult.Shown shown = (PlaylistResult.Shown) fixture.coordinator.show("p").get();
            assertEquals(List.of("song0"), shown.snapshot().getEffectiveOrder());
        }
    }

    @Test
    void addingDifferentSongsStillWorks() throws Exception {
        try (Fixture fixture = new Fixture(3)) {
            seedPlaylist(fixture, "p", "song0");

            assertInstanceOf(PlaylistResult.Added.class,
                    fixture.coordinator.addSong("p", "song1").get(), "first distinct song added");
            assertInstanceOf(PlaylistResult.Added.class,
                    fixture.coordinator.addSong("p", "song2").get(), "second distinct song added");

            PlaylistResult.Shown shown = (PlaylistResult.Shown) fixture.coordinator.show("p").get();
            assertEquals(List.of("song0", "song1", "song2"), shown.snapshot().getEffectiveOrder());
        }
    }

    @Test
    void createAddListShowRemoveDeleteCrud() throws Exception {
        try (Fixture fixture = new Fixture(3)) {
            assertInstanceOf(PlaylistResult.InvalidName.class,
                    fixture.coordinator.create("   ").get(), "blank names rejected");

            assertInstanceOf(PlaylistResult.Created.class, fixture.coordinator.create("Roadtrip").get());
            assertInstanceOf(PlaylistResult.InvalidName.class,
                    fixture.coordinator.create("roadtrip").get(), "case-insensitive duplicate rejected");

            assertInstanceOf(PlaylistResult.MissingSong.class,
                    fixture.coordinator.addSong("Roadtrip", "ghost").get(), "unknown song rejected");
            assertInstanceOf(PlaylistResult.Added.class,
                    fixture.coordinator.addSong("Roadtrip", "song0").get());
            assertInstanceOf(PlaylistResult.Added.class,
                    fixture.coordinator.addSong("Roadtrip", "song1").get());

            PlaylistResult.Listed listed = (PlaylistResult.Listed) fixture.coordinator.list().get();
            assertEquals(1, listed.playlists().size());
            assertEquals("Roadtrip", listed.playlists().get(0).name());
            assertEquals(2, listed.playlists().get(0).entryCount());

            PlaylistResult.Shown shown = (PlaylistResult.Shown) fixture.coordinator.show("Roadtrip").get();
            assertEquals(List.of("song0", "song1"), shown.snapshot().getEffectiveOrder());

            assertInstanceOf(PlaylistResult.InvalidPosition.class,
                    fixture.coordinator.removeSong("Roadtrip", 3).get());
            assertInstanceOf(PlaylistResult.Removed.class,
                    fixture.coordinator.removeSong("Roadtrip", 1).get());
            PlaylistResult.Shown afterRemove = (PlaylistResult.Shown) fixture.coordinator.show("Roadtrip").get();
            assertEquals(List.of("song1"), afterRemove.snapshot().getEffectiveOrder());

            assertInstanceOf(PlaylistResult.NotFound.class,
                    fixture.coordinator.show("missing").get());
            assertInstanceOf(PlaylistResult.Deleted.class,
                    fixture.coordinator.delete("Roadtrip").get());
            assertInstanceOf(PlaylistResult.NotFound.class,
                    fixture.coordinator.delete("Roadtrip").get());
        }
    }

    @Test
    void removeFirstMiddleAndLastSongs() throws Exception {
        try (Fixture fixture = new Fixture(3)) {
            seedPlaylist(fixture, "p", "song0", "song1", "song2");

            PlaylistResult.Removed mid = (PlaylistResult.Removed) fixture.coordinator.removeSong("p", 2).get();
            assertEquals(2, mid.position(), "result reports the 1-based position removed");
            assertEquals(List.of("song0", "song2"),
                    ((PlaylistResult.Shown) fixture.coordinator.show("p").get()).snapshot().getEffectiveOrder(),
                    "middle song removed");

            assertInstanceOf(PlaylistResult.Removed.class, fixture.coordinator.removeSong("p", 2).get());
            assertEquals(List.of("song0"),
                    ((PlaylistResult.Shown) fixture.coordinator.show("p").get()).snapshot().getEffectiveOrder(),
                    "last song removed");

            assertInstanceOf(PlaylistResult.Removed.class, fixture.coordinator.removeSong("p", 1).get());
            assertTrue(((PlaylistResult.Shown) fixture.coordinator.show("p").get())
                    .snapshot().getEffectiveOrder().isEmpty(), "first song removed leaves an empty playlist");
        }
    }

    @Test
    void invalidPositionLeavesPlaylistUnchanged() throws Exception {
        try (Fixture fixture = new Fixture(3)) {
            seedPlaylist(fixture, "p", "song0", "song1");

            assertInstanceOf(PlaylistResult.InvalidPosition.class,
                    fixture.coordinator.removeSong("p", 0).get(), "zero rejected");
            assertInstanceOf(PlaylistResult.InvalidPosition.class,
                    fixture.coordinator.removeSong("p", 3).get(), "past-the-end rejected");
            assertInstanceOf(PlaylistResult.NotFound.class,
                    fixture.coordinator.removeSong("missing", 1).get(), "unknown playlist rejected");

            PlaylistResult.Shown shown = (PlaylistResult.Shown) fixture.coordinator.show("p").get();
            assertEquals(List.of("song0", "song1"), shown.snapshot().getEffectiveOrder(),
                    "failed removals leave the playlist untouched");
        }
    }

    @Test
    void removePersistsAcrossReload() throws Exception {
        try (Fixture fixture = new Fixture(3)) {
            seedPlaylist(fixture, "p", "song0", "song1", "song2");
            assertInstanceOf(PlaylistResult.Removed.class, fixture.coordinator.removeSong("p", 2).get());
            fixture.store.flush();

            PlaylistStore reloaded = new PlaylistStore(playlistsDir, LOGGER);
            try {
                reloaded.loadAll();
                Optional<Playlist> loaded = reloaded.get("p");
                assertTrue(loaded.isPresent(), "removal persisted to disk");
                assertEquals(List.of("song0", "song2"), loaded.get().getSongIds(),
                        "reloaded playlist reflects the removal");
            } finally {
                reloaded.shutdown();
            }
        }
    }

    @Test
    void startPlaysFirstSongAndStatusReportsIt() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0", "song1");

            assertInstanceOf(PlaylistResult.Started.class, fixture.coordinator.start(PID, "p").get());
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "first song starts");

            PlaylistSnapshot snapshot = activeSnapshot(fixture);
            assertEquals("song0", snapshot.getCurrentSongId());
            assertEquals(PlaybackState.PLAYING, snapshot.getState());
            assertEquals(0, snapshot.getCurrentIndex());
            assertEquals(List.of("song0", "song1"), snapshot.getEffectiveOrder());
            assertEquals(List.of("p"), fixture.coordinator.playlistNames());

            Optional<PlaybackSession> session = fixture.api.getSession(PID);
            assertTrue(session.isPresent());
            assertEquals(PlaybackState.PLAYING, session.get().getState());
            assertEquals(List.of("started:song0"), events);
        }
    }

    @Test
    void finishAdvancesToNextSongAndFiresSongChanged() throws Exception {
        try (Fixture fixture = new Fixture(3)) {
            seedPlaylist(fixture, "p", "song0", "song1", "song2");
            fixture.coordinator.start(PID, "p").get();

            fixture.advance(1.2);
            awaitTrue(() -> activeSongIs(fixture, "song1") != null, "advances to song1");
            assertTrue(events.contains("changed:song1"), "onSongChanged fired: " + events);

            fixture.advance(1.2);
            awaitTrue(() -> activeSongIs(fixture, "song2") != null, "advances to song2");
        }
    }

    @Test
    void repeatAllWrapsAround() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0", "song1");
            fixture.coordinator.setRepeat("p", PlaylistRepeat.ALL).get();

            fixture.coordinator.start(PID, "p").get();
            fixture.advance(1.2);
            awaitTrue(() -> activeSongIs(fixture, "song1") != null, "reaches song1");
            fixture.advance(1.2);
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "wraps back to song0");

            Optional<PlaybackSession> session = fixture.api.getSession(PID);
            assertTrue(session.isPresent(), "playlist keeps playing after wrap");
        }
    }

    @Test
    void repeatNoneStopsAtEndOfPlaylist() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0", "song1");
            fixture.coordinator.start(PID, "p").get();

            fixture.advance(1.2);
            awaitTrue(() -> activeSongIs(fixture, "song1") != null, "reaches song1");
            fixture.advance(1.2);

            awaitTrue(() -> {
                try {
                    return fixture.coordinator.getActive(PID).get() instanceof PlaylistResult.NoActive;
                } catch (Exception e) {
                    return false;
                }
            }, "playlist stops at the end");
            assertTrue(fixture.api.getSession(PID).isEmpty(), "engine session cleared");
            assertTrue(events.contains("stopped:song1"), "onStopped fired: " + events);
        }
    }

    @Test
    void repeatOneLoopsCurrentSongForever() throws Exception {
        try (Fixture fixture = new Fixture(1)) {
            seedPlaylist(fixture, "p", "song0");
            fixture.coordinator.setRepeat("p", PlaylistRepeat.ONE).get();
            fixture.coordinator.start(PID, "p").get();

            fixture.advance(5.0);
            Optional<PlaybackSession> session = fixture.api.getSession(PID);
            assertTrue(session.isPresent(), "ONE repeats so the session survives");
            assertTrue(session.get().getLoopPolicy().enabled(), "song played with an enabled loop policy");
            awaitTrue(() -> {
                try {
                    return activeSongIs(fixture, "song0") != null;
                } catch (Exception e) {
                    return false;
                }
            }, "still on the current song");
            assertFalse(events.stream().anyMatch(e -> e.startsWith("changed")), "no advancement: " + events);
        }
    }

    @Test
    void nextAndPreviousWrapAround() throws Exception {
        try (Fixture fixture = new Fixture(3)) {
            seedPlaylist(fixture, "p", "song0", "song1", "song2");
            fixture.coordinator.start(PID, "p").get();

            assertInstanceOf(PlaylistResult.Advanced.class, fixture.coordinator.next(PID).get());
            awaitTrue(() -> activeSongIs(fixture, "song1") != null, "next -> song1");
            assertInstanceOf(PlaylistResult.Advanced.class, fixture.coordinator.next(PID).get());
            awaitTrue(() -> activeSongIs(fixture, "song2") != null, "next -> song2");
            assertInstanceOf(PlaylistResult.Advanced.class, fixture.coordinator.next(PID).get());
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "next wraps to song0");
            assertInstanceOf(PlaylistResult.Advanced.class, fixture.coordinator.previous(PID).get());
            awaitTrue(() -> activeSongIs(fixture, "song2") != null, "previous wraps back to song2");
        }
    }

    @Test
    void stopClearsActivePlaylistAndFiresStopped() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0", "song1");
            fixture.coordinator.start(PID, "p").get();
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "starts");

            assertInstanceOf(PlaylistResult.Stopped.class, fixture.coordinator.stop(PID).get());
            assertInstanceOf(PlaylistResult.NoActive.class, fixture.coordinator.getActive(PID).get());
            assertTrue(fixture.api.getSession(PID).isEmpty(), "engine session stopped");
            awaitTrue(() -> events.stream().anyMatch(e -> e.startsWith("stopped")), "onStopped fired");

            assertInstanceOf(PlaylistResult.NoActive.class, fixture.coordinator.stop(PID).get());
            assertInstanceOf(PlaylistResult.NoActive.class, fixture.coordinator.next(PID).get());
        }
    }

    @Test
    void missingSongsAreSkippedForward() throws Exception {
        try (Fixture fixture = new Fixture(3)) {
            seedPlaylist(fixture, "p", "song0", "song1", "song2");
            Files.delete(songsDir.resolve("song1.nbs"));
            fixture.api.reloadSongs();

            assertInstanceOf(PlaylistResult.Started.class, fixture.coordinator.start(PID, "p").get());
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "starts on song0");

            fixture.advance(1.2);
            awaitTrue(() -> activeSongIs(fixture, "song2") != null, "skips missing song1 -> song2");
            assertTrue(events.contains("changed:song2"), "advanced past the missing song");
        }
    }

    @Test
    void startSkipsLeadingMissingSongs() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0", "song1");
            Files.delete(songsDir.resolve("song0.nbs"));
            fixture.api.reloadSongs();

            PlaylistResult result = fixture.coordinator.start(PID, "p").get();
            assertInstanceOf(PlaylistResult.Started.class, result, "first playable song chosen");
            awaitTrue(() -> activeSongIs(fixture, "song1") != null, "jumps to first playable song");
        }
    }

    @Test
    void entirelyMissingPlaylistFailsGracefully() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0", "song1");
            Files.delete(songsDir.resolve("song0.nbs"));
            Files.delete(songsDir.resolve("song1.nbs"));
            fixture.api.reloadSongs();

            PlaylistResult result = fixture.coordinator.start(PID, "p").get();
            assertInstanceOf(PlaylistResult.EmptyPlaylist.class, result);
            assertInstanceOf(PlaylistResult.NoActive.class, fixture.coordinator.getActive(PID).get());
            awaitTrue(() -> events.stream().anyMatch(e -> e.startsWith("error")), "onError fired");
        }
    }

    @Test
    void foreignSongStartInterruptsActivePlaylist() throws Exception {
        try (Fixture fixture = new Fixture(3)) {
            seedPlaylist(fixture, "p", "song0", "song1");
            fixture.coordinator.start(PID, "p").get();
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "starts on song0");

            fixture.api.play(PID, "song1").get();
            awaitTrue(() -> {
                try {
                    return fixture.coordinator.getActive(PID).get() instanceof PlaylistResult.NoActive;
                } catch (Exception e) {
                    return false;
                }
            }, "foreign song clears the active playlist");
            assertTrue(events.stream().anyMatch(e -> e.startsWith("stopped")), "interruption fires onStopped");
        }
    }

    @Test
    void shuffleKeepsCurrentSongAnchored() throws Exception {
        try (Fixture fixture = new Fixture(3)) {
            seedPlaylist(fixture, "p", "song0", "song1", "song2");
            fixture.coordinator.start(PID, "p").get();
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "starts on song0");

            assertInstanceOf(PlaylistResult.Updated.class,
                    fixture.coordinator.setShuffle("p", true).get());

            PlaylistSnapshot snapshot = activeSnapshot(fixture);
            assertTrue(snapshot.isShuffle());
            assertEquals("song0", snapshot.getCurrentSongId(), "current song stays put");
            assertEquals(0, snapshot.getCurrentIndex());
            assertEquals(List.of("song0", "song1", "song2"),
                    snapshot.getEffectiveOrder().stream().sorted().toList(),
                    "shuffle keeps the same songs");
        }
    }

    @Test
    void pauseAndResumeFlipState() throws Exception {
        try (Fixture fixture = new Fixture(1)) {
            seedPlaylist(fixture, "p", "song0");
            fixture.coordinator.start(PID, "p").get();
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "starts");

            assertInstanceOf(PlaylistResult.Paused.class, fixture.coordinator.pause(PID).get());
            assertEquals(PlaybackState.PAUSED, activeSnapshot(fixture).getState());

            assertInstanceOf(PlaylistResult.Resumed.class, fixture.coordinator.resume(PID).get());
            assertEquals(PlaybackState.PLAYING, activeSnapshot(fixture).getState());

            assertInstanceOf(PlaylistResult.Paused.class, fixture.coordinator.pause(PID).get(),
                    "pausing an active playlist pauses it");
            assertEquals(PlaybackState.PAUSED, activeSnapshot(fixture).getState());
        }
    }

    @Test
    void setRepeatOffRestartsCurrentSongWithoutLoop() throws Exception {
        try (Fixture fixture = new Fixture(1)) {
            seedPlaylist(fixture, "p", "song0");
            fixture.coordinator.setRepeat("p", PlaylistRepeat.ONE).get();
            fixture.coordinator.start(PID, "p").get();
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "starts with ONE");

            assertTrue(fixture.api.getSession(PID).get().getLoopPolicy().enabled());
            fixture.coordinator.setRepeat("p", PlaylistRepeat.NONE).get();

            awaitTrue(() -> {
                Optional<PlaybackSession> session = fixture.api.getSession(PID);
                return session.isPresent() && !session.get().getLoopPolicy().enabled();
            }, "song restarted with loop disabled");
        }
    }

    @Test
    void repeatToggleKeepsActivePlaylistActive() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0", "song1");
            fixture.coordinator.setRepeat("p", PlaylistRepeat.NONE).get();
            fixture.coordinator.start(PID, "p").get();
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "starts on song0");

            fixture.coordinator.setRepeat("p", PlaylistRepeat.ALL).get();

            awaitTrue(() -> activeSongIs(fixture, "song0") != null,
                    "playlist stays active after repeat toggle restarts the song");
            assertEquals(PlaylistRepeat.ALL, activeSnapshot(fixture).getRepeat(),
                    "repeat mode applied to the stored playlist");
            assertTrue(fixture.api.getSession(PID).isPresent(),
                    "engine session replaced by the restart, still present");

            fixture.coordinator.next(PID).get();
            awaitTrue(() -> activeSongIs(fixture, "song1") != null,
                    "playlist still advances after the restart");
        }
    }

    // ------------------------------------------------------------------
    // Playlist start race: an engine play of the same song id must not look
    // like a foreign interruption that clears the just-started playlist.
    // ------------------------------------------------------------------

    @Test
    void startPlaylistWithSameFirstSongAsCurrentKeepsPlaylistActive() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0", "song1");
            fixture.api.play(PID, "song0").get();
            awaitTrue(() -> fixture.api.getSession(PID).isPresent(), "song0 playing directly");

            assertInstanceOf(PlaylistResult.Started.class, fixture.coordinator.start(PID, "p").get());
            awaitTrue(() -> activeSongIs(fixture, "song0") != null,
                    "playlist anchors on the already-playing song without losing tracking");
            assertTrue(events.contains("started:song0"), "onStarted fired for the new playlist: " + events);

            fixture.advance(1.2);
            awaitTrue(() -> activeSongIs(fixture, "song1") != null,
                    "auto-advance still works after starting over the same song");
        }
    }

    @Test
    void startOverActivePlaylistWithSameFirstSongKeepsNewPlaylist() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p1", "song0", "song1");
            seedPlaylist(fixture, "p2", "song0");
            fixture.coordinator.start(PID, "p1").get();
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "p1 starts on song0");

            assertInstanceOf(PlaylistResult.Started.class, fixture.coordinator.start(PID, "p2").get());
            awaitTrue(() -> {
                try {
                    PlaylistResult r = fixture.coordinator.getActive(PID).get();
                    if (!(r instanceof PlaylistResult.Active(var s))) {
                        return false;
                    }
                    return "p2".equals(s.getPlaylistName()) && "song0".equals(s.getCurrentSongId());
                } catch (Exception e) {
                    return false;
                }
            }, "replacing playlist p1 with p2 (same first song) keeps p2 active");
        }
    }

    @Test
    void manualNextOnSingleSongPlaylistKeepsPlaylistActive() throws Exception {
        try (Fixture fixture = new Fixture(1)) {
            seedPlaylist(fixture, "p", "song0");
            fixture.coordinator.start(PID, "p").get();
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "starts on song0");

            assertInstanceOf(PlaylistResult.Advanced.class, fixture.coordinator.next(PID).get());
            awaitTrue(() -> activeSongIs(fixture, "song0") != null,
                    "manual next on a single-song playlist re-plays the song and stays active");
            assertInstanceOf(PlaylistResult.Active.class, fixture.coordinator.getActive(PID).get(),
                    "playlist survives the same-song manual advance");
        }
    }

    @Test
    void foreignPlayOfSameSongAfterCleanStartStillInterruptsPlaylist() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0", "song1");
            fixture.coordinator.start(PID, "p").get();
            awaitTrue(() -> activeSongIs(fixture, "song0") != null, "starts on song0");

            fixture.api.play(PID, "song0").get();
            awaitTrue(() -> {
                try {
                    return fixture.coordinator.getActive(PID).get() instanceof PlaylistResult.NoActive;
                } catch (Exception e) {
                    return false;
                }
            }, "a genuine foreign play of the current song interrupts the playlist");
        }
    }

    // ------------------------------------------------------------------
    // Phase 6: the 5-playlist limit and atomic setSongs
    // ------------------------------------------------------------------

    @Test
    void fifthPlaylistStillCreates() throws Exception {
        try (Fixture fixture = new Fixture(1)) {
            for (int i = 1; i <= 5; i++) {
                assertInstanceOf(PlaylistResult.Created.class, fixture.coordinator.create("p" + i).get(),
                        "playlist " + i + " fits under the cap");
            }
            assertInstanceOf(PlaylistResult.LimitReached.class, fixture.coordinator.create("sixth").get(),
                    "a sixth playlist is rejected");
        }
    }

    @Test
    void sixthCreationRejectedWithLimitReached() throws Exception {
        try (Fixture fixture = new Fixture(1)) {
            for (int i = 1; i <= 5; i++) {
                fixture.coordinator.create("p" + i).get();
            }
            PlaylistResult result = fixture.coordinator.create("overflow").get();
            assertInstanceOf(PlaylistResult.LimitReached.class, result);
            assertEquals(5, ((PlaylistResult.LimitReached) result).max(), "result names the cap");

            PlaylistResult.Listed listed = (PlaylistResult.Listed) fixture.coordinator.list().get();
            assertEquals(5, listed.playlists().size(), "the sixth playlist is never stored");
            assertFalse(listed.playlists().stream().anyMatch(p -> p.name().equals("overflow")));
        }
    }

    @Test
    void limitCountsDeletes() throws Exception {
        try (Fixture fixture = new Fixture(1)) {
            for (int i = 1; i <= 5; i++) {
                fixture.coordinator.create("p" + i).get();
            }
            assertInstanceOf(PlaylistResult.LimitReached.class, fixture.coordinator.create("p6").get());

            fixture.coordinator.delete("p5").get();
            assertInstanceOf(PlaylistResult.Created.class, fixture.coordinator.create("p6").get(),
                    "deleting a playlist frees a slot");
        }
    }

    @Test
    void setSongsReplacesAtomicallyAndPreservesOrder() throws Exception {
        try (Fixture fixture = new Fixture(4)) {
            seedPlaylist(fixture, "p", "song0", "song1", "song2");

            assertInstanceOf(PlaylistResult.Updated.class,
                    fixture.coordinator.setSongs("p", List.of("song3", "song0", "song2")).get());

            PlaylistResult.Shown shown = (PlaylistResult.Shown) fixture.coordinator.show("p").get();
            assertEquals(List.of("song3", "song0", "song2"), shown.snapshot().getEffectiveOrder(),
                    "the new set replaces the old set, order preserved");
            assertEquals(3, shown.snapshot().getEffectiveOrder().size());
        }
    }

    @Test
    void setSongsPersistsAcrossReload() throws Exception {
        try (Fixture fixture = new Fixture(4)) {
            seedPlaylist(fixture, "p", "song0", "song1", "song2");
            fixture.coordinator.setSongs("p", List.of("song2", "song0")).get();
            fixture.store.flush();

            PlaylistStore reloaded = new PlaylistStore(playlistsDir, LOGGER);
            reloaded.loadAll();
            Playlist reloadedPlaylist = reloaded.get("p").orElseThrow();
            assertEquals(List.of("song2", "song0"), reloadedPlaylist.getSongIds(),
                    "one atomic persist, so the reloaded file matches exactly");
        }
    }

    @Test
    void setSongsRejectsUnknownSongWithoutPartialState() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            seedPlaylist(fixture, "p", "song0");

            PlaylistResult result = fixture.coordinator.setSongs("p", List.of("song1", "ghost")).get();
            assertInstanceOf(PlaylistResult.MissingSong.class, result, "a missing song aborts the whole call");

            PlaylistResult.Shown shown = (PlaylistResult.Shown) fixture.coordinator.show("p").get();
            assertEquals(List.of("song0"), shown.snapshot().getEffectiveOrder(),
                    "no partial state: the playlist keeps its old songs");
        }
    }

    @Test
    void setSongsOnMissingPlaylistReturnsNotFound() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            assertInstanceOf(PlaylistResult.NotFound.class,
                    fixture.coordinator.setSongs("missing", List.of("song0")).get());
        }
    }

    @Test
    void setSongsNormalizesAndDeduplicatesNotRequired() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            assertInstanceOf(PlaylistResult.Created.class, fixture.coordinator.create("p").get());
            assertInstanceOf(PlaylistResult.Updated.class,
                    fixture.coordinator.setSongs("p", List.of("SONG0.nbs", "song0", "song0")).get());
            PlaylistResult.Shown shown = (PlaylistResult.Shown) fixture.coordinator.show("p").get();
            assertEquals(List.of("song0", "song0", "song0"), shown.snapshot().getEffectiveOrder(),
                    "ids are normalized and the given order/duplicates are preserved");
        }
    }

    @Test
    void autoPlayNextOffStopsAfterCurrentSong() throws Exception {
        SettingsAPI settingsApi = new SettingsAPI() {
            @Override public PlayerSettings getSettings(UUID id) { return settings(false, false); }
            @Override public PlayerSettings getSnapshot(UUID id) { return getSettings(id); }
            @Override public PlayerSettings next(UUID id, SettingKey k) { return getSettings(id); }
            @Override public PlayerSettings previous(UUID id, SettingKey k) { return getSettings(id); }
        };
        try (FixtureWithSettings f = new FixtureWithSettings(3, settingsApi)) {
            f.seedPlaylist("p", "song0", "song1", "song2");
            f.coordinator.start(PID, "p").get();
            awaitTrue(() -> {
                try {
                    PlaylistResult r = f.coordinator.getActive(PID).get();
                    if (!(r instanceof PlaylistResult.Active(var s))) return false;
                    return "song0".equals(s.getCurrentSongId())
                            && f.api.getSession(PID).isPresent()
                            && f.api.getSession(PID).get().getState() == PlaybackState.PLAYING;
                } catch (Exception e) {
                    return false;
                }
            }, "starts on song0");

            f.advance(1.2);

            PlaylistResult result = f.coordinator.getActive(PID).get(5, TimeUnit.SECONDS);
            assertInstanceOf(PlaylistResult.NoActive.class, result, "playlist stopped when autoPlayNext=OFF");
            assertTrue(f.api.getSession(PID).isEmpty(), "engine session cleared");
        }
    }

    @Test
    void autoPlayNextOnContinuesPlaylist() throws Exception {
        SettingsAPI settingsApi = new SettingsAPI() {
            @Override public PlayerSettings getSettings(UUID id) { return settings(true, false); }
            @Override public PlayerSettings getSnapshot(UUID id) { return getSettings(id); }
            @Override public PlayerSettings next(UUID id, SettingKey k) { return getSettings(id); }
            @Override public PlayerSettings previous(UUID id, SettingKey k) { return getSettings(id); }
        };
        try (FixtureWithSettings f = new FixtureWithSettings(3, settingsApi)) {
            f.seedPlaylist("p", "song0", "song1", "song2");
            f.coordinator.start(PID, "p").get();
            awaitTrue(() -> {
                try {
                    PlaylistResult r = f.coordinator.getActive(PID).get();
                    if (!(r instanceof PlaylistResult.Active(var s))) return false;
                    return "song0".equals(s.getCurrentSongId());
                } catch (Exception e) {
                    return false;
                }
            }, "starts on song0");

            f.advance(1.2);
            awaitTrue(() -> {
                try {
                    PlaylistResult r = f.coordinator.getActive(PID).get();
                    if (!(r instanceof PlaylistResult.Active(var s))) return false;
                    return "song1".equals(s.getCurrentSongId());
                } catch (Exception e) {
                    return false;
                }
            }, "advances to song1 because autoPlayNext=ON");
        }
    }

    @Test
    void playerShuffleEnabledActivatesShuffleAtStart() throws Exception {
        SettingsAPI settingsApi = new SettingsAPI() {
            @Override public PlayerSettings getSettings(UUID id) { return settings(true, true); }
            @Override public PlayerSettings getSnapshot(UUID id) { return getSettings(id); }
            @Override public PlayerSettings next(UUID id, SettingKey k) { return getSettings(id); }
            @Override public PlayerSettings previous(UUID id, SettingKey k) { return getSettings(id); }
        };
        try (FixtureWithSettings f = new FixtureWithSettings(3, settingsApi)) {
            f.seedPlaylist("p", "song0", "song1", "song2");
            f.coordinator.start(PID, "p").get();
            awaitTrue(() -> {
                try {
                    PlaylistResult r = f.coordinator.getActive(PID).get();
                    if (!(r instanceof PlaylistResult.Active(var s))) return false;
                    return s.isShuffle() && s.getEffectiveOrder().size() == 3;
                } catch (Exception e) {
                    return false;
                }
            }, "shuffle active because player setting enabled it");
        }
    }

    @Test
    void deterministicShuffleProducesConsistentOrder() throws Exception {
        long seed = 12345;
        Random randomA = new Random(seed);
        Random randomB = new Random(seed);
        List<String> songIds = List.of("song0", "song1", "song2", "song3", "song4");

        ActivePlaylist playlistA = new ActivePlaylist(PID, "test", songIds,
                PlaylistRepeat.NONE, true, randomA);
        ActivePlaylist playlistB = new ActivePlaylist(PID, "test", songIds,
                PlaylistRepeat.NONE, true, randomB);

        assertEquals(playlistA.snapshot(0).getEffectiveOrder(),
                playlistB.snapshot(0).getEffectiveOrder(),
                "same seed produces same shuffle order");
    }

    @Test
    void personalPlaylistsAreIsolatedPerPlayer() throws Exception {
        try (Fixture fixture = new Fixture(2)) {
            UUID alice = UUID.randomUUID();
            UUID bob = UUID.randomUUID();
            PlaylistAPI aliceApi = fixture.coordinator.forPlayer(alice);
            PlaylistAPI bobApi = fixture.coordinator.forPlayer(bob);

            assertInstanceOf(PlaylistResult.Created.class,
                    aliceApi.create("Mix").get(5, TimeUnit.SECONDS));
            assertInstanceOf(PlaylistResult.Created.class,
                    bobApi.create("Mix").get(5, TimeUnit.SECONDS),
                    "the same name is allowed for a different owner");

            PlaylistResult.Listed aliceList = assertInstanceOf(PlaylistResult.Listed.class,
                    aliceApi.list().get(5, TimeUnit.SECONDS));
            PlaylistResult.Listed bobList = assertInstanceOf(PlaylistResult.Listed.class,
                    bobApi.list().get(5, TimeUnit.SECONDS));
            assertEquals(1, aliceList.playlists().size());
            assertEquals(1, bobList.playlists().size());

            assertInstanceOf(PlaylistResult.Deleted.class,
                    aliceApi.delete("Mix").get(5, TimeUnit.SECONDS));
            assertInstanceOf(PlaylistResult.Shown.class, bobApi.show("Mix").get(5, TimeUnit.SECONDS),
                    "deleting one player's playlist must not touch another player's");
        }
    }

    @Test
    void startAtBeginsFromTheRequestedSong() throws Exception {
        try (Fixture fixture = new Fixture(3)) {
            seedPlaylist(fixture, "p", "song0", "song1", "song2");
            PlaylistResult result = fixture.coordinator.startAt(PID, "p", 3).get(5, TimeUnit.SECONDS);
            assertInstanceOf(PlaylistResult.Started.class, result);
            awaitTrue(() -> activeSongIs(fixture, "song2") != null, "starts at song2");
        }
    }

    private final class FixtureWithSettings implements AutoCloseable {

        final TestSongs.FakePlatform platform = new TestSongs.FakePlatform();
        final TestSongs.CountingNotePlayer player = new TestSongs.CountingNotePlayer();
        final PlaybackDispatcher dispatcher;
        final TofeMusicApi api;
        final PlaylistStore store;
        final PlaylistCoordinator coordinator;

        FixtureWithSettings(int songCount, SettingsAPI settingsApi) throws IOException {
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
            api = new TofeMusicApi(dispatcher, library, new com.tofemusic.engine.SessionRepeat(), settingsApi);
            store = new PlaylistStore(playlistsDir, LOGGER);
            store.loadAll();
            coordinator = new PlaylistCoordinator(api, store, LOGGER, settingsApi);
            api.addListener(coordinator);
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

        @Override
        public void close() {
            coordinator.shutdown();
            api.shutdown();
        }
    }

    private static PlayerSettings settings(boolean autoPlayNext, boolean shuffle) {
        return new PlayerSettings(100, 1.0, com.tofemusic.model.RepeatMode.NONE, shuffle, true,
                com.tofemusic.settings.OverlayStyle.ACTIONBAR, false, autoPlayNext, 24);
    }
}
