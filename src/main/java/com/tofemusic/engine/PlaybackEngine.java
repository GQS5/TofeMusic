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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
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
 *
 * <p>Notes are never sent the instant they are collected. Each player has an
 * ordered backlog of {@link ScheduledNote}s: a late tick appends everything it
 * missed, and the backlog drains over the following ticks with a bounded
 * per-tick budget. That keeps a stall from collapsing several musical moments
 * into one burst, and it keeps note order without silently dropping the song
 * time (the old hard catch-up clamp did).
 */
public final class PlaybackEngine {

    /** Minimum notes sent per player per tick while a backlog exists. */
    static final int MIN_NOTES_PER_TICK = 32;
    /** Hard ceiling on notes sent per player per tick, however large the backlog. */
    static final int MAX_NOTES_PER_TICK = 64;
    /** Hard cap on one player's pending backlog; the oldest notes are dropped past it. */
    static final int MAX_PENDING_NOTES = 4096;
    /** Safety bound on loop wraps handled by one advance call after a huge stall. */
    static final int MAX_LOOP_WRAPS_PER_ADVANCE = 512;

    private final NotePlayer notePlayer;
    private final Metrics metrics;
    private final SettingsAPI settingsApi;
    private final Map<UUID, SessionState> sessions = new ConcurrentHashMap<>();
    private final List<PlaybackListener> listeners = new CopyOnWriteArrayList<>();
    /** Owner-thread-only ordered backlog per player. */
    private final Map<UUID, ArrayDeque<ScheduledNote>> backlog = new HashMap<>();
    /**
     * Notes collected by the advance in progress (owner thread only). A stop or
     * pause issued from a listener callback during that advance removes the
     * player's entry, so no note of a stopped session is sent afterwards.
     */
    private Map<UUID, List<Note>> collecting;

    private PlaybackProfiler profiler = PlaybackProfiler.noop();
    private long droppedNotes;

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

    /**
     * Starts a session already {@code startTick} ticks into the song, skipping
     * every earlier note. Used by Group SYNC sessions so a joining listener
     * hears the shared timeline at its current position instead of a restart.
     */
    Optional<PlaybackSession> playAt(UUID playerId, Song song, LoopPolicy loopPolicy, double startTick) {
        return playAt(playerId, song, loopPolicy, startTick, null);
    }

