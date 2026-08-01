package com.tofemusic.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RepeatModeTest {

    @Test
    void cyclesNoneToOneToAllBackToNone() {
        assertEquals(RepeatMode.ONE, RepeatMode.NONE.next());
        assertEquals(RepeatMode.ALL, RepeatMode.ONE.next());
        assertEquals(RepeatMode.NONE, RepeatMode.ALL.next());
    }

    @Test
    void cycleIsIdempotentOverFullLoop() {
        RepeatMode start = RepeatMode.NONE;
        RepeatMode end = start.next().next().next();
        assertEquals(start, end);
    }

    @Test
    void parsesByEnumName() {
        assertEquals(RepeatMode.NONE, RepeatMode.valueOf("NONE"));
        assertEquals(RepeatMode.ONE, RepeatMode.valueOf("ONE"));
        assertEquals(RepeatMode.ALL, RepeatMode.valueOf("ALL"));
    }

    @Test
    void rejectsUnknownNames() {
        assertThrows(IllegalArgumentException.class, () -> RepeatMode.valueOf("OFF"));
    }
}
