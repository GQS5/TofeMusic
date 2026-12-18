package com.tofemusic.modules.group;

import com.tofemusic.core.engine.MusicEngineService;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.TempoMap;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The SYNC region session: one shared timeline for every participant.
 *
 * <h2>Timeline</h2>
 * The session itself is the clock: it owns the playlist cursor, the current
 * song and its start time. Each participant hears it through their own engine
 * session, started at the shared position (a joining listener seeks into the
 * song instead of restarting it). Finish callbacks only <em>trigger</em> the
 * next song; the session decides, and a per-song generation makes every
 * callback from an old song or old session a no-op.
 *
 * <h2>Locking</h2>
 * One lock per session. Inside it there is only in-memory state and
 * non-blocking engine submissions; callbacks and Bukkit work always run
 * outside it. Every engine start is recorded as the participant's pending
 * future, so a player's exit waits for it before stopping their audio - no
 * ghost session can outlive the exit.
 */
public final class SyncRegionSession implements GroupPlaybackSession {

    private final String regionName;
    private final MusicEngineService engine;
    private final Logger logger;
    private final LongSupplier nanoClock;
    private final Object lock = new Object();

    private final Map<UUID, Participant> participants = new LinkedHashMap<>();
    private GroupQueue queue = new GroupQueue(List.of());
    private RepeatMode repeat;
    private long generation;
    private boolean active;
    /** Set by {@link #closeIfEmpty} or shutdown; a closed session accepts nobody. */
    private boolean closed;
    private String currentSong;
    private long songStartedNanos;
    /**
     * False until the current song's first engine start succeeded. The shared
     * clock is anchored then, not when the start was requested, so the song
     * load does not count as elapsed playback.
     */
    private boolean anchored;
    private TempoMap tempoMap = TempoMap.constant(10.0);
    private String lastError;
    /** Songs that failed to start in a row; reset by any successful start (R-18). */
    private int consecutiveFailures;

    private static final class Participant {
        private UUID engineSessionId;
        private CompletableFuture<MusicEngineService.Receipt> pendingStart =
                CompletableFuture.completedFuture(null);
    }

    public SyncRegionSession(String regionName, RepeatMode repeat, MusicEngineService engine,
                             Logger logger) {
        this(regionName, repeat, engine, logger, System::nanoTime);
    }

    SyncRegionSession(String regionName, RepeatMode repeat, MusicEngineService engine,
                      Logger logger, LongSupplier nanoClock) {
        this.regionName = regionName;
        this.repeat = repeat == null ? RepeatMode.NONE : repeat;
        this.engine = engine;
        this.logger = logger;
        this.nanoClock = nanoClock;
    }

    // ------------------------------------------------------------------
    // Membership
    // ------------------------------------------------------------------

    /**
     * Adds one participant. When the session is idle it starts the shared
     * timeline from the first song; otherwise the participant joins the song
     * already playing at its current position.
     *
     * @return false when the session already closed (see {@link #closeIfEmpty});
     *         the caller must use a new session instead
     */
    public boolean enter(UUID playerId, List<String> songs) {
        String song = null;
        double startTick = 0;
        long startGeneration = 0;
        boolean startAll = false;
        synchronized (lock) {
            if (closed) {
                return false;
            }
            if (participants.containsKey(playerId)) {
                return true;
            }
            participants.put(playerId, new Participant());
            if (!active) {
                consecutiveFailures = 0;
                if (songs != null && !songs.isEmpty()) {
                    queue = new GroupQueue(songs);
                } else {
                    queue.reset();
                }
                if (queue.isEmpty()) {
                    return true;
                }
                active = true;
                generation++;
                startGeneration = generation;
                currentSong = queue.current();
                songStartedNanos = nanoClock.getAsLong();
                anchored = false;
                tempoMap = tempoFor(currentSong);
                song = currentSong;
                startAll = true;
            } else {
                song = currentSong;
                startTick = currentTickLocked();
                startGeneration = generation;
            }
        }
        if (startAll) {
            startForAll(song, 0);
        } else if (song != null) {
            startFor(playerId, song, startTick, startGeneration);
        }
        return true;
    }

