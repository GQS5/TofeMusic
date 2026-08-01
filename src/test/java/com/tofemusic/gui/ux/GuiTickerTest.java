package com.tofemusic.gui.ux;

import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuiTickerTest {

    private final RecordingScheduler scheduler = new RecordingScheduler();

    @Test
    void startRegistersOneRepeatingTask() {
        GuiTicker ticker = new GuiTicker(scheduler, () -> {
        }, 1);
        ticker.start();
        assertEquals(1, scheduler.registrations);
        assertTrue(ticker.isRunning());
        assertTrue(scheduler.repeatingTask != null, "a repeating task must be registered");
    }

    @Test
    void startTwiceDoesNotDoubleRegister() {
        GuiTicker ticker = new GuiTicker(scheduler, () -> {
        }, 1);
        ticker.start();
        ticker.start();
        assertEquals(1, scheduler.registrations, "duplicate start must not register a second task");
    }

    @Test
    void stopCancelsTheTask() {
        GuiTicker ticker = new GuiTicker(scheduler, () -> {
        }, 1);
        ticker.start();
        assertFalse(scheduler.cancelled);
        ticker.stop();
        assertTrue(scheduler.cancelled);
        assertFalse(ticker.isRunning());
    }

    @Test
    void stopWithoutStartIsSafe() {
        GuiTicker ticker = new GuiTicker(scheduler, () -> {
        }, 1);
        ticker.stop();
        assertEquals(0, scheduler.registrations);
    }

    @Test
    void runningTaskInvokesTick() {
        int[] ticks = {0};
        GuiTicker ticker = new GuiTicker(scheduler, () -> ticks[0]++, 1);
        ticker.start();
        scheduler.repeatingTask.run();
        scheduler.repeatingTask.run();
        assertEquals(2, ticks[0], "the repeating task drives the tick callback");
    }

    @Test
    void restartAfterStopRegistersAgain() {
        GuiTicker ticker = new GuiTicker(scheduler, () -> {
        }, 1);
        ticker.start();
        ticker.stop();
        ticker.start();
        assertEquals(2, scheduler.registrations, "restart registers a fresh task");
        assertTrue(ticker.isRunning());
    }

    private static final class RecordingScheduler implements PlatformScheduler {

        int registrations;
        Runnable repeatingTask;
        boolean cancelled;
        final List<Runnable> onMain = new ArrayList<>();
        final List<Runnable> onEntity = new ArrayList<>();

        @Override
        public Task runRepeating(Runnable task, long periodTicks) {
            registrations++;
            repeatingTask = task;
            return () -> cancelled = true;
        }

        @Override
        public void runOnMain(Runnable task) {
            onMain.add(task);
        }

        @Override
        public void runOnEntity(Entity entity, Runnable task) {
            onEntity.add(task);
        }
    }
}
