package com.tofemusic.modules.group;

import com.tofemusic.core.engine.MusicEngineService;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

/**
 * Serializes who owns one player's playback source and performs Default Music
 * transitions with explicit generations.
 *
 * <h2>Why not a real crossfade</h2>
 * The native engine keeps exactly one {@code SessionState} per player and
 * {@code play} stops the previous session first ({@link com.tofemusic.engine.PlaybackEngine}),
 * {@link com.tofemusic.engine.sound.DispatchGate} cancels a player's queued
 * notes as one unit, and there is no per-source gain control. Two simultaneous
 * logical sources with independent volume and cancellation therefore do not
 * exist. This coordinator implements the documented fallback: a <b>sequential
 * fade</b> - the outgoing default fades out, is stopped, and only then does the
 * incoming source start and fade in. It is <b>not</b> a simultaneous crossfade.
 *
 * <h2>Ownership</h2>
 * The coordinator owns the default source handle per player. Region sources are
 * owned by {@link GroupSessionManager}: the coordinator never starts or stops
 * them, it only records that a region owns the source and gates the region's
 * start until the default has been faded out ({@link #prepareRegion}).
 *
 * <h2>Threading and stale callbacks</h2>
 * Every transition runs on the player's entity thread through
 * {@link TransitionScheduler}; delayed fade steps are entity-scheduled too.
 * Each transition captures a generation, and every callback re-checks it under
 * the player state monitor before touching anything, so a superseded fade can
 * never stop a newer source or start an obsolete one. State monitors are only
 * held for in-memory bookkeeping - engine calls and scheduling happen outside.
 */
public final class MusicTransitionCoordinator implements AutoCloseable {

    /** One default playlist source the coordinator can stop. */
    public interface DefaultSource {

        String playlistName();

        String songId();

        boolean isActive();

        /** Stops the source and completes when the engine session is gone. */
        CompletableFuture<Void> stop();
    }

    /** Creates and starts a fresh default source. */
    @FunctionalInterface
    public interface DefaultSourceFactory {
        DefaultSource create();
    }

    /** Observer for source state changes (any thread, must not block). */
    public interface Listener {
        void onSourceChanged(PlayerMusicSourceState state);
    }

    private static final class State {
        private long generation;
        private PlayerMusicSourceState.Kind kind = PlayerMusicSourceState.Kind.SILENT;
        private String region;
        private String playlist;
        private String song;
        private DefaultSource source;
        private DefaultSource pendingStop;
        private TransitionScheduler.Task pending;
        private CompletableFuture<Void> gate;
        private boolean fading;
    }

    private final MusicEngineService engine;
    private final TransitionScheduler scheduler;
    private final LongSupplier fadeMillis;
    private final Logger logger;
    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    /** Set by {@link #shutdown}: no transition may start a source afterwards. */
    private volatile boolean closed;

