package com.tofemusic.modules.group;

import com.tofemusic.core.engine.MusicEngineService;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.TempoMap;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * ON_ENTRY: one player's independent timeline inside a region. Every entrant
 * gets a fresh instance that starts the region playlist from its beginning;
 * leaving shuts down only this instance. Other players' sessions are never
 * touched.
 */
public final class OnEntryPlayerSession implements GroupPlaybackSession {

    private final String regionName;
    private final UUID playerId;
    private final MusicEngineService engine;
    private final Logger logger;
    private final Object lock = new Object();

    private GroupQueue queue = new GroupQueue(List.of());
    private RepeatMode repeat;
    private long generation;
    private boolean active;
    private String currentSong;
    private long songStartedNanos;
    private TempoMap tempoMap = TempoMap.constant(10.0);
    private UUID engineSessionId;
    private CompletableFuture<MusicEngineService.Receipt> pendingStart =
            CompletableFuture.completedFuture(null);
    private String lastError;
    /** Songs that failed to start in a row; reset by any successful start (R-18). */
    private int consecutiveFailures;

    public OnEntryPlayerSession(String regionName, UUID playerId, RepeatMode repeat,
                                MusicEngineService engine, Logger logger) {
        this.regionName = regionName;
        this.playerId = playerId;
        this.repeat = repeat == null ? RepeatMode.NONE : repeat;
        this.engine = engine;
        this.logger = logger;
    }

    /** Starts the playlist from its beginning. */
    public void start(List<String> songs) {
        startOrRestart(songs);
    }

    /** A new playlist was assigned: restarts this player's timeline from the beginning. */
    public void restart(List<String> songs) {
        startOrRestart(songs);
    }

    private void startOrRestart(List<String> songs) {
        String song;
        synchronized (lock) {
            consecutiveFailures = 0;
            queue = new GroupQueue(songs == null ? List.of() : songs);
            generation++;
            if (queue.isEmpty()) {
                active = false;
                currentSong = null;
                return;
            }
            active = true;
            currentSong = queue.current();
            songStartedNanos = System.nanoTime();
            tempoMap = tempoFor(currentSong);
            song = currentSong;
        }
        startFor(song);
    }

    public void setRepeat(RepeatMode mode) {
        synchronized (lock) {
            repeat = mode == null ? RepeatMode.NONE : mode;
        }
    }

    /** Manual skip within this player's timeline. */
    public boolean next() {
        return move(true);
    }

    /** Manual back within this player's timeline. */
    public boolean previous() {
        return move(false);
    }

    private boolean move(boolean forward) {
        String song;
        synchronized (lock) {
            if (!active) {
                return false;
            }
            song = forward ? queue.next(repeat) : queue.previous(repeat);
            generation++;
            engineSessionId = null;
            if (song == null) {
                active = false;
                currentSong = null;
            } else {
                currentSong = song;
                songStartedNanos = System.nanoTime();
            }
        }
        if (song != null) {
            startFor(song);
        } else {
            engine.stop(playerId);
        }
        return true;
    }

    /** This player's song ended: advance only their timeline. */
    public void handleFinish(UUID finishedSessionId) {
        String song;
        synchronized (lock) {
            if (!active || engineSessionId == null || !engineSessionId.equals(finishedSessionId)) {
                return;
            }
            song = queue.onFinished(repeat);
            generation++;
            engineSessionId = null;
            if (song == null) {
                active = false;
                currentSong = null;
            } else {
                currentSong = song;
                songStartedNanos = System.nanoTime();
                tempoMap = tempoFor(song);
            }
        }
        if (song != null) {
            startFor(song);
        } else {
            engine.stop(playerId);
        }
    }

    // ------------------------------------------------------------------
    // GroupPlaybackSession
    // ------------------------------------------------------------------

    @Override
    public String regionName() {
        return regionName;
    }

    @Override
    public GroupSessionKind kind() {
        return GroupSessionKind.ON_ENTRY;
    }

    @Override
    public long generation() {
        synchronized (lock) {
            return generation;
        }
    }

    @Override
    public boolean isActive() {
        synchronized (lock) {
            return active;
        }
    }

    @Override
    public String currentSong() {
        synchronized (lock) {
            return currentSong;
        }
    }

