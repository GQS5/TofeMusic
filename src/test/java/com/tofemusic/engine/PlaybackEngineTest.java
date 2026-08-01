package com.tofemusic.engine;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Song;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaybackEngineTest {

    private static final UUID PID = UUID.randomUUID();

    private final TestSongs.CountingNotePlayer player = new TestSongs.CountingNotePlayer();

    private PlaybackEngine newEngine() {
        PlaybackEngine engine = new PlaybackEngine(player);
        engine.start();
        return engine;
    }

    @Test
    void playsNotesAtTempoAndFinishes() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("timing", 10, 10.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(0.25);
        assertEquals(3, player.count.getOrDefault(PID, 0), "2.5 ticks in -> notes 0..2");
        engine.advanceAll(0.25);
        assertEquals(6, player.count.getOrDefault(PID, 0), "5 ticks in -> notes 0..5");

        Optional<PlaybackSession> finished = engine.getSession(PID);
        assertTrue(finished.isPresent());
        assertEquals(PlaybackState.PLAYING, finished.get().getState());

        engine.advanceAll(0.6);
        assertEquals(10, player.count.getOrDefault(PID, 0), "all 10 notes played");
        assertTrue(engine.getSession(PID).isEmpty(), "finished session is removed");
        assertEquals(0, engine.activeSessionCount());
    }

    @Test
    void pauseStopsAdvancementAndResumeContinues() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("pause", 10, 10.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(0.25);
        assertEquals(3, player.count.getOrDefault(PID, 0));

        Optional<PlaybackSession> paused = engine.pause(PID);
        assertTrue(paused.isPresent());
        assertEquals(PlaybackState.PAUSED, paused.get().getState());

        engine.advanceAll(1.0);
        assertEquals(3, player.count.getOrDefault(PID, 0), "paused session must not advance");

        engine.resume(PID);
        engine.advanceAll(0.1);
        assertEquals(4, player.count.getOrDefault(PID, 0), "resumed -> one more tick");

        engine.stop(PID);
        assertTrue(engine.getSession(PID).isEmpty());
        assertEquals(0, engine.activeSessionCount());
    }

    @Test
    void loopWrapsWholeSongInfinitely() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("loop", 10, 10.0);
        engine.play(PID, song, LoopPolicy.fromFlag(true));

        engine.advanceAll(1.1);
        assertEquals(12, player.count.getOrDefault(PID, 0), "full pass (10) + wrap remainder (2)");
        assertTrue(engine.metrics().loopsFired() >= 1);
        assertTrue(engine.getSession(PID).isPresent(), "looping session stays alive");
    }

    @Test
    void loopHonoursLoopStartTickWithoutReplayingIntro() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("loop-start", 10, 10.0);
        engine.play(PID, song, new LoopPolicy(true, 5, 0));

        engine.advanceAll(0.7);
        assertEquals(8, player.count.getOrDefault(PID, 0), "notes 0..7 on first pass");
        engine.advanceAll(0.6);
        assertEquals(14, player.count.getOrDefault(PID, 0),
                "wrap back to tick 5 replays 5..8, intro notes 0..4 not replayed");
        assertEquals(1, engine.metrics().loopsFired());
    }

    @Test
    void loopHonoursMaxLoopCountThenFinishes() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("loop-count", 10, 10.0);
        engine.play(PID, song, new LoopPolicy(true, 0, 2));

        engine.advanceAll(4.0);
        assertEquals(30, player.count.getOrDefault(PID, 0), "initial pass + 2 loops");
        assertEquals(2, engine.metrics().loopsFired());
        assertTrue(engine.getSession(PID).isEmpty(), "session finished after max loop count");
        assertEquals(0, engine.activeSessionCount());
    }

    @Test
    void catchUpIsCappedToPreventBursts() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("catchup", 100, 20.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(5.0);
        int afterStall = player.count.getOrDefault(PID, 0);
        assertTrue(afterStall > 0, "some notes still play after a stall");
        assertTrue(afterStall <= PlaybackEngine.MAX_CATCHUP_TICKS + 1,
                "no uncontrolled burst after a 5s stall: " + afterStall);

        engine.advanceAll(2.0);
        engine.advanceAll(2.0);
        assertEquals(100, player.count.getOrDefault(PID, 0), "all notes eventually play");
        assertTrue(engine.getSession(PID).isEmpty());
    }

    @Test
    void stoppedSessionIsRemovedAndDoesNotLeak() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("stop", 10, 10.0);
        engine.play(PID, song, LoopPolicy.fromFlag(true));

        engine.advanceAll(0.2);
        Optional<PlaybackSession> stopped = engine.stop(PID);
        assertTrue(stopped.isPresent());
        assertTrue(engine.getSession(PID).isEmpty(), "stopped session no longer in map");
        assertEquals(0, engine.activeSessionCount());

        engine.advanceAll(1.0);
        assertEquals(0, engine.activeSessionCount(), "no resurrected/looping ghost session");
    }

    @Test
    void pausedLoopingSessionDoesNotConsumeCpu() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("paused-loop", 10, 10.0);
        engine.play(PID, song, LoopPolicy.fromFlag(true));
        engine.pause(PID);

        long ticks = 1000;
        for (int i = 0; i < ticks; i++) {
            engine.advanceAll(1.0);
        }
        assertEquals(0, player.count.getOrDefault(PID, 0), "paused session plays nothing");
        assertEquals(1, engine.activeSessionCount(), "paused session retained but inert");
    }

    @Test
    void snapshotIsImmutable() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("snapshot", 10, 10.0);
        PlaybackSession before = engine.play(PID, song, LoopPolicy.disabled()).orElseThrow();

        engine.advanceAll(0.3);
        PlaybackSession after = engine.getSession(PID).orElseThrow();

        assertTrue(after.getPositionTicks() > before.getPositionTicks(), "new snapshot sees advancement");
        assertEquals(0.0, before.getPositionTicks(), "old snapshot was not mutated");
        assertEquals(PlaybackState.PLAYING, before.getState());
        assertTrue(after.getNotesPlayed() > before.getNotesPlayed());
    }

    @Test
    void listenersFireOnPlaybackOwnerThread() throws Exception {
        TestSongs.FakePlatform platform = new TestSongs.FakePlatform();
        PlaybackEngine engine = new PlaybackEngine(player);
        PlaybackDispatcher dispatcher = new PlaybackDispatcher(engine, platform, 1);
        dispatcher.start();

        AtomicReference<String> ownerThread = new AtomicReference<>();
        AtomicInteger started = new AtomicInteger();
        dispatcher.addListener(new PlaybackListener() {
            @Override
            public void onStart(PlaybackSession session) {
                ownerThread.set(Thread.currentThread().getName());
                started.incrementAndGet();
            }
        });

        Song song = TestSongs.syntheticSong("owner", 10, 10.0);
        assertTrue(dispatcher.play(PID, song, LoopPolicy.disabled()).isPresent());
        assertEquals("TofeMusic-Playback", ownerThread.get());
        assertEquals(1, started.get());

        platform.repeating.run();
        Optional<PlaybackSession> session = dispatcher.getSession(PID);
        assertTrue(session.isPresent());
        assertTrue(session.get().getNotesPlayed() > 0, "tick processed before blocking read returns");

        dispatcher.shutdown();
    }
}