    /** True once the last participant left or the session shut down. */
    public boolean isClosed() {
        synchronized (lock) {
            return closed;
        }
    }

    /**
     * Closes the session if nobody is in it, atomically with respect to
     * {@link #enter}: either an entrant got in first (and the session stays
     * open) or the session closes and every later entrant is refused. The
     * owner removes a closed session from its registry.
     */
    public boolean closeIfEmpty() {
        synchronized (lock) {
            if (participants.isEmpty()) {
                closed = true;
            }
            return closed;
        }
    }

    /**
     * Removes one participant. The shared timeline keeps running while anyone
     * remains; when the last participant leaves the session stops completely
     * (no silent background playback, no saved position). The returned future
     * completes after this player's engine session is gone.
     */
    public CompletableFuture<Void> exit(UUID playerId) {
        Participant removed;
        boolean last;
        synchronized (lock) {
            removed = participants.remove(playerId);
            if (removed == null) {
                return CompletableFuture.completedFuture(null);
            }
            last = participants.isEmpty();
            if (last) {
                active = false;
                currentSong = null;
                generation++;
            }
        }
        // Stop now: the engine stop also cancels this player's pending start,
        // so no start can land after the exit, and a later region's start
        // (issued after this call) is never affected.
        return engine.stop(playerId).thenApply(ignored -> null);
    }

    // ------------------------------------------------------------------
    // Controls
    // ------------------------------------------------------------------

    /** Manually moves to the next song (Repeat ALL wraps). */
    public boolean next() {
        return move(true);
    }

