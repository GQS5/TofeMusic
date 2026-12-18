package com.tofemusic.engine;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.Note;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Song;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.util.List;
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
    void aStallDrainsTheBacklogInOrderInsteadOfBursting() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("stall", 100, 20.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(5.0);
        int afterStall = player.count.getOrDefault(PID, 0);
        assertTrue(afterStall > 0, "some notes play after a stall");
        assertTrue(afterStall <= PlaybackEngine.MAX_NOTES_PER_TICK,
                "no uncontrolled burst after a 5s stall: " + afterStall);
        assertTrue(engine.pendingNoteCount() > 0, "the rest waits in the backlog");

        for (int i = 0; i < 20; i++) {
            engine.advanceAll(0);
        }
        assertEquals(100, player.count.getOrDefault(PID, 0), "every note is eventually sent");
        assertEquals(0, engine.pendingNoteCount(), "the backlog is empty afterwards");
        assertTrue(engine.getSession(PID).isEmpty());
    }

    @Test
    void denseStallKeepsEveryNoteInPlaybackOrder() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("dense", 100, 20.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(5.0);
        for (int i = 0; i < 20; i++) {
            engine.advanceAll(0);
        }

        assertEquals(100, player.allNotes.size(), "no note is lost");
        for (int i = 1; i < player.allNotes.size(); i++) {
            assertTrue(player.allNotes.get(i).tick() >= player.allNotes.get(i - 1).tick(),
                    "notes stay in musical order at index " + i);
        }
    }

    @Test
    void multipleSessionsDrainTheirOwnBacklogs() {
        PlaybackEngine engine = newEngine();
        UUID other = UUID.randomUUID();
        engine.play(PID, TestSongs.syntheticSong("first", 100, 20.0), LoopPolicy.disabled());
        engine.play(other, TestSongs.syntheticSong("second", 100, 20.0), LoopPolicy.disabled());

        engine.advanceAll(5.0);
        for (int i = 0; i < 20; i++) {
            engine.advanceAll(0);
        }

        assertEquals(100, player.count.getOrDefault(PID, 0));
        assertEquals(100, player.count.getOrDefault(other, 0));
    }

    @Test
    void stoppingASessionDropsItsBacklog() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("stop-backlog", 100, 20.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(5.0);
        int beforeStop = player.count.getOrDefault(PID, 0);
        assertTrue(engine.pendingNoteCount() > 0);

        engine.stop(PID);
        for (int i = 0; i < 20; i++) {
            engine.advanceAll(0);
        }

        assertEquals(beforeStop, player.count.getOrDefault(PID, 0),
                "a stopped session never plays late notes");
        assertEquals(0, engine.pendingNoteCount());
    }

    @Test
    void jitteryTickDeltasNeitherLoseNorDuplicateNotes() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("jitter", 100, 20.0);
        engine.play(PID, song, LoopPolicy.disabled());

        double[] deltas = {0.021, 0.079, 0.5, 0.003, 0.397, 1.0, 0.5, 2.5};
        for (double delta : deltas) {
            engine.advanceAll(delta);
        }
        for (int i = 0; i < 20; i++) {
            engine.advanceAll(0);
        }

        assertEquals(100, player.allNotes.size(), "each note plays exactly once");
        java.util.Set<Integer> ticks = new java.util.HashSet<>();
        for (Note note : player.allNotes) {
            assertTrue(ticks.add(note.tick()), "duplicate note at tick " + note.tick());
        }
        assertEquals(100, ticks.size());
    }

    @Test
    void backlogIsBoundedAndDropsAreCounted() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("huge-stall", 5000, 20.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(250.0);

        assertTrue(engine.pendingNoteCount() <= PlaybackEngine.MAX_PENDING_NOTES,
                "memory stays bounded: " + engine.pendingNoteCount());
        assertTrue(engine.droppedNotes() > 0, "overflow is counted, never silent");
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

    // --- Speed integration tests (Phase 12) ---

    @Test
    void speedDoubleAdvancesFasterWithSettingsAPI() {
        double speedValue = 2.0;
        SettingsAPI settingsApi = fixedSpeed(PID, speedValue);
        PlaybackEngine engine = new PlaybackEngine(player, settingsApi);
        engine.start();
        Song song = TestSongs.syntheticSong("speed2x", 10, 10.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(0.25);
        assertEquals(6, player.count.getOrDefault(PID, 0),
                "2.5 ticks × 2.0 speed = 5 ticks, notes 0..5 = 6 notes");
    }

    @Test
    void speedHalfAdvancesSlowerWithSettingsAPI() {
        double speedValue = 0.5;
        SettingsAPI settingsApi = fixedSpeed(PID, speedValue);
        PlaybackEngine engine = new PlaybackEngine(player, settingsApi);
        engine.start();
        Song song = TestSongs.syntheticSong("speed0.5x", 10, 10.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(0.5);
        assertEquals(3, player.count.getOrDefault(PID, 0),
                "5 ticks × 0.5 speed = 2.5 ticks, notes 0..2 = 3 notes");
    }

    @Test
    void speedOneXAdvancesNormallyWithSettingsAPI() {
        SettingsAPI settingsApi = fixedSpeed(PID, 1.0);
        PlaybackEngine engine = new PlaybackEngine(player, settingsApi);
        engine.start();
        Song song = TestSongs.syntheticSong("speed1x", 10, 10.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(0.25);
        assertEquals(3, player.count.getOrDefault(PID, 0), "2.5 ticks = notes 0..2 = 3 notes");
    }

    @Test
    void speedChangeDuringPlaybackTakesEffectImmediately() {
        SettingsAPI settingsApi = fixedSpeed(PID, 2.0);
        PlaybackEngine engine = new PlaybackEngine(player, settingsApi);
        engine.start();
        Song song = TestSongs.syntheticSong("speed-change", 20, 10.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(0.25);
        int after2x = player.count.getOrDefault(PID, 0);
        assertEquals(6, after2x, "at 2× speed, 0.25s → 5 ticks");

        ((TestSpeedApi) settingsApi).setSpeed(0.5);

        engine.advanceAll(0.5);
        int afterHalf = player.count.getOrDefault(PID, 0);
        assertEquals(8, afterHalf, "at 0.5× speed, +0.5s → +2.5 ticks, collects notes 6-7 = 8 total");
    }

    @Test
    void pauseResumePreservesSpeedSetting() {
        SettingsAPI settingsApi = fixedSpeed(PID, 2.0);
        PlaybackEngine engine = new PlaybackEngine(player, settingsApi);
        engine.start();
        Song song = TestSongs.syntheticSong("pause-speed", 20, 10.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(0.25);
        int notesBefore = player.count.getOrDefault(PID, 0);
        assertEquals(6, notesBefore);

        engine.pause(PID);
        engine.advanceAll(1.0);
        assertEquals(notesBefore, player.count.getOrDefault(PID, 0), "paused");
        engine.resume(PID);

        engine.advanceAll(0.25);
        assertEquals(11, player.count.getOrDefault(PID, 0), "resumed at 2×, +5 ticks → notes 6-10");
    }

    @Test
    void playlistTransitionKeepsSpeedSetting() {
        SettingsAPI settingsApi = fixedSpeed(PID, 2.0);
        PlaybackEngine engine = new PlaybackEngine(player, settingsApi);
        engine.start();
        Song song1 = TestSongs.syntheticSong("s1", 10, 10.0);
        Song song2 = TestSongs.syntheticSong("s2", 10, 10.0);
        engine.play(PID, song1, LoopPolicy.disabled());

        engine.advanceAll(1.0);
        assertTrue(engine.getSession(PID).isEmpty(), "song1 finished");

        player.count.clear();
        engine.play(PID, song2, LoopPolicy.disabled());
        engine.advanceAll(0.25);
        assertEquals(6, player.count.getOrDefault(PID, 0), "song2 plays at same 2× speed");
    }

    @Test
    void notesNeverPlayBeforeTheirTick() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("early", 100, 10.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(1.0); // position 10

        assertFalse(player.allNotes.isEmpty());
        for (Note note : player.allNotes) {
            assertTrue(note.tick() <= 10.0, "note " + note.tick() + " played before its tick");
        }
    }

    @Test
    void playAtSkipsEarlierNotesAndStartsAtThePosition() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("seek", 100, 10.0);
        engine.playAt(PID, song, LoopPolicy.disabled(), 40.0);

        PlaybackSession session = engine.getSession(PID).orElseThrow();
        assertEquals(40.0, session.getPositionTicks(), 1e-9, "the session starts at the seek point");

        engine.advanceAll(1.0);

        assertFalse(player.allNotes.isEmpty(), "later notes play");
        for (Note note : player.allNotes) {
            assertTrue(note.tick() > 40, "note " + note.tick() + " from before the seek point replayed");
        }
    }

    @Test
    void playAtClampsToTheSongLength() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("seek-clamp", 100, 10.0);
        engine.playAt(PID, song, LoopPolicy.disabled(), 10_000);
        assertEquals(99.0, engine.getSession(PID).orElseThrow().getPositionTicks(), 1e-9);
    }

    @Test
    void aStallDoesNotSlowTheSongClock() {
        PlaybackEngine engine = newEngine();
        Song song = TestSongs.syntheticSong("clock", 1000, 20.0);
        engine.play(PID, song, LoopPolicy.disabled());

        engine.advanceAll(5.0);

        assertEquals(100.0, engine.getSession(PID).orElseThrow().getPositionTicks(), 1e-9,
                "the song clock stays on wall time");
        assertTrue(engine.pendingNoteCount() > 0, "the backlog is late, not the clock");
    }

    @Test
    void stoppingASessionCancelsPendingSoundTasks() {
        PlaybackEngine engine = newEngine();
        engine.play(PID, TestSongs.syntheticSong("cancel", 100, 20.0), LoopPolicy.disabled());
        engine.advanceAll(5.0);

        engine.stop(PID);

        assertTrue(player.cancelled.contains(PID),
                "the note player is told to drop queued sound batches");
    }

    @Test
    void sustainedLoadAtTheDrainCeilingStaysBounded() {
        PlaybackEngine engine = newEngine();
        // 50 notes per engine tick is below the 64-note hard drain ceiling.
        Song dense = denseSong("below-ceiling", 200, 50);
        engine.play(PID, dense, LoopPolicy.disabled());

        for (int i = 0; i < 100; i++) {
            engine.advanceAll(0.05);
        }

        assertTrue(engine.pendingNoteCount() <= PlaybackEngine.MAX_PENDING_NOTES,
                "backlog stays bounded: " + engine.pendingNoteCount());
        assertEquals(0, engine.droppedNotes(), "below the ceiling nothing is dropped");
    }

    @Test
    void productionAboveTheDrainCeilingGrowsThenDrops() {
        PlaybackEngine engine = newEngine();
        // 100 notes per engine tick exceeds the hard 64-note drain ceiling, so
        // the backlog must grow by roughly 36 notes per tick until the cap.
        Song dense = denseSong("above-ceiling", 400, 100);
        engine.play(PID, dense, LoopPolicy.disabled());

        for (int i = 0; i < 20; i++) {
            engine.advanceAll(0.05);
        }
        int early = engine.pendingNoteCount();
        for (int i = 0; i < 60; i++) {
            engine.advanceAll(0.05);
        }
        int later = engine.pendingNoteCount();

        assertTrue(later > early, "the backlog grows while production exceeds the ceiling: "
                + early + " -> " + later);
        assertTrue(engine.droppedNotes() == 0, "still below the cap after 80 ticks");

        for (int i = 0; i < 200; i++) {
            engine.advanceAll(0.05);
        }
        assertTrue(engine.pendingNoteCount() <= PlaybackEngine.MAX_PENDING_NOTES);
        assertTrue(engine.droppedNotes() > 0, "the 4096 cap is reached and drops are counted");
    }

    @Test
    void backlogAgeUsesTheMonotonicClock() throws Exception {
        PlaybackEngine engine = newEngine();
        com.tofemusic.engine.debug.PlaybackProfiler profiler =
                com.tofemusic.engine.debug.PlaybackProfiler.enabled(
                        java.util.logging.Logger.getLogger("backlog-age-test"));
        engine.setProfiler(profiler);
        engine.play(PID, TestSongs.syntheticSong("age", 1000, 20.0), LoopPolicy.disabled());

        engine.advanceAll(5.0);
        assertTrue(engine.pendingNoteCount() > 0);
        Thread.sleep(10);
        engine.advanceAll(0);

        assertTrue(profiler.snapshot().maxBacklogAgeMs() >= 1,
                "the oldest queued note's age is measured, was "
                        + profiler.snapshot().maxBacklogAgeMs() + "ms");
    }

    /** A song with {@code notesPerTick} notes on every tick, for sustained-pressure tests. */
    private static Song denseSong(String id, int lengthTicks, int notesPerTick) {
        List<Note> notes = new java.util.ArrayList<>();
        for (int tick = 0; tick < lengthTicks; tick++) {
            for (int n = 0; n < notesPerTick; n++) {
                notes.add(new Note(0, 45, 0, 1.0f, 0.0f, tick));
            }
        }
        com.tofemusic.model.Layer layer = new com.tofemusic.model.Layer("dense", 1.0f, 0.0f, notes);
        com.tofemusic.model.SongMetadata meta = new com.tofemusic.model.SongMetadata(
                "dense", "smoke", "", "", 20.0, 4, false, 0, 0, 5);
        return new Song(id, meta, com.tofemusic.model.TempoMap.constant(20.0), lengthTicks,
                List.of(layer), List.of());
    }

    // --- Helpers ---

    private static SettingsAPI fixedSpeed(UUID playerId, double speed) {
        return new TestSpeedApi(playerId, speed);
    }

    private static class TestSpeedApi implements SettingsAPI {
        private final UUID playerId;
        private volatile double speed;

        TestSpeedApi(UUID playerId, double speed) {
            this.playerId = playerId;
            this.speed = speed;
        }

        void setSpeed(double speed) {
            this.speed = speed;
        }

        @Override
        public PlayerSettings getSettings(UUID playerId) {
            if (this.playerId.equals(playerId)) {
                return new PlayerSettings(100, speed, null, false, true, null, false, false, 24);
            }
            return PlayerSettings.defaults();
        }

        @Override
        public PlayerSettings getSnapshot(UUID playerId) {
            return getSettings(playerId);
        }

        @Override
        public PlayerSettings next(UUID playerId, SettingKey key) {
            return getSettings(playerId).next(key);
        }

        @Override
        public PlayerSettings previous(UUID playerId, SettingKey key) {
            return getSettings(playerId).previous(key);
        }

        @Override
        public PlayerSettings update(UUID playerId, java.util.function.UnaryOperator<PlayerSettings> change) {
            if (this.playerId.equals(playerId)) {
                speed = change.apply(getSettings(playerId)).playbackSpeed();
            }
            return getSettings(playerId);
        }
    }
}
