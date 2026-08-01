package com.tofemusic.playback;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class FadeManagerTest {

    private static final UUID PID = UUID.randomUUID();
    private static final long SHORT_DURATION = 100;

    @Test
    void fadeInGoesZeroToOne() throws Exception {
        FadeManager fm = new FadeManager(new PlaybackExperienceConfig(true, SHORT_DURATION));
        fm.startFadeIn(PID);
        assertTrue(fm.getMultiplier(PID) < 0.1f, "fade starts near 0");

        Thread.sleep(SHORT_DURATION / 2);
        assertTrue(fm.getMultiplier(PID) > 0.3f, "halfway through, multiplier should be ~0.5");

        Thread.sleep(SHORT_DURATION / 2 + 20);
        assertEquals(1.0f, fm.getMultiplier(PID), 0.05f, "fade completes, multiplier = 1.0");
    }

    @Test
    void fadeOutGoesOneToZero() throws Exception {
        FadeManager fm = new FadeManager(new PlaybackExperienceConfig(true, SHORT_DURATION));
        fm.startFadeOut(PID);
        assertTrue(fm.getMultiplier(PID) > 0.9f, "fade starts near 1");

        Thread.sleep(SHORT_DURATION / 2);
        assertTrue(fm.getMultiplier(PID) < 0.8f, "halfway through, multiplier should be ~0.5");

        Thread.sleep(SHORT_DURATION / 2 + 20);
        assertEquals(0.0f, fm.getMultiplier(PID), 0.05f, "fade out completes, multiplier = 0.0");
    }

    @Test
    void noFadeReturnsFullMultiplier() {
        FadeManager fm = new FadeManager(new PlaybackExperienceConfig(true, SHORT_DURATION));
        assertEquals(1.0f, fm.getMultiplier(PID), "no fade active returns 1.0");
    }

    @Test
    void cancelFadeReturnsToFullMultiplier() throws Exception {
        FadeManager fm = new FadeManager(new PlaybackExperienceConfig(true, SHORT_DURATION));
        fm.startFadeOut(PID);
        assertTrue(fm.isFading(PID));
        fm.cancel(PID);
        Thread.sleep(5);
        assertFalse(fm.isFading(PID));
        assertEquals(1.0f, fm.getMultiplier(PID), "after cancel, multiplier returns to 1.0");
    }

    @Test
    void fadeDisabledReturnsFullMultiplier() {
        PlaybackExperienceConfig disabled = PlaybackExperienceConfig.disabled();
        FadeManager fm = new FadeManager(disabled);
        fm.startFadeIn(PID);
        assertEquals(1.0f, fm.getMultiplier(PID), "disabled config always returns 1.0");
        assertEquals(FadeManager.State.NONE, fm.getState(PID));
    }

    @Test
    void tickRemovesCompletedFades() throws Exception {
        PlaybackExperienceConfig fastConfig = new PlaybackExperienceConfig(true, 20);
        FadeManager fm = new FadeManager(fastConfig);
        fm.startFadeIn(PID);
        assertTrue(fm.isFading(PID));
        Thread.sleep(50);
        fm.tick();
        assertFalse(fm.isFading(PID), "expired fade cleaned up by tick");
    }

    @Test
    void nullPlayerIdHandledGracefully() {
        FadeManager fm = new FadeManager(new PlaybackExperienceConfig(true, SHORT_DURATION));
        fm.startFadeIn(null);
        assertEquals(1.0f, fm.getMultiplier(null), "null id returns full multiplier");
        assertFalse(fm.isFading(null));
    }

    @Test
    void scheduleAfterFadeRunsAction() throws Exception {
        PlaybackExperienceConfig fastConfig = new PlaybackExperienceConfig(true, 20);
        FadeManager fm = new FadeManager(fastConfig);
        boolean[] ran = {false};
        fm.scheduleAfterFade(PID, () -> ran[0] = true);
        Thread.sleep(100);
        assertTrue(ran[0], "scheduled action should run after fade duration");
    }

    @Test
    void scheduleAfterFadeDisabledRunsImmediately() {
        FadeManager fm = new FadeManager(PlaybackExperienceConfig.disabled());
        boolean[] ran = {false};
        fm.scheduleAfterFade(PID, () -> ran[0] = true);
        assertTrue(ran[0], "disabled fade runs immediately");
    }

    @Test
    void multiplePlayersIndependentFades() throws Exception {
        FadeManager fm = new FadeManager(new PlaybackExperienceConfig(true, SHORT_DURATION));
        UUID pid2 = UUID.randomUUID();
        fm.startFadeIn(PID);
        fm.startFadeOut(pid2);
        assertTrue(fm.isFading(PID));
        assertTrue(fm.isFading(pid2));
        assertEquals(FadeManager.State.FADING_IN, fm.getState(PID));
        assertEquals(FadeManager.State.FADING_OUT, fm.getState(pid2));
        fm.cancel(PID);
        assertEquals(FadeManager.State.NONE, fm.getState(PID));
        assertEquals(FadeManager.State.FADING_OUT, fm.getState(pid2), "pid2 unaffected");
    }

    @Test
    void startFadeInOverwritesFadeOut() {
        FadeManager fm = new FadeManager(new PlaybackExperienceConfig(true, SHORT_DURATION));
        fm.startFadeOut(PID);
        assertEquals(FadeManager.State.FADING_OUT, fm.getState(PID));
        fm.startFadeIn(PID);
        assertEquals(FadeManager.State.FADING_IN, fm.getState(PID), "fade in overwrites fade out");
    }

    @Test
    void startFadeOutOverwritesFadeIn() {
        FadeManager fm = new FadeManager(new PlaybackExperienceConfig(true, SHORT_DURATION));
        fm.startFadeIn(PID);
        assertEquals(FadeManager.State.FADING_IN, fm.getState(PID));
        fm.startFadeOut(PID);
        assertEquals(FadeManager.State.FADING_OUT, fm.getState(PID), "fade out overwrites fade in");
    }
}