    /**
     * Like {@link #playAt(UUID, Song, LoopPolicy, double)} with a fixed speed:
     * {@code speedOverride} replaces the listener's personal speed for this
     * session (null keeps the personal speed). Sessions owned by a shared
     * timeline (Group, Default Music) run at a fixed speed.
     */
    Optional<PlaybackSession> playAt(UUID playerId, Song song, LoopPolicy loopPolicy, double startTick,
                                     Double speedOverride) {
        if (song == null || playerId == null) {
            return Optional.empty();
        }
        double tick = Math.max(0.0, Math.min(startTick, Math.max(0, song.lengthTicks() - 1)));
        stop(playerId);
        SessionState session = new SessionState(playerId, song, loopPolicy, speedOverride);
        session.setPositionTicks(tick);
        // A timeline at tick t has already sounded every note at or before t
        // (collection is inclusive), so a seek resumes after t. The song start
        // is the exception: at position 0 nothing has played yet, exactly as
        // with play(), so tick-0 notes must not be skipped (S1-10).
        session.resetLayerPointersTo(tick <= 0.0 ? 0 : (int) Math.floor(tick) + 1);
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
            // Paused means silent now: drop notes still waiting to be sent.
            backlog.remove(playerId);
            notePlayer.cancel(playerId);
            if (collecting != null) {
                collecting.remove(playerId);
            }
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
        // Drop anything still queued: a stopped session must never play late notes.
        backlog.remove(playerId);
        if (collecting != null) {
            collecting.remove(playerId);
        }
        notePlayer.cancel(playerId);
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
        backlog.clear();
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

    /** Notes still waiting in the backlog (all players). */
    int pendingNoteCount() {
        int total = 0;
        for (ArrayDeque<ScheduledNote> queue : backlog.values()) {
            total += queue.size();
        }
        return total;
    }

    long droppedNotes() {
        return droppedNotes;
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
        Map<UUID, List<Note>> collected = new HashMap<>();
        collecting = collected;
        for (SessionState session : sessions.values().toArray(new SessionState[0])) {
            if (session.isFinished()) {
                sessions.remove(session.getPlayerId(), session);
                continue;
            }
            if (!session.isActive()) {
                continue;
            }
            totalNotesCollected += advance(session, deltaSeconds, collected);
            if (session.isFinished()) {
                sessions.remove(session.getPlayerId(), session);
            }
        }
        profiler.endAdvanceAll();
        collecting = null;
        enqueue(collected);
        drain();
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
        double speed = 1.0;
        if (session.speedOverride() != null) {
            speed = session.speedOverride();
        } else if (settingsApi != null) {
            speed = settingsApi.getSettings(session.getPlayerId()).playbackSpeed();
        }
        // Exact integration over tempo changes; no artificial catch-up clamp,
        // so a stall never shortens the song.
        double position = song.tempoMap().advance(positionBefore, deltaSeconds * speed);

        boolean wrapped = false;
        int wraps = 0;
        while (position >= lengthTicks) {
            wrapped = true;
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
            if (!session.isActive()) {
                // A listener stopped or paused the session during onLoop.
                profiler.endCollectNotes();
                return notesCollected;
            }
            if (++wraps >= MAX_LOOP_WRAPS_PER_ADVANCE) {
                // Absurd stall: park just before the end and let the next tick continue.
                position = Math.min(position, lengthTicks - 1);
                break;
            }
        }

        notesCollected += collectNotes(session, position, batch);
        session.setPositionTicks(position);

        if (!wrapped) {
            double expectedSeconds = song.tempoMap().secondsFor(position)
                    - song.tempoMap().secondsFor(positionBefore);
            profiler.recordDrift(deltaSeconds - expectedSeconds);
        }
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
        List<Note> out = batch.computeIfAbsent(session.getPlayerId(), ignored -> new ArrayList<>());
        int passStart = out.size();
        int collected = 0;
        List<Layer> layers = session.getSong().layers();
        for (int layerIndex = 0; layerIndex < layers.size(); layerIndex++) {
            List<Note> notes = layers.get(layerIndex).notes();
            int pointer = session.getLayerPointer(layerIndex);
            while (pointer < notes.size() && notes.get(pointer).tick() <= upToTick) {
                Note note = notes.get(pointer);
                out.add(note);
                session.notePlayed();
                pointer++;
                collected++;
            }
            session.setLayerPointer(layerIndex, pointer);
        }
        // Order this pass by tick across layers. Passes stay in sequence: a loop
        // wrap inside one advance must not interleave two passes (R-11).
        out.subList(passStart, out.size()).sort(Comparator.comparingInt(Note::tick));
        return collected;
    }

    /** Appends collected notes to each player's ordered backlog, bounding memory. */
    private void enqueue(Map<UUID, List<Note>> collected) {
        for (Map.Entry<UUID, List<Note>> entry : collected.entrySet()) {
            List<Note> notes = entry.getValue();
            if (notes.isEmpty()) {
                continue;
            }
            ArrayDeque<ScheduledNote> queue = backlog.computeIfAbsent(entry.getKey(),
                    ignored -> new ArrayDeque<>());
            long now = System.nanoTime();
            for (Note note : notes) {
                queue.addLast(ScheduledNote.of(note, now));
            }
            int overflow = queue.size() - MAX_PENDING_NOTES;
            for (int i = 0; i < overflow; i++) {
                queue.pollFirst();
                droppedNotes++;
            }
            if (overflow > 0) {
                profiler.recordDroppedNotes(overflow);
            }
        }
    }

    /** Sends a bounded slice of every player's backlog, preserving order. */
    private void drain() {
        if (backlog.isEmpty()) {
            return;
        }
        profiler.beginDispatchBatch(backlog.size());
        int maxBacklog = 0;
        long now = System.nanoTime();
        for (Iterator<Map.Entry<UUID, ArrayDeque<ScheduledNote>>> it = backlog.entrySet().iterator();
             it.hasNext(); ) {
            Map.Entry<UUID, ArrayDeque<ScheduledNote>> entry = it.next();
            ArrayDeque<ScheduledNote> queue = entry.getValue();
            if (queue.isEmpty()) {
                it.remove();
                continue;
            }
            maxBacklog = Math.max(maxBacklog, queue.size());
            ScheduledNote oldest = queue.peekFirst();
            profiler.recordBacklogAge(now - oldest.enqueuedAtNanos());
            int budget = Math.min(MAX_NOTES_PER_TICK,
                    Math.max(MIN_NOTES_PER_TICK, queue.size() / 4));
            List<Note> batch = new ArrayList<>(Math.min(budget, queue.size()));
            while (!queue.isEmpty() && batch.size() < budget) {
                batch.add(queue.pollFirst().note());
            }
            notePlayer.playBatch(entry.getKey(), batch);
            metrics.addNotesPlayed(batch.size());
            if (queue.isEmpty()) {
                it.remove();
            }
        }
        profiler.recordBacklog(maxBacklog);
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