    @Override
    public double positionSeconds() {
        synchronized (lock) {
            if (!active || songStartedNanos <= 0) {
                return 0.0;
            }
            return Math.max(0.0, (System.nanoTime() - songStartedNanos) / 1_000_000_000.0);
        }
    }

    @Override
    public List<UUID> participants() {
        return List.of(playerId);
    }

    @Override
    public boolean owns(UUID engineSessionId) {
        synchronized (lock) {
            return engineSessionId != null && engineSessionId.equals(this.engineSessionId);
        }
    }

    @Override
    public GroupStatus status(GroupRegion region) {
        String song;
        double position;
        String error;
        RepeatMode mode;
        boolean running;
        synchronized (lock) {
            song = currentSong;
            position = active && songStartedNanos > 0
                    ? Math.max(0.0, (System.nanoTime() - songStartedNanos) / 1_000_000_000.0) : 0.0;
            error = lastError;
            mode = repeat;
            running = active;
        }
        return new GroupStatus(region.name(), region.mode(), region.playlist(), mode, running,
                song, position, List.of(playerId), queue.size(), error);
    }

    @Override
    public void shutdown() {
        stopAndAwait();
    }

    /** Stops the engine session; the future completes when it is gone. */
    CompletableFuture<Void> stopAndAwait() {
        synchronized (lock) {
            active = false;
            currentSong = null;
            engineSessionId = null;
            generation++;
        }
        // The engine stop also cancels a pending start, so nothing this
        // session requested can begin after it ended.
        return engine.stop(playerId).thenApply(ignored -> null);
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    /**
     * A start that became obsolete while it was pending: if the engine still
     * started it, stop exactly that session so nothing plays without an owner.
     * A newer session for the player is never affected.
     */
    private void stopOrphan(UUID playerId, MusicEngineService.Receipt receipt) {
        if (receipt instanceof MusicEngineService.Started orphan) {
            engine.stopSession(playerId, orphan.sessionId());
        }
    }

    private TempoMap tempoFor(String songId) {
        return engine.cachedSong(songId)
                .map(com.tofemusic.model.Song::tempoMap)
                .orElse(TempoMap.constant(10.0));
    }

    private void startFor(String song) {
        CompletableFuture<MusicEngineService.Receipt> future;
        long expectedGeneration;
        synchronized (lock) {
            if (!active || song == null) {
                return;
            }
            expectedGeneration = generation;
            future = engine.playAt(playerId, song, MusicEngineService.PlaybackOptions.managed(), 0.0);
            pendingStart = future;
        }
        future.whenComplete((receipt, error) -> {
            String[] skipTo = new String[1];
            boolean[] ended = new boolean[1];
            synchronized (lock) {
                if (expectedGeneration != generation || pendingStart != future) {
                    stopOrphan(playerId, receipt);
                    return;
                }
                if (receipt instanceof MusicEngineService.Started started) {
                    engineSessionId = started.sessionId();
                    consecutiveFailures = 0;
                } else if (receipt instanceof MusicEngineService.Superseded) {
                    // A newer play or stop for this player won; not an error.
                    engineSessionId = null;
                } else {
                    engineSessionId = null;
                    lastError = error != null
                            ? (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage())
                            : String.valueOf(receipt);
                    logger.log(Level.WARNING, "TofeMusic: region '" + regionName
                            + "' could not play '" + song + "' for " + playerId + ": " + lastError);
                    if (active) {
                        // The track cannot play: move the timeline on instead of
                        // staying "active" on a dead song. Bounded so a playlist
                        // of only broken songs ends instead of looping (R-18).
                        consecutiveFailures++;
                        String skip = consecutiveFailures < Math.max(1, queue.size())
                                ? queue.next(repeat == RepeatMode.ONE ? RepeatMode.NONE : repeat) : null;
                        generation++;
                        if (skip == null) {
                            active = false;
                            currentSong = null;
                            ended[0] = true;
                        } else {
                            currentSong = skip;
                            songStartedNanos = System.nanoTime();
                            tempoMap = tempoFor(skip);
                            skipTo[0] = skip;
                        }
                    }
                }
            }
            if (skipTo[0] != null) {
                startFor(skipTo[0]);
            } else if (ended[0]) {
                engine.stop(playerId);
            }
        });
    }
}
