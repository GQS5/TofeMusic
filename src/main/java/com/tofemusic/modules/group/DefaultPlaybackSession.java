package com.tofemusic.modules.group;

import com.tofemusic.core.engine.MusicEngineService;
import com.tofemusic.model.RepeatMode;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * One player's sequential default-playlist source: owns the playlist cursor,
 * the repeat rule and the current engine session id.
 *
 * <p>The session is driven by the engine's finish callbacks. Every start
 * carries a generation, so a receipt that arrives after the session advanced,
 * stopped or was replaced is discarded. A track the engine rejects is reported
 * explicitly and the session tries the next one; after every song failed once
 * the source ends instead of looping forever.</p>
 *
 * <p>Thread-safe: state is guarded by one monitor, engine calls are made
 * outside it, and {@link #stop()} completes only after the engine session is
 * gone (a region may start after that future completes, never before).</p>
 */
final class DefaultPlaybackSession implements MusicTransitionCoordinator.DefaultSource {

    private final UUID playerId;
    private final String playlistName;
    private final List<String> songs;
    private final MusicEngineService engine;
    private final Logger logger;
    private final Consumer<String> problemReporter;
    private final Consumer<DefaultPlaybackSession> endedCallback;
    private final Object lock = new Object();

    private RepeatMode repeat;
    private int index;
    private long generation;
    private boolean active;
    private String currentSong;
    private UUID engineSessionId;
    private CompletableFuture<MusicEngineService.Receipt> pendingStart =
            CompletableFuture.completedFuture(null);
    private int failedAttempts;
    private String lastError;

    DefaultPlaybackSession(UUID playerId, String playlistName, List<String> songs, RepeatMode repeat,
                           MusicEngineService engine, Logger logger,
                           Consumer<String> problemReporter,
                           Consumer<DefaultPlaybackSession> endedCallback) {
        this.playerId = Objects.requireNonNull(playerId, "playerId");
        this.playlistName = playlistName == null ? "" : playlistName;
        this.songs = songs == null ? List.of() : List.copyOf(songs);
        this.repeat = repeat == null ? RepeatMode.ALL : repeat;
        this.engine = Objects.requireNonNull(engine, "engine");
        this.logger = logger;
        this.problemReporter = problemReporter == null ? ignored -> {
        } : problemReporter;
        this.endedCallback = endedCallback == null ? ignored -> {
        } : endedCallback;
    }

    /** Starts the playlist from its first song. */
    void start() {
        String song;
        long expectedGeneration;
        synchronized (lock) {
            if (active || songs.isEmpty()) {
                return;
            }
            active = true;
            index = 0;
            failedAttempts = 0;
            generation++;
            expectedGeneration = generation;
            currentSong = songs.get(index);
            engineSessionId = null;
            song = currentSong;
        }
        play(song, expectedGeneration);
    }

    void setRepeat(RepeatMode mode) {
        synchronized (lock) {
            repeat = mode == null ? RepeatMode.ALL : mode;
        }
    }

    // ------------------------------------------------------------------
    // Engine events
    // ------------------------------------------------------------------

    /** The engine finished the given session: advance this player's playlist. */
    void handleFinish(UUID finishedSessionId) {
        String song;
        long expectedGeneration = 0L;
        synchronized (lock) {
            if (!active || engineSessionId == null || !engineSessionId.equals(finishedSessionId)) {
                return;
            }
            engineSessionId = null;
            advanceOnFinishLocked();
            if (!active) {
                song = null;
            } else {
                generation++;
                expectedGeneration = generation;
                song = currentSong;
            }
        }
        if (song != null) {
            play(song, expectedGeneration);
        } else {
            endedCallback.accept(this);
        }
    }

    /**
     * The engine stopped the given session from outside (region takeover,
     * quit): this source is no longer playing.
     */
    void handleEngineStop(UUID stoppedSessionId) {
        boolean ended = false;
        synchronized (lock) {
            if (engineSessionId != null && engineSessionId.equals(stoppedSessionId)) {
                engineSessionId = null;
                if (active) {
                    active = false;
                    currentSong = null;
                    generation++;
                    ended = true;
                }
            }
        }
        if (ended) {
            endedCallback.accept(this);
        }
    }

    // ------------------------------------------------------------------
    // DefaultSource
    // ------------------------------------------------------------------

    @Override
    public String playlistName() {
        return playlistName;
    }

    @Override
    public String songId() {
        synchronized (lock) {
            return currentSong;
        }
    }

    @Override
    public boolean isActive() {
        synchronized (lock) {
            return active;
        }
    }

    @Override
    public CompletableFuture<Void> stop() {
        synchronized (lock) {
            active = false;
            generation++;
            currentSong = null;
            engineSessionId = null;
        }
        // Stop now: the engine stop also cancels a pending default start, and
        // a region start requested after this call is never affected (a stop
        // deferred until the pending start landed could silence it).
        return engine.stop(playerId).thenApply(ignored -> null);
    }

    String lastError() {
        synchronized (lock) {
            return lastError;
        }
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private void play(String song, long expectedGeneration) {
        CompletableFuture<MusicEngineService.Receipt> placeholder = new CompletableFuture<>();
        synchronized (lock) {
            if (!active || generation != expectedGeneration || song == null) {
                return;
            }
            engineSessionId = null;
            pendingStart = placeholder;
        }
        CompletableFuture<MusicEngineService.Receipt> actual;
        try {
            actual = engine.playAt(playerId, song, MusicEngineService.PlaybackOptions.managed(), 0.0);
        } catch (RuntimeException e) {
            actual = CompletableFuture.failedFuture(e);
        }
        actual.whenComplete((receipt, error) -> {
            if (error != null) {
                placeholder.completeExceptionally(error);
            } else {
                placeholder.complete(receipt);
            }
        });
        placeholder.whenComplete((receipt, error) -> handleStartResult(song, expectedGeneration,
                placeholder, receipt, error));
    }

    private void handleStartResult(String song, long expectedGeneration,
                                   CompletableFuture<MusicEngineService.Receipt> placeholder,
                                   MusicEngineService.Receipt receipt, Throwable error) {
        String next = null;
        long nextGeneration = 0;
        String problem = null;
        boolean ended = false;
        synchronized (lock) {
            if (generation != expectedGeneration || pendingStart != placeholder) {
                if (receipt instanceof MusicEngineService.Started orphan) {
                    // Obsolete start that still began: stop exactly that session.
                    engine.stopSession(playerId, orphan.sessionId());
                }
                return;
            }
            if (receipt instanceof MusicEngineService.Started started) {
                engineSessionId = started.sessionId();
                currentSong = song;
                failedAttempts = 0;
                return;
            }
            if (receipt instanceof MusicEngineService.Superseded) {
                // Another owner started or stopped this player's music after
                // this request: the default source yields instead of retrying.
                engineSessionId = null;
                active = false;
                currentSong = null;
                return;
            }
            engineSessionId = null;
            lastError = error != null
                    ? (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage())
                    : String.valueOf(receipt);
            problem = "track '" + song + "' in default playlist '" + playlistName
                    + "' could not be played: " + lastError;
            failedAttempts++;
            if (advanceAfterFailureLocked()) {
                generation++;
                next = currentSong;
                nextGeneration = generation;
            } else {
                active = false;
                currentSong = null;
                ended = true;
            }
        }
        if (problem != null) {
            problemReporter.accept(problem);
            if (logger != null) {
                logger.warning("TofeMusic: " + problem);
            }
        }
        if (next != null) {
            play(next, nextGeneration);
        } else if (ended) {
            endedCallback.accept(this);
        }
    }

    /** Moves to the next candidate after a rejected track; false when the source ends. */
    private boolean advanceAfterFailureLocked() {
        if (songs.isEmpty() || failedAttempts >= songs.size()) {
            return false;
        }
        if (repeat == RepeatMode.ALL) {
            index = (index + 1) % songs.size();
        } else {
            index++;
            if (index >= songs.size()) {
                if (repeat == RepeatMode.ONE) {
                    index = 0; // Repeat ONE still tries every other track once.
                } else {
                    return false;
                }
            }
        }
        currentSong = songs.get(index);
        return true;
    }

    private void advanceOnFinishLocked() {
        if (songs.isEmpty()) {
            active = false;
            currentSong = null;
            return;
        }
        switch (repeat) {
            case ONE -> currentSong = songs.get(index);
            case ALL -> {
                index = (index + 1) % songs.size();
                currentSong = songs.get(index);
            }
            case NONE -> {
                index++;
                if (index >= songs.size()) {
                    active = false;
                    currentSong = null;
                } else {
                    currentSong = songs.get(index);
                }
            }
        }
    }
}
