package com.tofemusic.engine;

import com.tofemusic.platform.PlatformScheduler;

public final class PlaybackScheduler {

    private final PlatformScheduler platform;
    private final Runnable onTick;
    private final long periodTicks;
    private volatile PlatformScheduler.Task task;
    private boolean running;

    public PlaybackScheduler(PlatformScheduler platform, Runnable onTick, long periodTicks) {
        this.platform = platform;
        this.onTick = onTick;
        this.periodTicks = Math.max(1, periodTicks);
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        task = platform.runRepeating(onTick, periodTicks);
    }

    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        PlatformScheduler.Task current = task;
        if (current != null) {
            current.cancel();
            task = null;
        }
    }

    public boolean isRunning() {
        return running;
    }
}
