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
import java.util.concurrent.atomic.AtomicBoolean;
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

    private final PlaybackEngine engine;
    private final PlaybackScheduler scheduler;
    private final ExecutorService executor;
    private final AtomicBoolean tickPending = new AtomicBoolean();
    private final Logger logger = Logger.getLogger("TofeMusic");
    private volatile Thread ownerThread;
    private PlaybackProfiler profiler = PlaybackProfiler.noop();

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
        if (tickPending.compareAndSet(false, true)) {
            executor.execute(() -> {
                tickPending.set(false);
                try {
                    engine.tick();
                } catch (RuntimeException e) {
                    logger.log(Level.SEVERE, "TofeMusic: playback tick failed", e);
                }
            });
        }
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
        try {
            return executor.submit(task).get(SUBMIT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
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

    /** True when the caller already runs on the single playback owner thread. */
    public boolean isOwnerThread() {
        return Thread.currentThread() == ownerThread;
    }

    public Optional<PlaybackSession> play(UUID playerId, Song song, LoopPolicy loopPolicy) {
        Optional<PlaybackSession> result = submit(() -> engine.play(playerId, song, loopPolicy));
        return result == null ? Optional.empty() : result;
    }

    public CompletableFuture<PlaybackSession> playAsync(UUID playerId, Song song, LoopPolicy loopPolicy) {
        return submitAsync(() -> engine.play(playerId, song, loopPolicy).orElse(null));
    }

    public CompletableFuture<PlaybackSession> pauseAsync(UUID playerId) {
        return submitAsync(() -> engine.pause(playerId).orElse(null));
    }

    public CompletableFuture<PlaybackSession> resumeAsync(UUID playerId) {
        return submitAsync(() -> engine.resume(playerId).orElse(null));
    }

    public CompletableFuture<PlaybackSession> stopAsync(UUID playerId) {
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
        Optional<PlaybackSession> result = submit(() -> engine.stop(playerId));
        return result == null ? Optional.empty() : result;
    }

    public void stopAll() {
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