    public MusicTransitionCoordinator(MusicEngineService engine, TransitionScheduler scheduler,
                                      LongSupplier fadeMillis, Logger logger) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.fadeMillis = fadeMillis == null ? () -> 0L : fadeMillis;
        this.logger = logger;
    }

    public void addListener(Listener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    // ------------------------------------------------------------------
    // Region intent and gating
    // ------------------------------------------------------------------

    /**
     * Records that a region now owns the player's source. Does not stop the
     * default: the region's start goes through {@link #prepareRegion} first.
     */
    public void regionIntent(UUID playerId, String regionName) {
        run(playerId, () -> {
            State state = state(playerId);
            synchronized (state) {
                state.region = regionName;
                if (state.source == null) {
                    state.kind = PlayerMusicSourceState.Kind.REGION;
                }
            }
            publish(playerId);
        });
    }

    /**
     * Fades out and stops the default source before a region may start. The
     * returned future completes once the engine session is gone (or
     * immediately when there is nothing to stop), so the region can never be
     * started while the default still owns the engine session.
     */
    public CompletableFuture<Void> prepareRegion(UUID playerId) {
        CompletableFuture<Void> gate = new CompletableFuture<>();
        run(playerId, () -> {
            State state = state(playerId);
            DefaultSource toStop;
            CompletableFuture<Void> previousGate;
            long generation;
            synchronized (state) {
                generation = ++state.generation;
                cancelPendingLocked(state);
                previousGate = state.gate;
                state.gate = gate;
                state.kind = PlayerMusicSourceState.Kind.REGION;
                toStop = state.source != null ? state.source : state.pendingStop;
                state.source = null;
                state.pendingStop = null;
                state.fading = false;
            }
            complete(previousGate);
            if (toStop == null || !toStop.isActive() || fadeMillis.getAsLong() <= 0) {
                CompletableFuture<Void> stopped = toStop == null
                        ? CompletableFuture.completedFuture(null) : toStop.stop();
                stopped.whenComplete((ignored, error) -> completeGate(playerId, state, gate));
                return;
            }
            engine.fadeOut(playerId);
            synchronized (state) {
                if (state.generation == generation && state.gate == gate) {
                    state.fading = true;
                }
            }
            publish(playerId);
            TransitionScheduler.Task task = scheduler.schedule(playerId, fadeMillis.getAsLong(), () -> {
                synchronized (state) {
                    if (state.generation != generation || state.gate != gate) {
                        return;
                    }
                    state.gate = null;
                    state.pending = null;
                    state.pendingStop = null;
                    state.fading = false;
                }
                toStop.stop().whenComplete((ignored, error) -> {
                    gate.complete(null);
                    publish(playerId);
                });
            }, () -> {
                gate.complete(null);
                retire(playerId);
            });
            synchronized (state) {
                if (state.gate == gate) {
                    state.pending = task;
                    state.pendingStop = toStop;
                } else {
                    task.cancel();
                }
            }
        }, () -> gate.complete(null));
        return gate;
    }

    /** The region source finished stopping: clear the region intent. */
    public void regionSourceStopped(UUID playerId, String regionName) {
        run(playerId, () -> {
            State state = state(playerId);
            synchronized (state) {
                if (!Objects.equals(state.region, regionName)) {
                    return;
                }
                state.region = null;
                if (state.source == null && state.kind == PlayerMusicSourceState.Kind.REGION) {
                    state.kind = PlayerMusicSourceState.Kind.SILENT;
                }
            }
            publish(playerId);
        });
    }

    /** True while a region owns (or is about to own) the player's source. */
    public boolean hasRegionIntent(UUID playerId) {
        State state = states.get(playerId);
        if (state == null) {
            return false;
        }
        synchronized (state) {
            return state.region != null;
        }
    }

    // ------------------------------------------------------------------
    // Default source transitions
    // ------------------------------------------------------------------

    /**
     * Transitions to {@code playlistName}. When a default source is already
     * playing it fades out, stops, then the factory's source starts and fades
     * in; when the same playlist already owns the source this is a no-op.
     */
    public void toDefault(UUID playerId, String playlistName, DefaultSourceFactory factory) {
        run(playerId, () -> {
            State state = state(playerId);
            DefaultSource previous;
            CompletableFuture<Void> gate;
            long generation = 0L;
            boolean resume = false;
            synchronized (state) {
                DefaultSource current = state.source != null ? state.source : state.pendingStop;
                if (Objects.equals(state.playlist, playlistName)
                        && current != null && current.isActive()) {
                    if (state.pending == null && state.source == current
                            && state.kind == PlayerMusicSourceState.Kind.DEFAULT) {
                        return; // already playing the right playlist
                    }
                    // A fade towards a region (or another source) is in flight:
                    // keep the same source, cancel the pending stop and fade back.
                    state.generation++;
                    cancelPendingLocked(state);
                    gate = state.gate;
                    state.gate = null;
                    state.source = current;
                    state.pendingStop = null;
                    state.fading = false;
                    state.kind = PlayerMusicSourceState.Kind.DEFAULT;
                    resume = true;
                    previous = null;
                } else {
                    generation = ++state.generation;
                    cancelPendingLocked(state);
                    gate = state.gate;
                    state.gate = null;
                    previous = state.source != null ? state.source : state.pendingStop;
                    state.source = null;
                    state.pendingStop = null;
                    state.kind = PlayerMusicSourceState.Kind.DEFAULT;
                    state.playlist = playlistName;
                    state.region = null;
                    state.song = null;
                    state.fading = previous != null && previous.isActive() && fadeMillis.getAsLong() > 0;
                }
            }
            complete(gate);
            if (resume) {
                engine.cancelFade(playerId);
                engine.fadeIn(playerId);
                publish(playerId);
                return;
            }
            scheduleDefaultTransition(playerId, state, generation, playlistName, factory, previous);
        });
    }

    /** Runs the sequential fade-out/stop/start sequence for one default transition. */
    private void scheduleDefaultTransition(UUID playerId, State state, long generation,
                                           String playlistName, DefaultSourceFactory factory,
                                           DefaultSource previous) {
        if (previous != null && previous.isActive() && fadeMillis.getAsLong() > 0) {
            engine.fadeOut(playerId);
            publish(playerId);
            TransitionScheduler.Task task = scheduler.schedule(playerId, fadeMillis.getAsLong(), () -> {
                synchronized (state) {
                    if (state.generation != generation) {
                        return;
                    }
                    state.pending = null;
                    state.pendingStop = null;
                    state.fading = false;
                }
                previous.stop().whenComplete((ignored, error) ->
                        startDefault(playerId, state, generation, playlistName, factory));
            }, () -> retire(playerId));
            synchronized (state) {
                if (state.generation == generation) {
                    state.pending = task;
                    state.pendingStop = previous;
                } else {
                    task.cancel();
                }
            }
        } else {
            CompletableFuture<Void> stopped = previous == null
                    ? CompletableFuture.completedFuture(null) : previous.stop();
            stopped.whenComplete((ignored, error) ->
                    startDefault(playerId, state, generation, playlistName, factory));
        }
    }

    /** Stops the default source (optionally with a fade) and leaves the player silent. */
    public void toSilence(UUID playerId, boolean fade) {
        run(playerId, () -> {
            State state = state(playerId);
            DefaultSource previous;
            CompletableFuture<Void> gate;
            long generation;
            boolean shouldFade;
            synchronized (state) {
                if (state.source == null && state.kind == PlayerMusicSourceState.Kind.SILENT
                        && state.pending == null && state.gate == null) {
                    return;
                }
                generation = ++state.generation;
                cancelPendingLocked(state);
                gate = state.gate;
                state.gate = null;
                previous = state.source != null ? state.source : state.pendingStop;
                state.source = null;
                state.pendingStop = null;
                state.kind = PlayerMusicSourceState.Kind.SILENT;
                state.playlist = null;
                state.song = null;
                shouldFade = fade && previous != null && previous.isActive() && fadeMillis.getAsLong() > 0;
                state.fading = shouldFade;
            }
            complete(gate);
            if (previous == null) {
                publish(playerId);
                return;
            }
            if (!shouldFade) {
                previous.stop().whenComplete((ignored, error) -> publish(playerId));
                return;
            }
            engine.fadeOut(playerId);
            publish(playerId);
            TransitionScheduler.Task task = scheduler.schedule(playerId, fadeMillis.getAsLong(), () -> {
                synchronized (state) {
                    if (state.generation != generation) {
                        return;
                    }
                    state.pending = null;
                    state.pendingStop = null;
                    state.fading = false;
                }
                previous.stop().whenComplete((ignored, error) -> publish(playerId));
            }, () -> retire(playerId));
            synchronized (state) {
                if (state.generation == generation) {
                    state.pending = task;
                    state.pendingStop = previous;
                } else {
                    task.cancel();
                }
            }
        });
    }

    /** A default source ended on its own (repeat finished / every track failed). */
    public void sourceEnded(UUID playerId, DefaultSource source) {
        State state = states.get(playerId);
        if (state == null) {
            return;
        }
        synchronized (state) {
            if (state.source != source) {
                return;
            }
            state.source = null;
            state.song = null;
            state.fading = false;
            if (state.kind == PlayerMusicSourceState.Kind.DEFAULT) {
                state.kind = PlayerMusicSourceState.Kind.SILENT;
                state.playlist = null;
            }
        }
        publish(playerId);
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    /** Player left: cancel delayed work, stop the default source it owned. */
    public void playerQuit(UUID playerId) {
        State state = states.remove(playerId);
        if (state == null) {
            return;
        }
        DefaultSource source;
        TransitionScheduler.Task pending;
        CompletableFuture<Void> gate;
        synchronized (state) {
            state.generation++;
            pending = state.pending;
            state.pending = null;
            gate = state.gate;
            state.gate = null;
            source = state.source != null ? state.source : state.pendingStop;
            state.source = null;
            state.pendingStop = null;
            state.kind = PlayerMusicSourceState.Kind.SILENT;
            state.playlist = null;
            state.region = null;
            state.song = null;
            state.fading = false;
        }
        if (pending != null) {
            pending.cancel();
        }
        if (gate != null) {
            gate.complete(null);
        }
        engine.cancelFade(playerId);
        if (source != null) {
            source.stop();
        }
    }

    /** Retired entity without a quit event: same cleanup, never hangs a gate. */
    private void retire(UUID playerId) {
        playerQuit(playerId);
    }

    /** Stops every default source and cancels every delayed transition. */
    public void shutdown() {
        closed = true;
        for (UUID playerId : List.copyOf(states.keySet())) {
            playerQuit(playerId);
        }
    }

    @Override
    public void close() {
        shutdown();
    }

    // ------------------------------------------------------------------
    // Inspection
    // ------------------------------------------------------------------

    /** True once the coordinator has state for this player. */
    public boolean isTracked(UUID playerId) {
        return playerId != null && states.containsKey(playerId);
    }

    public PlayerMusicSourceState snapshot(UUID playerId) {
        State state = states.get(playerId);
        if (state == null) {
            return PlayerMusicSourceState.silent(playerId);
        }
        DefaultSource source;
        long generation;
        boolean fading;
        PlayerMusicSourceState.Kind kind;
        String region;
        String playlist;
        String song;
        synchronized (state) {
            source = state.source;
            generation = state.generation;
            fading = state.fading;
            kind = fading ? PlayerMusicSourceState.Kind.TRANSITIONING : state.kind;
            region = state.region;
            playlist = state.playlist;
            song = state.song;
        }
        if (source != null) {
            song = source.songId();
        }
        return new PlayerMusicSourceState(playerId, kind, region, playlist, song, generation, fading);
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private State state(UUID playerId) {
        return states.computeIfAbsent(playerId, ignored -> new State());
    }

    private long fadeMillis() {
        return Math.max(0L, fadeMillis.getAsLong());
    }

    private void run(UUID playerId, Runnable task) {
        run(playerId, task, () -> retire(playerId));
    }

    private void run(UUID playerId, Runnable task, Runnable retired) {
        if (playerId == null || closed) {
            return;
        }
        scheduler.run(playerId, task, retired);
    }

    private static void cancelPendingLocked(State state) {
        if (state.pending != null) {
            state.pending.cancel();
            state.pending = null;
        }
    }

    private static void complete(CompletableFuture<Void> future) {
        if (future != null) {
            future.complete(null);
        }
    }

    private void completeGate(UUID playerId, State state, CompletableFuture<Void> gate) {
        synchronized (state) {
            if (state.gate == gate) {
                state.gate = null;
                state.fading = false;
            }
        }
        gate.complete(null);
        publish(playerId);
    }

    private void startDefault(UUID playerId, State state, long generation, String playlist,
                              DefaultSourceFactory factory) {
        if (closed) {
            return;
        }
        synchronized (state) {
            if (state.generation != generation
                    || state.kind != PlayerMusicSourceState.Kind.DEFAULT
                    || !Objects.equals(state.playlist, playlist)) {
                return;
            }
            state.fading = false;
        }
        DefaultSource source = factory.create();
        boolean accepted;
        synchronized (state) {
            accepted = !closed && state.generation == generation
                    && state.kind == PlayerMusicSourceState.Kind.DEFAULT
                    && Objects.equals(state.playlist, playlist);
            if (accepted) {
                state.source = source;
                state.song = source == null ? null : source.songId();
            }
        }
        if (!accepted) {
            if (source != null) {
                source.stop();
            }
            return;
        }
        engine.fadeIn(playerId);
        publish(playerId);
    }

    private void publish(UUID playerId) {
        if (listeners.isEmpty()) {
            return;
        }
        PlayerMusicSourceState snapshot = snapshot(playerId);
        for (Listener listener : listeners) {
            try {
                listener.onSourceChanged(snapshot);
            } catch (RuntimeException e) {
                if (logger != null) {
                    logger.warning("TofeMusic: default music listener threw: " + e.getMessage());
                }
            }
        }
    }
}
