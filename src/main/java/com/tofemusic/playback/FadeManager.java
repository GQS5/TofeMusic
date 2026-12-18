package com.tofemusic.playback;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.model.PlaybackSession;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class FadeManager implements PlaybackListener {

    public enum State {
        NONE, FADING_IN, FADING_OUT
    }

    private static final class Entry {
        final State state;
        final long startedAt;
        final long durationMs;

        Entry(State state, long startedAt, long durationMs) {
            this.state = state;
            this.startedAt = startedAt;
            this.durationMs = durationMs;
        }
    }

    private final Map<UUID, Entry> fades = new ConcurrentHashMap<>();
    private final PlaybackExperienceConfig config;
    private final ScheduledExecutorService scheduler;

    public FadeManager(PlaybackExperienceConfig config) {
        this.config = config;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "TofeMusic-FadeTimer");
            t.setDaemon(true);
            return t;
        });
    }

    public void startFadeIn(UUID playerId) {
        if (!config.fadeEnabled() || playerId == null) {
            return;
        }
        fades.put(playerId, new Entry(State.FADING_IN, System.currentTimeMillis(), config.fadeDurationMillis()));
    }

    public void startFadeOut(UUID playerId) {
        if (!config.fadeEnabled() || playerId == null) {
            return;
        }
        fades.put(playerId, new Entry(State.FADING_OUT, System.currentTimeMillis(), config.fadeDurationMillis()));
    }

    public float getMultiplier(UUID playerId) {
        if (!config.fadeEnabled() || playerId == null) {
            return 1.0f;
        }
        Entry entry = fades.get(playerId);
        if (entry == null) {
            return 1.0f;
        }
        long elapsed = System.currentTimeMillis() - entry.startedAt;
        if (elapsed >= entry.durationMs) {
            return entry.state == State.FADING_OUT ? 0.0f : 1.0f;
        }
        float progress = (float) elapsed / (float) entry.durationMs;
        return entry.state == State.FADING_IN ? progress : 1.0f - progress;
    }

    public void cancel(UUID playerId) {
        if (playerId != null) {
            fades.remove(playerId);
        }
    }

    public boolean isFading(UUID playerId) {
        return playerId != null && fades.containsKey(playerId);
    }

    public State getState(UUID playerId) {
        if (playerId == null) {
            return State.NONE;
        }
        Entry entry = fades.get(playerId);
        return entry == null ? State.NONE : entry.state;
    }

    public void tick() {
        if (!config.fadeEnabled() || fades.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Entry>> iter = fades.entrySet().iterator();
        while (iter.hasNext()) {
            Map.Entry<UUID, Entry> e = iter.next();
            Entry entry = e.getValue();
            if (now - entry.startedAt >= entry.durationMs) {
                iter.remove();
            }
        }
    }

    public void scheduleAfterFade(UUID playerId, Runnable action) {
        if (action == null) {
            return;
        }
        if (!config.fadeEnabled() || playerId == null) {
            action.run();
            return;
        }
        scheduler.schedule(action, config.fadeDurationMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    public void shutdown() {
        scheduler.shutdownNow();
    }

    @Override
    public void onStart(PlaybackSession session) {
        if (session != null) {
            startFadeIn(session.getPlayerId());
        }
    }

    @Override
    public void onStop(PlaybackSession session) {
        if (session != null) {
            cancel(session.getPlayerId());
        }
    }
}
