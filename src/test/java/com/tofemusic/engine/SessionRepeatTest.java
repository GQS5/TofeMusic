package com.tofemusic.engine;

import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SessionRepeatTest {

    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();

    @Test
    void defaultsToNoneForUnknownPlayer() {
        SessionRepeat repeat = new SessionRepeat();
        assertEquals(RepeatMode.NONE, repeat.get(UUID.randomUUID()));
    }

    @Test
    void getReturnsStoredMode() {
        SessionRepeat repeat = new SessionRepeat();
        repeat.set(A, RepeatMode.ALL);
        assertEquals(RepeatMode.ALL, repeat.get(A));
    }

    @Test
    void setNullAndUnknownPlayersResolveToNone() {
        SessionRepeat repeat = new SessionRepeat();
        repeat.set(A, null);
        assertEquals(RepeatMode.NONE, repeat.get(A));
        repeat.set(null, RepeatMode.ONE);
        assertEquals(RepeatMode.NONE, repeat.get(null));
    }

    @Test
    void cycleAdvancesNoneToOneToAllToNone() {
        SessionRepeat repeat = new SessionRepeat();
        assertEquals(RepeatMode.ONE, repeat.cycle(A));
        assertEquals(RepeatMode.ALL, repeat.cycle(A));
        assertEquals(RepeatMode.NONE, repeat.cycle(A));
        assertEquals(RepeatMode.NONE, repeat.get(A));
    }

    @Test
    void playersAreIndependent() {
        SessionRepeat repeat = new SessionRepeat();
        repeat.set(A, RepeatMode.ONE);
        repeat.set(B, RepeatMode.ALL);
        assertEquals(RepeatMode.ONE, repeat.get(A));
        assertEquals(RepeatMode.ALL, repeat.get(B));
        repeat.cycle(A);
        assertEquals(RepeatMode.ALL, repeat.get(A));
        assertEquals(RepeatMode.ALL, repeat.get(B));
    }

    @Test
    void sizeCountsOnlyNonNonePlayers() {
        SessionRepeat repeat = new SessionRepeat();
        assertEquals(0, repeat.size());
        repeat.set(A, RepeatMode.ONE);
        repeat.set(B, RepeatMode.NONE);
        assertEquals(1, repeat.size());
        repeat.set(A, RepeatMode.NONE);
        assertEquals(0, repeat.size());
    }
}
