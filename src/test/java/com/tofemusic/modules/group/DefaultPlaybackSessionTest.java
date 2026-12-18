package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The sequential default playlist: repeat modes, missing tracks, ownership. */
class DefaultPlaybackSessionTest {

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final UUID player = UUID.randomUUID();
    private final List<String> problems = new ArrayList<>();
    private final List<DefaultPlaybackSession> ended = new ArrayList<>();

    private DefaultPlaybackSession session(RepeatMode repeat, String... songs) {
        return new DefaultPlaybackSession(player, "calm", List.of(songs), repeat, engine, null,
                problems::add, ended::add);
    }

    private void finishCurrent(DefaultPlaybackSession session) {
        UUID engineSession = engine.sessions.get(player).getId();
        engine.finish(player);
        session.handleFinish(engineSession);
    }

    private String playingSong() {
        return engine.sessions.get(player).getSong().id();
    }

    @Test
    void startsTheFirstSong() {
        DefaultPlaybackSession session = session(RepeatMode.ALL, "song-a", "song-b");

        session.start();

        assertTrue(session.isActive());
        assertEquals("song-a", playingSong());
        assertEquals("song-a", session.songId());
    }

    @Test
    void advancesSequentially() {
        DefaultPlaybackSession session = session(RepeatMode.ALL, "song-a", "song-b", "song-c");
        session.start();

        finishCurrent(session);
        assertEquals("song-b", playingSong());
        finishCurrent(session);
        assertEquals("song-c", playingSong());
    }

    @Test
    void repeatOneReplaysTheSameSong() {
        DefaultPlaybackSession session = session(RepeatMode.ONE, "song-a", "song-b");
        session.start();

        finishCurrent(session);

        assertEquals("song-a", playingSong());
    }

    @Test
    void repeatAllWrapsAround() {
        DefaultPlaybackSession session = session(RepeatMode.ALL, "song-a", "song-b");
        session.start();

        finishCurrent(session);
        finishCurrent(session);

        assertEquals("song-a", playingSong(), "the playlist wrapped");
        assertTrue(ended.isEmpty());
    }

    @Test
    void repeatOffEndsAfterTheLastSong() {
        DefaultPlaybackSession session = session(RepeatMode.NONE, "song-a", "song-b");
        session.start();

        finishCurrent(session);
        assertEquals("song-b", playingSong());
        finishCurrent(session);

        assertFalse(session.isActive());
        assertEquals(List.of(session), ended, "the source reported its end");
    }

    @Test
    void aMissingTrackIsReportedAndSkipped() {
        engine.unknown.add("gone");
        DefaultPlaybackSession session = session(RepeatMode.ALL, "gone", "song-a");

        session.start();

        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.get(0).contains("gone"));
        assertEquals("song-a", playingSong());
    }

    @Test
    void everyTrackFailingEndsInsteadOfLoopingForever() {
        engine.unknown.add("gone-1");
        engine.unknown.add("gone-2");
        DefaultPlaybackSession session = session(RepeatMode.ALL, "gone-1", "gone-2");

        session.start();

        assertEquals(2, problems.size(), problems.toString());
        assertFalse(session.isActive());
        assertEquals(1, ended.size());
    }

    @Test
    void aForeignFinishCallbackIsIgnored() {
        DefaultPlaybackSession session = session(RepeatMode.ALL, "song-a", "song-b");
        session.start();

        session.handleFinish(UUID.randomUUID());

        assertEquals("song-a", playingSong());
    }

    @Test
    void anExternalEngineStopEndsTheSource() {
        DefaultPlaybackSession session = session(RepeatMode.ALL, "song-a");
        session.start();
        UUID engineSession = engine.sessions.get(player).getId();

        session.handleEngineStop(engineSession);

        assertFalse(session.isActive());
        assertEquals(List.of(session), ended);
    }

    @Test
    void stopCancelsTheEngineSession() {
        DefaultPlaybackSession session = session(RepeatMode.ALL, "song-a");
        session.start();

        session.stop().join();

        assertFalse(session.isActive());
        assertTrue(engine.stopped.contains(player));
    }

    @Test
    void changingRepeatAppliesToTheLiveSession() {
        DefaultPlaybackSession session = session(RepeatMode.ALL, "song-a", "song-b");
        session.start();

        session.setRepeat(RepeatMode.ONE);
        finishCurrent(session);

        assertEquals("song-a", playingSong());
    }
}
