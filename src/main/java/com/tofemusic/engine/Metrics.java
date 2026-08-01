package com.tofemusic.engine;

import java.util.concurrent.atomic.AtomicLong;

public final class Metrics {

    private final AtomicLong sessionsStarted = new AtomicLong();
    private final AtomicLong sessionsStopped = new AtomicLong();
    private final AtomicLong notesPlayed = new AtomicLong();
    private final AtomicLong engineTicks = new AtomicLong();
    private final AtomicLong loopsFired = new AtomicLong();

    public void sessionStarted() {
        sessionsStarted.incrementAndGet();
    }

    public void sessionStopped() {
        sessionsStopped.incrementAndGet();
    }

    public void notePlayed() {
        notesPlayed.incrementAndGet();
    }

    public void addNotesPlayed(long count) {
        if (count > 0) {
            notesPlayed.addAndGet(count);
        }
    }

    public void engineTick() {
        engineTicks.incrementAndGet();
    }

    public void loopFired() {
        loopsFired.incrementAndGet();
    }

    public long sessionsStarted() {
        return sessionsStarted.get();
    }

    public long sessionsStopped() {
        return sessionsStopped.get();
    }

    public long notesPlayed() {
        return notesPlayed.get();
    }

    public long engineTicks() {
        return engineTicks.get();
    }

    public long loopsFired() {
        return loopsFired.get();
    }
}
