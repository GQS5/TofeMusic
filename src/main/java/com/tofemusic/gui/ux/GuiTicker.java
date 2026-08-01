package com.tofemusic.gui.ux;

import com.tofemusic.platform.PlatformScheduler;

/**
 * The single global GUI ticker. It registers exactly one repeating platform
 * task that advances active overlays; there are no per-player tasks and no
 * repeating tasks per player. {@link #start()} is idempotent, so a duplicate
 * call can never register the task twice.
 */
public final class GuiTicker {

    private final PlatformScheduler platform;
    private final Runnable onTick;
    private final long periodTicks;

    private volatile PlatformScheduler.Task task;
    private boolean running;

    public GuiTicker(PlatformScheduler platform, Runnable onTick, long periodTicks) {
        this.platform = platform;
        this.onTick = onTick;
        this.periodTicks = Math.max(1, periodTicks);
    }

    /** Starts the repeating task; no-op if already running. */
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
        task = null;
        if (current != null) {
            current.cancel();
        }
    }

    public boolean isRunning() {
        return running;
    }
}