    /** Manually moves back; at the first song it restarts it. */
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
            clearParticipantsLocked();
            if (song == null) {
                active = false;
                currentSong = null;
            } else {
                currentSong = song;
                songStartedNanos = nanoClock.getAsLong();
                anchored = false;
                tempoMap = tempoFor(song);
            }
        }
        if (song != null) {
            startForAll(song, 0);
        } else {
            stopAllParticipants();
        }
        return true;
    }

    public void setRepeat(RepeatMode mode) {
        synchronized (lock) {
            repeat = mode == null ? RepeatMode.NONE : mode;
        }
    }

    /** A new playlist was assigned: restarts the shared timeline for everyone inside. */
    public void restart(List<String> songs) {
        String song = null;
        synchronized (lock) {
            consecutiveFailures = 0;
            queue = new GroupQueue(songs == null ? List.of() : songs);
            generation++;
            clearParticipantsLocked();
            if (queue.isEmpty() || participants.isEmpty()) {
                active = false;
                currentSong = null;
            } else {
                active = true;
                currentSong = queue.current();
                songStartedNanos = nanoClock.getAsLong();
                anchored = false;
                tempoMap = tempoFor(currentSong);
                song = currentSong;
            }
        }
        if (song != null) {
            startForAll(song, 0);
        } else {
            stopAllParticipants();
        }
    }

    /** One participant's song ended: advance the shared timeline exactly once. */
    public void handleFinish(UUID engineSessionId) {
        String song;
        synchronized (lock) {
            if (!active || !ownsLocked(engineSessionId)) {
                return;
            }
            song = queue.onFinished(repeat);
            generation++;
            clearParticipantsLocked();
            if (song == null) {
                active = false;
                currentSong = null;
            } else {
                currentSong = song;
                songStartedNanos = nanoClock.getAsLong();
                anchored = false;
                tempoMap = tempoFor(song);
            }
        }
        if (song != null) {
            startForAll(song, 0);
        } else {
            stopAllParticipants();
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
        return GroupSessionKind.SYNC;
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
            return elapsedSecondsLocked();
        }
    }

    @Override
    public List<UUID> participants() {
        synchronized (lock) {
            return List.copyOf(participants.keySet());
        }
    }

    @Override
    public boolean owns(UUID engineSessionId) {
        synchronized (lock) {
            return ownsLocked(engineSessionId);
        }
    }

    @Override
    public GroupStatus status(GroupRegion region) {
        String song;
        double position;
        List<UUID> members;
        String error;
        RepeatMode mode;
        boolean running;
        synchronized (lock) {
            song = currentSong;
            position = elapsedSecondsLocked();
            members = List.copyOf(participants.keySet());
            error = lastError;
            mode = repeat;
            running = active;
        }
        return new GroupStatus(region.name(), region.mode(), region.playlist(), mode, running,
                song, position, members, queueSize(), error);
    }

    @Override
    public void shutdown() {
        List<UUID> started;
        synchronized (lock) {
            closed = true;
            active = false;
            currentSong = null;
            generation++;
            // Every participant, including those whose start is still pending:
            // the engine stop cancels a pending start as well.
            started = List.copyOf(participants.keySet());
            participants.clear();
        }
        for (UUID playerId : started) {
            engine.stop(playerId);
        }
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private int queueSize() {
        synchronized (lock) {
            return queue.size();
        }
    }

    private double elapsedSecondsLocked() {
        if (!active || !anchored) {
            return 0.0;
        }
        return Math.max(0.0, (nanoClock.getAsLong() - songStartedNanos) / 1_000_000_000.0);
    }

    private double currentTickLocked() {
        return tempoMap.advance(0.0, elapsedSecondsLocked());
    }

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

    private boolean ownsLocked(UUID engineSessionId) {
        if (engineSessionId == null) {
            return false;
        }
        for (Participant participant : participants.values()) {
            if (engineSessionId.equals(participant.engineSessionId)) {
                return true;
            }
        }
        return false;
    }

    private void clearParticipantsLocked() {
        for (Participant participant : participants.values()) {
            participant.engineSessionId = null;
        }
    }

    private void startForAll(String song, double startTick) {
        List<UUID> targets;
        long expectedGeneration;
        synchronized (lock) {
            targets = List.copyOf(participants.keySet());
            expectedGeneration = generation;
        }
        for (UUID playerId : targets) {
            startFor(playerId, song, startTick, expectedGeneration);
        }
    }

    private void startFor(UUID playerId, String song, double startTick, long expectedGeneration) {
        CompletableFuture<MusicEngineService.Receipt> future;
        synchronized (lock) {
            if (expectedGeneration != generation) {
                return;
            }
            Participant participant = participants.get(playerId);
            if (participant == null) {
                return;
            }
            future = engine.playAt(playerId, song, MusicEngineService.PlaybackOptions.managed(),
                    Math.max(0.0, startTick));
            participant.pendingStart = future;
        }
        future.whenComplete((receipt, error) -> {
            String[] skipTo = new String[1];
            boolean[] ended = new boolean[1];
            synchronized (lock) {
                if (expectedGeneration != generation) {
                    stopOrphan(playerId, receipt);
                    return;
                }
                Participant participant = participants.get(playerId);
                if (participant == null || participant.pendingStart != future) {
                    stopOrphan(playerId, receipt);
                    return;
                }
                if (receipt instanceof MusicEngineService.Started started) {
                    participant.engineSessionId = started.sessionId();
                    consecutiveFailures = 0;
                    if (!anchored) {
                        // The song is loaded and audible now: start the shared
                        // clock here and use the song's real tempo map.
                        anchored = true;
                        songStartedNanos = nanoClock.getAsLong();
                        tempoMap = tempoFor(song);
                    }
                } else if (receipt instanceof MusicEngineService.Superseded) {
                    // A newer play or stop for this player won; not an error.
                    participant.engineSessionId = null;
                } else {
                    participant.engineSessionId = null;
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
                        clearParticipantsLocked();
                        if (skip == null) {
                            active = false;
                            currentSong = null;
                            ended[0] = true;
                        } else {
                            currentSong = skip;
                            songStartedNanos = nanoClock.getAsLong();
                            anchored = false;
                            tempoMap = tempoFor(skip);
                            skipTo[0] = skip;
                        }
                    }
                }
            }
            if (skipTo[0] != null) {
                startForAll(skipTo[0], 0);
            } else if (ended[0]) {
                stopAllParticipants();
            }
        });
    }

    private void stopAllParticipants() {
        List<UUID> targets;
        synchronized (lock) {
            targets = List.copyOf(participants.keySet());
        }
        for (UUID playerId : targets) {
            engine.stop(playerId);
        }
    }
}
