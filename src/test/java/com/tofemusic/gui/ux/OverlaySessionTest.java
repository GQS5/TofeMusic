package com.tofemusic.gui.ux;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OverlaySessionTest {

    private static final long DURATION = 1000;
    private static final long FADE_IN = 200;
    private static final long FADE_OUT = 250;

    private static OverlaySession session() {
        return new OverlaySession(DURATION, FADE_IN, FADE_OUT);
    }

    @Test
    void idleSessionIsInactiveWithZeroAlpha() {
        OverlaySession session = session();
        assertFalse(session.isActive());
        assertEquals(0.0, session.alphaAt(0));
        assertFalse(session.isExpired(0));
    }

    @Test
    void showActivatesWithSongName() {
        OverlaySession session = session();
        session.show("bad apple", 100);
        assertTrue(session.isActive());
        assertEquals("bad apple", session.songName());
        assertEquals(100, session.startedAtMillis());
    }

    @Test
    void fadeInRampsFromZeroToOne() {
        OverlaySession session = session();
        session.show("x", 0);
        assertEquals(0.0, session.alphaAt(0), "instant of show is invisible");
        assertEquals(0.25, session.alphaAt(50), 0.001);
        assertEquals(0.5, session.alphaAt(100), 0.001);
        assertEquals(1.0, session.alphaAt(200), "fade-in completes at fadeInMillis");
    }

    @Test
    void holdsAtFullAlphaBetweenFades() {
        OverlaySession session = session();
        session.show("x", 0);
        assertEquals(1.0, session.alphaAt(500), 0.001);
        assertEquals(1.0, session.alphaAt(700), 0.001);
    }

    @Test
    void fadeOutRampsBackToZero() {
        OverlaySession session = session();
        session.show("x", 0);
        long fadeOutStart = DURATION - FADE_OUT; // 750
        assertEquals(1.0, session.alphaAt(fadeOutStart), 0.001);
        assertEquals(0.5, session.alphaAt(fadeOutStart + 125), 0.001);
        assertEquals(0.1, session.alphaAt(975), 0.001);
        assertEquals(0.004, session.alphaAt(999), 0.001);
    }

    @Test
    void expiresExactlyAtDuration() {
        OverlaySession session = session();
        session.show("x", 1000);
        assertFalse(session.isExpired(1999));
        assertTrue(session.isExpired(2000), "session expires at show + duration");
        assertEquals(0.0, session.alphaAt(2000));
    }

    @Test
    void expiredSessionStopsBeingActiveOnQuery() {
        OverlaySession session = session();
        session.show("x", 0);
        assertTrue(session.isActive());
        session.hide();
        assertFalse(session.isActive());
        assertEquals(0.0, session.alphaAt(0));
    }

    @Test
    void hideDismissesImmediately() {
        OverlaySession session = session();
        session.show("x", 0);
        session.hide();
        assertFalse(session.isActive());
        assertEquals(0.0, session.alphaAt(500));
        assertFalse(session.isExpired(500));
    }

    @Test
    void showRestartsTheTimer() {
        OverlaySession session = session();
        session.show("first", 0);
        session.show("second", 500);
        assertEquals("second", session.songName());
        assertEquals(500, session.startedAtMillis());
        assertFalse(session.isExpired(1000), "timer restarted from the second show");
        assertEquals(1.0, session.alphaAt(1000), "mid-hold again after restart");
        assertTrue(session.isExpired(1500), "expires relative to the restart");
    }

    @Test
    void fadeWindowsAreClampedToHalfTheDuration() {
        OverlaySession session = new OverlaySession(100, 90, 90);
        session.show("x", 0);
        assertEquals(1.0, session.alphaAt(50), "fade windows cannot overlap beyond half the duration");
    }
}
