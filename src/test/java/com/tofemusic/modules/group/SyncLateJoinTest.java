package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * R-09: a late joiner is placed at the song's real position. The shared clock
 * starts when the first engine start succeeds (not when it was requested),
 * and the position uses the song's real tempo once it is loaded.
 */
class SyncLateJoinTest {

    private static final Logger LOGGER = Logger.getLogger("sync-late-join-test");
    private static final long SECOND = 1_000_000_000L;

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final AtomicLong clock = new AtomicLong(0);
    private final SyncRegionSession session = new SyncRegionSession("arena", RepeatMode.ALL,
            engine, LOGGER, clock::get);
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final List<String> songs = List.of("song-a", "song-b");

    @Test
    void aLateJoinerOnAnUncachedSongLandsOnTheRealTick() {
        // song-a runs at 20 ticks per second but has never been parsed yet.
        engine.uncached.add("song-a");
        engine.deferStarts();
        session.enter(alice, songs);

        clock.addAndGet(2 * SECOND); // loading takes two seconds
        engine.releaseStarts();
        clock.addAndGet(3 * SECOND); // then the song plays for three seconds

        session.enter(bob, songs);

        assertEquals(60.0, engine.lastTickFor(bob), 1e-6,
                "3 s of playback at 20 tps: the load time and a guessed tempo must not count");
    }

    @Test
    void aJoinerBeforeTheFirstStartLandedStartsFromTheBeginning() {
        engine.deferStarts();
        session.enter(alice, songs);
        clock.addAndGet(2 * SECOND);

        session.enter(bob, songs);
        engine.releaseStarts();

        assertEquals(0.0, engine.lastTickFor(bob), 1e-6,
                "nothing has played yet, so the joiner starts with everybody else");
    }

    @Test
    void aCachedSongKeepsTheExistingTiming() {
        session.enter(alice, songs);
        clock.addAndGet(SECOND);

        session.enter(bob, songs);

        assertEquals(20.0, engine.lastTickFor(bob), 1e-6);
    }
}
