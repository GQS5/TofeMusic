package com.tofemusic.engine;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.engine.sound.NotePlayer;
import com.tofemusic.engine.debug.PlaybackProfiler;
import com.tofemusic.model.Layer;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.Note;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Song;
import com.tofemusic.settings.SettingsAPI;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Owns the mutable playback state for all sessions. Every mutating method is
 * package-private and must be called on the single playback owner thread
 * supplied by {@link PlaybackDispatcher}; callers that go through
 * {@code MusicAPI} never reach the engine directly.
 */
public final class PlaybackEngine {

    /**
     * Maximum number of song ticks a single engine tick may advance, regardless
     * of how much wall-clock time elapsed. This bounds the burst of notes that
     * can be dispatched after a stall or GC pause while preserving note order.
     */
    static final double MAX_CATCHUP_TICKS = 40.0;

    private final NotePlayer notePlayer;
    private final Metrics metrics;
    private final SettingsAPI settingsApi;
    private final Map<UUID, SessionState> sessions = new ConcurrentHashMap<>();
    private final List<PlaybackListener> listeners = new CopyOnWriteArrayList<>();
    private final Map<UUID, List<Note>> pendingBatch = new HashMap<>();

    private PlaybackProfiler profiler = PlaybackProfiler.noop();

    private volatile long lastTickNanos;

    public PlaybackEngine(NotePlayer notePlayer) {
        this(notePlayer, null);
    }

    public PlaybackEngine(NotePlayer notePlayer, SettingsAPI settingsApi) {
        this.metrics = new Metrics();
        this.notePlayer = notePlayer;
        this.settingsApi = settingsApi;
    }

    public void setProfiler(PlaybackProfiler profiler) {
        this.profiler = profiler == null ? PlaybackProfiler.noop() : profiler;
    }

    void start() {
        lastTickNanos = System.nanoTime();
    }

    Optional<PlaybackSession> play(UUID playerId, Song song, LoopPolicy loopPolicy) {
        if (song == null || playerId == null) {
            return Optional.empty();
        }
        stop(playerId);
        SessionState session = new SessionState(playerId, song, loopPolicy);
        sessions.put(playerId, session);
        metrics.sessionStarted();
        fire(listener -> listener.onStart(session.snapshot()));
        return Optional.of(session.snapshot());
    }

    Optional<PlaybackSession> pause(UUID playerId) {
        if (playerId == null) {
            return Optional.empty();
        }
        SessionState session = sessions.get(playerId);
        if (session != null && session.isActive()) {
            session.pause();
            fire(listener -> listener.onPause(session.snapshot()));
        }
        return Optional.ofNullable(session == null ? null : session.snapshot());
    }

    Optional<PlaybackSession> resume(UUID playerId) {
        if (playerId == null) {
            return Optional.empty();
        }
        SessionState session = sessions.get(playerId);
        if (session != null && session.getState() == PlaybackState.PAUSED) {
            session.resume();
            fire(listener -> listener.onResume(session.snapshot()));
        }
        return Optional.ofNullable(session == null ? null : session.snapshot());
    }

    Optional<PlaybackSession> stop(UUID playerId) {
        if (playerId == null) {
            return Optional.empty();
        }
        SessionState session = sessions.remove(playerId);
        if (session != null && !session.isFinished()) {
            session.stop();
            metrics.sessionStopped();
            fire(listener -> listener.onStop(session.snapshot()));
        }
        return Optional.ofNullable(session == null ? null : session.snapshot());
    }

    void stopAll() {
        for (SessionState session : sessions.values().toArray(new SessionState[0])) {
            stop(session.getPlayerId());
        }
    }

    Optional<PlaybackSession> getSession(UUID playerId) {
        if (playerId == null) {
            return Optional.empty();
        }
        SessionState session = sessions.get(playerId);
        return Optional.ofNullable(session == null ? null : session.snapshot());
    }

    Set<UUID> activePlayers() {
        return Set.copyOf(sessions.keySet());
    }

    int activeSessionCount() {
        return sessions.size();
    }

    void addListener(PlaybackListener listener) {
        listeners.add(listener);
    }

    void removeListener(PlaybackListener listener) {
        listeners.remove(listener);
    }

    Metrics metrics() {
        return metrics;
    }

    void tick() {
        profiler.beginTick();
        long now = System.nanoTime();
        long elapsedNanos = now - lastTickNanos;
        lastTickNanos = now;
        int notesCollected = advanceAll(elapsedNanos / 1_000_000_000.0);
        profiler.endTick(notesCollected, sessions.size());
    }

