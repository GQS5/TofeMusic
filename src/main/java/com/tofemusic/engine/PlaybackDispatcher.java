package com.tofemusic.engine;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.engine.debug.PlaybackProfiler;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.Song;
import com.tofemusic.platform.PlatformScheduler;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Single owner of all playback state. Every engine mutation (play/pause/resume/
 * stop and the tick loop itself) is serialized onto one dedicated thread, so
 * command threads and scheduler callbacks can never mutate sessions
 * concurrently. Callers either block briefly on {@link #submit(Callable)} or
 * react to {@link #submitAsync(Callable)}.
 */
public final class PlaybackDispatcher {

    private static final long SUBMIT_TIMEOUT_SECONDS = 5;

    /** How long {@link #submit} waits; package-private so tests can shorten it. */
    volatile long submitTimeoutMillis = TimeUnit.SECONDS.toMillis(SUBMIT_TIMEOUT_SECONDS);

    private final PlaybackEngine engine;
    private final PlaybackScheduler scheduler;
    private final ExecutorService executor;
    private final AtomicBoolean tickPending = new AtomicBoolean();
    private final Logger logger = Logger.getLogger("TofeMusic");
    private volatile Thread ownerThread;
    private PlaybackProfiler profiler = PlaybackProfiler.noop();

    /**
     * Per-player request ordering. Every request that can start or stop a
     * player's playback takes a ticket when it is <em>called</em>; a start that
     * reaches the owner thread later (after an asynchronous song load) only runs
     * while its ticket is still the player's newest. Tickets come from one
     * global counter, so a ticket is never reused, even after {@link #forget}.
     */
    private final AtomicLong ticketCounter = new AtomicLong();
    private final ConcurrentHashMap<UUID, Long> latestTicket = new ConcurrentHashMap<>();

    /** The outcome of a ticketed start. */
    public record StartResult(PlaybackSession session, boolean superseded) {
        public static StartResult started(PlaybackSession session) {
            return new StartResult(session, false);
        }

        static StartResult failed() {
            return new StartResult(null, false);
        }

        static StartResult supersededResult() {
            return new StartResult(null, true);
        }
    }

    public PlaybackDispatcher(PlaybackEngine engine, PlatformScheduler platform, long periodTicks) {
        this.engine = engine;
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "TofeMusic-Playback");
            thread.setDaemon(true);
            ownerThread = thread;
            return thread;
        });
        this.scheduler = new PlaybackScheduler(platform, this::submitTick, periodTicks);
    }

    public void setProfiler(PlaybackProfiler profiler) {
        this.profiler = profiler == null ? PlaybackProfiler.noop() : profiler;
    }

    public void start() {
        engine.start();
        scheduler.start();
    }

    public void shutdown() {
        scheduler.stop();
        for (UUID playerId : latestTicket.keySet()) {
            invalidate(playerId);
        }
        try {
            executor.submit(() -> {
                engine.stopAll();
                return null;
            }).get(SUBMIT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception e) {
            logger.log(Level.WARNING, "TofeMusic: could not stop sessions cleanly during shutdown", e);
        }
        executor.shutdownNow();
    }

    void submitTick() {
        profiler.markTickScheduled();
        if (!tickPending.compareAndSet(false, true)) {
            // The engine is still working on the previous tick. Nothing is
            // lost: the next executed tick computes its delta from the last
            // tick's timestamp, so the skipped period is covered then.
            profiler.markTickCoalesced();
            return;
        }
        executor.execute(() -> {
            tickPending.set(false);
            try {
                engine.tick();
            } catch (RuntimeException e) {
                logger.log(Level.SEVERE, "TofeMusic: playback tick failed", e);
            }
        });
    }

    public <T> T submit(Callable<T> task) {
        if (Thread.currentThread() == ownerThread) {
            // Re-entrant call from an owner-thread callback (e.g. a playlist
            // pause/resume thenApply). Executing inline is safe because we are
            // already serialized on the owner thread; queueing would deadlock.
            try {
                return task.call();
            } catch (Exception e) {
                logger.log(Level.WARNING, "TofeMusic: re-entrant playback engine task failed", e);
                return null;
            }
        }
        java.util.concurrent.Future<T> future;
        try {
            future = executor.submit(task);
        } catch (java.util.concurrent.RejectedExecutionException e) {
            logger.log(Level.WARNING, "TofeMusic: playback engine is shut down; task not run");
            return null;
        }
        try {
            return future.get(submitTimeoutMillis, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            // The caller is told the task failed, so it must not run later
            // (a "failed" play that starts anyway). A task already running
            // cannot be withdrawn; that is logged distinctly (R-16).
            boolean withdrawn = future.cancel(false);
            logger.log(Level.WARNING, withdrawn
                    ? "TofeMusic: playback engine busy; task withdrawn after " + submitTimeoutMillis + " ms"
                    : "TofeMusic: playback engine task exceeded " + submitTimeoutMillis
                            + " ms and is still running; its result is not reported to the caller");
            return null;
        } catch (InterruptedException e) {
            future.cancel(false);
            Thread.currentThread().interrupt();
            logger.log(Level.WARNING, "TofeMusic: interrupted while waiting for playback engine");
            return null;
        } catch (Exception e) {
            logger.log(Level.WARNING, "TofeMusic: playback engine task failed", e);
            return null;
        }
    }

    public <T> CompletableFuture<T> submitAsync(Callable<T> task) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return task.call();
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, executor);
    }

    public void execute(Runnable task) {
        executor.execute(task);
    }

    /**
     * Registers a new start or stop request for the player and returns its
     * ticket. Any request registered earlier for the same player becomes
     * obsolete: its start will not run.
     */
    public long beginRequest(UUID playerId) {
        long ticket = ticketCounter.incrementAndGet();
        if (playerId != null) {
            latestTicket.put(playerId, ticket);
        }
        return ticket;
    }

    /**
     * Makes every pending start of the player obsolete (a stop request). Only
     * an existing ticket is bumped: a player without one has no pending
     * ticketed start, and stops must not grow the table for players that
     * never played (or already left).
     */
    private void invalidate(UUID playerId) {
        if (playerId != null) {
            latestTicket.computeIfPresent(playerId, (id, old) -> ticketCounter.incrementAndGet());
        }
    }

    /** The player's newest request ticket, or 0 when none is recorded. */
    public long currentRequest(UUID playerId) {
        Long ticket = playerId == null ? null : latestTicket.get(playerId);
        return ticket == null ? 0L : ticket;
    }

    private boolean isCurrent(UUID playerId, long ticket) {
        return currentRequest(playerId) == ticket;
    }

    /** Drops the player's ticket (the player left): every pending start becomes obsolete. */
    public void forget(UUID playerId) {
        if (playerId != null) {
            latestTicket.remove(playerId);
        }
    }

    /**
     * Starts playback on the owner thread only if {@code ticket} is still the
     * player's newest request; otherwise nothing starts and the result says
     * the request was superseded.
     */
    public CompletableFuture<StartResult> playTicketAsync(UUID playerId, Song song, LoopPolicy loopPolicy,
                                                         double startTick, long ticket) {
        return playTicketAsync(playerId, song, loopPolicy, startTick, ticket, null);
    }

    /** Like {@link #playTicketAsync(UUID, Song, LoopPolicy, double, long)} with a fixed session speed. */
    public CompletableFuture<StartResult> playTicketAsync(UUID playerId, Song song, LoopPolicy loopPolicy,
                                                         double startTick, long ticket, Double speedOverride) {
        return submitAsync(() -> {
            if (!isCurrent(playerId, ticket)) {
                return StartResult.supersededResult();
            }
            return engine.playAt(playerId, song, loopPolicy, startTick, speedOverride)
                    .map(StartResult::started).orElseGet(StartResult::failed);
        });
    }

    /**
     * Stops the player's playback only if no newer request was made since
     * {@code ticket} was current (for example a delayed stop after a fade).
     */
    public CompletableFuture<PlaybackSession> stopIfCurrentAsync(UUID playerId, long ticket) {
        return submitAsync(() -> isCurrent(playerId, ticket) ? engine.stop(playerId).orElse(null) : null);
    }

    /**
     * Stops the player's playback only while the given session is the one
     * playing. Never affects a newer session or a pending newer request.
     */
    public CompletableFuture<PlaybackSession> stopSessionAsync(UUID playerId, UUID sessionId) {
        return submitAsync(() -> {
            Optional<PlaybackSession> current = engine.getSession(playerId);
            if (current.isEmpty() || sessionId == null || !sessionId.equals(current.get().getId())) {
                return null;
            }
            return engine.stop(playerId).orElse(null);
        });
    }

    /** True when the caller already runs on the single playback owner thread. */
    public boolean isOwnerThread() {
        return Thread.currentThread() == ownerThread;
    }

    public Optional<PlaybackSession> play(UUID playerId, Song song, LoopPolicy loopPolicy) {
        beginRequest(playerId);
        Optional<PlaybackSession> result = submit(() -> engine.play(playerId, song, loopPolicy));
        return result == null ? Optional.empty() : result;
    }

    public CompletableFuture<PlaybackSession> playAsync(UUID playerId, Song song, LoopPolicy loopPolicy) {
        long ticket = beginRequest(playerId);
        return playTicketAsync(playerId, song, loopPolicy, 0.0, ticket).thenApply(StartResult::session);
    }

    public Optional<PlaybackSession> playAt(UUID playerId, Song song, LoopPolicy loopPolicy, double startTick) {
        beginRequest(playerId);
        Optional<PlaybackSession> result = submit(() -> engine.playAt(playerId, song, loopPolicy, startTick));
        return result == null ? Optional.empty() : result;
    }

    public CompletableFuture<PlaybackSession> playAtAsync(UUID playerId, Song song, LoopPolicy loopPolicy,
                                                          double startTick) {
        long ticket = beginRequest(playerId);
        return playTicketAsync(playerId, song, loopPolicy, startTick, ticket).thenApply(StartResult::session);
    }

    public CompletableFuture<PlaybackSession> pauseAsync(UUID playerId) {
        return submitAsync(() -> engine.pause(playerId).orElse(null));
    }

    public CompletableFuture<PlaybackSession> resumeAsync(UUID playerId) {
        return submitAsync(() -> engine.resume(playerId).orElse(null));
    }

    public CompletableFuture<PlaybackSession> stopAsync(UUID playerId) {
        invalidate(playerId);
        return submitAsync(() -> engine.stop(playerId).orElse(null));
    }

    public Optional<PlaybackSession> pause(UUID playerId) {
        Optional<PlaybackSession> result = submit(() -> engine.pause(playerId));
        return result == null ? Optional.empty() : result;
    }

    public Optional<PlaybackSession> resume(UUID playerId) {
        Optional<PlaybackSession> result = submit(() -> engine.resume(playerId));
        return result == null ? Optional.empty() : result;
    }

    public Optional<PlaybackSession> stop(UUID playerId) {
        invalidate(playerId);
        Optional<PlaybackSession> result = submit(() -> engine.stop(playerId));
        return result == null ? Optional.empty() : result;
    }

    public void stopAll() {
        for (UUID playerId : latestTicket.keySet()) {
            invalidate(playerId);
        }
        submit(() -> {
            engine.stopAll();
            return null;
        });
    }

    /**
     * Advances every session by a fixed amount of song time on the owner
     * thread. Deterministic test seam: wall-clock ticks are driven by the
     * scheduler in production, but tests (and potential dev commands) can step
     * playback by an exact number of seconds.
     */
    public void advance(double seconds) {
        submit(() -> {
            engine.advanceAll(seconds);
            return null;
        });
    }

    public Optional<PlaybackSession> getSession(UUID playerId) {
        Optional<PlaybackSession> result = submit(() -> engine.getSession(playerId));
        return result == null ? Optional.empty() : result;
    }

    /**
     * Non-blocking read of the current session; the future completes on the
     * playback owner thread. Safe to call from the server's main/global thread
     * (e.g. the GUI ticker or overlay), which {@link #getSession(UUID)} is not.
     */
    public CompletableFuture<Optional<PlaybackSession>> getSessionAsync(UUID playerId) {
        return submitAsync(() -> engine.getSession(playerId));
    }

    public Set<UUID> activePlayers() {
        Set<UUID> result = submit(engine::activePlayers);
        return result == null ? Set.of() : result;
    }

    public int activeSessionCount() {
        Integer count = submit(engine::activeSessionCount);
        return count == null ? 0 : count;
    }

    public long totalNotesPlayed() {
        Long count = submit(() -> engine.metrics().notesPlayed());
        return count == null ? 0L : count;
    }

    public void addListener(PlaybackListener listener) {
        engine.addListener(listener);
    }

    public void removeListener(PlaybackListener listener) {
        engine.removeListener(listener);
    }
}
