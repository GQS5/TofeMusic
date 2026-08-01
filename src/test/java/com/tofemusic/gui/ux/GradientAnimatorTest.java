package com.tofemusic.gui.ux;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GradientAnimatorTest {

    private static final int RED = 0xFF0000;
    private static final int GREEN = 0x00FF00;
    private static final int BLUE = 0x0000FF;

    @Test
    void lerpAtEndpointReturnsSourceAndTarget() {
        assertEquals(RED, GradientAnimator.lerp(RED, GREEN, 0.0));
        assertEquals(GREEN, GradientAnimator.lerp(RED, GREEN, 1.0));
    }

    @Test
    void lerpMidpointBlendsEveryChannel() {
        int mid = GradientAnimator.lerp(RED, GREEN, 0.5);
        assertEquals(0x808000, mid, "red+green midpoint should be muddy yellow");
    }

    @Test
    void lerpOutsideRangeIsClamped() {
        assertEquals(RED, GradientAnimator.lerp(RED, GREEN, -1.0));
        assertEquals(GREEN, GradientAnimator.lerp(RED, GREEN, 2.0));
    }

    @Test
    void colorAtPositionZeroIsFirstStop() {
        GradientAnimator gradient = new GradientAnimator(new int[]{RED, GREEN, BLUE}, 1000);
        assertEquals(RED, gradient.colorAtPosition(0.0));
    }

    @Test
    void colorAtPositionHalfwayBetweenStops() {
        GradientAnimator gradient = new GradientAnimator(new int[]{RED, GREEN, BLUE}, 1000);
        assertEquals(GREEN, gradient.colorAtPosition(1.0 / 3.0));
        assertEquals(BLUE, gradient.colorAtPosition(2.0 / 3.0));
    }

    @Test
    void colorWrapsFromLastStopBackToFirst() {
        GradientAnimator gradient = new GradientAnimator(new int[]{RED, GREEN, BLUE}, 1000);
        int nearEnd = gradient.colorAtPosition(0.999);
        assertEquals(RED, gradient.colorAtPosition(1.0), "position 1.0 wraps to the first stop");
        int wrap = gradient.colorAtPosition(1.0 + 1.0 / 3.0);
        assertEquals(GREEN, wrap, "position past 1.0 keeps cycling");
        assertEquals(nearEnd, gradient.colorAtPosition(1.999), "just before wrapping twice equals one full cycle");
    }

    @Test
    void negativePositionsWrapForward() {
        GradientAnimator gradient = new GradientAnimator(new int[]{RED, GREEN, BLUE}, 1000);
        assertEquals(RED, gradient.colorAtPosition(-1.0));
        assertEquals(BLUE, gradient.colorAtPosition(-1.0 / 3.0));
    }

    @Test
    void singleStopIsConstantEverywhere() {
        GradientAnimator gradient = new GradientAnimator(new int[]{0x123456}, 1000);
        assertEquals(0x123456, gradient.colorAtPosition(0.0));
        assertEquals(0x123456, gradient.colorAtPosition(0.5));
        assertEquals(0x123456, gradient.colorAtPosition(0.999));
        assertEquals(0x123456, gradient.colorAt(12345));
    }

    @Test
    void cycleRepeatsAtCycleBoundary() {
        GradientAnimator gradient = new GradientAnimator(new int[]{RED, GREEN, BLUE}, 3000);
        assertEquals(gradient.colorAt(0), gradient.colorAt(3000));
        assertEquals(gradient.colorAt(1000), gradient.colorAt(4000));
    }

    @Test
    void colorAtAdvancesThroughTheCycle() {
        GradientAnimator gradient = new GradientAnimator(new int[]{RED, GREEN, BLUE}, 3000);
        int t0 = gradient.colorAt(0);
        int t1 = gradient.colorAt(1000);
        int t2 = gradient.colorAt(2000);
        assertTrue(t0 != t1, "color should move as time advances");
        assertTrue(t1 != t2, "color should keep moving");
        assertEquals(RED, t0);
        assertEquals(GREEN, t1);
        assertEquals(BLUE, t2);
    }

    @Test
    void positionStaysWithinUnitRange() {
        GradientAnimator gradient = new GradientAnimator(new int[]{RED, GREEN}, 500);
        for (long t : new long[]{0, 1, 125, 499, 500, 501, 12345, -7}) {
            double position = gradient.positionAt(t);
            assertTrue(position >= 0.0 && position < 1.0, "position out of range at t=" + t + ": " + position);
        }
    }

    @Test
    void scaleAppliesBrightnessFade() {
        assertEquals(0x000000, GradientAnimator.scale(0xFFFFFF, 0.0));
        assertEquals(0xFFFFFF, GradientAnimator.scale(0xFFFFFF, 1.0));
        assertEquals(0x808080, GradientAnimator.scale(0xFFFFFF, 0.5));
        assertEquals(0x800000, GradientAnimator.scale(0xFF0000, 0.5));
        assertEquals(0x404080, GradientAnimator.scale(0x8080FF, 0.5));
    }

    @Test
    void emptyStopsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new GradientAnimator(new int[0], 1000));
        assertThrows(IllegalArgumentException.class, () -> new GradientAnimator(null, 1000));
    }
}