    int advanceAll(double deltaSeconds) {
        metrics.engineTick();
        profiler.beginAdvanceAll();

        int totalNotesCollected = 0;
        pendingBatch.clear();
        for (SessionState session : sessions.values().toArray(new SessionState[0])) {
            if (session.isFinished()) {
                sessions.remove(session.getPlayerId(), session);
                continue;
            }
            if (!session.isActive()) {
                continue;
            }
            int collected = advance(session, deltaSeconds, pendingBatch);
            totalNotesCollected += collected;
            if (session.isFinished()) {
                sessions.remove(session.getPlayerId(), session);
            }
        }
        profiler.endAdvanceAll();
        metrics.addNotesPlayed(totalNotesCollected);
        dispatchBatch(pendingBatch);
        return totalNotesCollected;
    }

    private int advance(SessionState session, double deltaSeconds, Map<UUID, List<Note>> batch) {
        Song song = session.getSong();
        int lengthTicks = song.lengthTicks();
        if (lengthTicks <= 0) {
            finish(session);
            return 0;
        }

        profiler.beginCollectNotes();
        int notesCollected = 0;

        double positionBefore = session.getPositionTicks();
        double ticksPerSecond = song.tempoMap().getTicksPerSecondAt(session.getPositionTicks());
        double speed = 1.0;
        if (settingsApi != null) {
            speed = settingsApi.getSettings(session.getPlayerId()).playbackSpeed();
        }
        double deltaTicks = deltaSeconds * ticksPerSecond * speed;
        double position = session.getPositionTicks() + Math.min(deltaTicks, MAX_CATCHUP_TICKS);

        while (position >= lengthTicks) {
            notesCollected += collectNotes(session, lengthTicks, batch);
            if (!wrap(session)) {
                finish(session);
                profiler.endCollectNotes();
                return notesCollected;
            }
            LoopPolicy policy = session.getLoopPolicy();
            int loopStart = Math.min(policy.loopStartTick(), lengthTicks - 1);
            position = loopStart + (position - lengthTicks);
            session.resetLayerPointersTo(loopStart);
            session.loopFired();
            metrics.loopFired();
            fire(listener -> listener.onLoop(session.snapshot()));
        }

        notesCollected += collectNotes(session, position, batch);
        session.setPositionTicks(position);

        double expectedSeconds = song.tempoMap().secondsFor(session.getPositionTicks())
                - song.tempoMap().secondsFor(positionBefore);
        profiler.recordDrift(deltaSeconds - expectedSeconds);
        profiler.endCollectNotes();
        return notesCollected;
    }

    private boolean wrap(SessionState session) {
        LoopPolicy policy = session.getLoopPolicy();
        return policy.enabled()
                && (policy.loopsForever() || session.getLoopsFired() < policy.maxLoopCount());
    }

    private void finish(SessionState session) {
        session.setPositionTicks(session.getSong().lengthTicks());
        session.finish();
        metrics.sessionStopped();
        fire(listener -> listener.onFinish(session.snapshot()));
    }

    private int collectNotes(SessionState session, double upToTick, Map<UUID, List<Note>> batch) {
        int collected = 0;
        List<Layer> layers = session.getSong().layers();
        for (int layerIndex = 0; layerIndex < layers.size(); layerIndex++) {
            List<Note> notes = layers.get(layerIndex).notes();
            int pointer = session.getLayerPointer(layerIndex);
            while (pointer < notes.size() && notes.get(pointer).tick() <= upToTick) {
                Note note = notes.get(pointer);
                batch.computeIfAbsent(session.getPlayerId(), ignored -> new ArrayList<>()).add(note);
                session.notePlayed();
                pointer++;
                collected++;
            }
            session.setLayerPointer(layerIndex, pointer);
        }
        return collected;
    }

    private void dispatchBatch(Map<UUID, List<Note>> batch) {
        profiler.beginDispatchBatch(batch.size());
        for (Map.Entry<UUID, List<Note>> entry : batch.entrySet()) {
            notePlayer.playBatch(entry.getKey(), entry.getValue());
        }
        profiler.endDispatchBatch();
    }

    private void fire(ListenerAction action) {
        for (PlaybackListener listener : listeners) {
            try {
                action.invoke(listener);
            } catch (RuntimeException e) {
                java.util.logging.Logger.getLogger("TofeMusic").log(
                        java.util.logging.Level.WARNING,
                        "TofeMusic: playback listener " + listener.getClass().getName() + " threw", e);
            }
        }
    }

    @FunctionalInterface
    private interface ListenerAction {
        void invoke(PlaybackListener listener);
    }
}
