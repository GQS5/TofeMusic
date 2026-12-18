package com.tofemusic.modules.individual;

import com.tofemusic.favorites.FavoritesAPI;
import com.tofemusic.api.PlaybackListener;
import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.core.engine.MusicEngineService;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistSnapshot;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.stats.PlayerStats;
import com.tofemusic.stats.StatsAPI;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The Individual playback implementation: one independent session per player,
 * each with its own queue, history and engine session.
 *
 * <h2>Threading</h2>
 * <ul>
 *   <li>The session map is a {@link ConcurrentHashMap}; each session guards its
 *       own state with short synchronized blocks.</li>
 *   <li>Engine calls happen <em>outside</em> those locks; callbacks re-enter and
 *       take the lock briefly.</li>
 *   <li>Every async start carries the session generation it was issued for. A
 *       callback from a replaced session (or a superseded action) is dropped, so
 *       it can never modify the session that replaced it.</li>
 *   <li>{@link PlaybackListener} callbacks arrive on the playback owner thread
 *       and only touch in-memory state plus non-blocking engine calls.</li>
 * </ul>
 */
public final class IndividualPlaybackManager implements IndividualPlaybackService, PlaybackListener {

    private final MusicEngineService engine;
    private final SettingsAPI settings;
    private final FavoritesAPI favorites;
    private final StatsAPI stats;
    private final PlaylistAPI playlists;
    private final Logger logger;
    private final Map<UUID, IndividualSession> sessions = new ConcurrentHashMap<>();
    /** Set when the module is disabled: no new playback may start afterwards. */
    private volatile boolean closed;

    public IndividualPlaybackManager(MusicEngineService engine, SettingsAPI settings,
                                     FavoritesAPI favorites, StatsAPI stats, PlaylistAPI playlists,
                                     Logger logger) {
        this.engine = engine;
        this.settings = settings;
        this.favorites = favorites;
        this.stats = stats;
        this.playlists = playlists;
        this.logger = logger;
    }

    // ------------------------------------------------------------------
    // Session control
    // ------------------------------------------------------------------

    @Override
    public CompletableFuture<IndividualResult> play(UUID playerId, String songId) {
        if (closed) {
            return rejected(IndividualResult.Reason.PLAYBACK_FAILED, "individual module is disabled");
        }
        if (playerId == null || songId == null || songId.isBlank()) {
            return rejected(IndividualResult.Reason.INVALID_ARGUMENT, String.valueOf(songId));
        }
        IndividualSession session = sessions.computeIfAbsent(playerId, IndividualSession::new);
        long generation;
        synchronized (session) {
            session.replace(songId);
            generation = session.beginGeneration();
        }
        engine.setRepeat(playerId, settings.getSettings(playerId).repeatMode());
        return start(playerId, session, generation, songId);
    }

    @Override
    public CompletableFuture<IndividualResult> playPlaylist(UUID playerId, String playlistName) {
        if (closed) {
            return rejected(IndividualResult.Reason.PLAYBACK_FAILED, "individual module is disabled");
        }
        if (playerId == null || playlistName == null || playlistName.isBlank()) {
            return rejected(IndividualResult.Reason.INVALID_ARGUMENT, String.valueOf(playlistName));
        }
        return playlists.forPlayer(playerId).show(playlistName).thenCompose(result -> {
            if (!(result instanceof PlaylistResult.Shown(PlaylistSnapshot snapshot))) {
                IndividualResult.Reason reason = result instanceof PlaylistResult.NotFound
                        ? IndividualResult.Reason.PLAYLIST_NOT_FOUND
                        : IndividualResult.Reason.STORAGE_FAILURE;
                return CompletableFuture.completedFuture(
                        new IndividualResult.Rejected(reason, playlistName));
            }
            List<String> songs = snapshot.getEffectiveOrder();
            if (songs.isEmpty()) {
                return CompletableFuture.completedFuture(new IndividualResult.Rejected(
                        IndividualResult.Reason.PLAYLIST_EMPTY, playlistName));
            }
            IndividualSession session = sessions.computeIfAbsent(playerId, IndividualSession::new);
            long generation;
            synchronized (session) {
                session.replace(songs.get(0));
                for (int i = 1; i < songs.size(); i++) {
                    session.enqueue(songs.get(i));
                }
                generation = session.beginGeneration();
            }
            engine.setRepeat(playerId, settings.getSettings(playerId).repeatMode());
            return start(playerId, session, generation, songs.get(0));
        });
    }

    @Override
    public CompletableFuture<IndividualResult> enqueue(UUID playerId, String songId) {
        if (closed) {
            return rejected(IndividualResult.Reason.PLAYBACK_FAILED, "individual module is disabled");
        }
        if (playerId == null || songId == null || songId.isBlank()) {
            return rejected(IndividualResult.Reason.INVALID_ARGUMENT, String.valueOf(songId));
        }
        IndividualSession session = sessions.get(playerId);
        if (session != null) {
            synchronized (session) {
                // Decided under the session lock: a song finishing at the same
                // moment either sees this entry (and plays it next) or has
                // already ended the session (and the song starts now) (R-20).
                if (session.currentSong() != null) {
                    int position = session.enqueue(songId);
                    return CompletableFuture.completedFuture(new IndividualResult.Queued(songId, position));
                }
            }
        }
        return play(playerId, songId);
    }

    @Override
    public CompletableFuture<IndividualResult> stop(UUID playerId) {
        if (playerId == null) {
            return rejected(IndividualResult.Reason.INVALID_ARGUMENT, "player");
        }
        IndividualSession session = sessions.remove(playerId);
        boolean hadSession = false;
        if (session != null) {
            synchronized (session) {
                hadSession = session.currentSong() != null;
                session.beginGeneration();
                session.clear();
            }
        }
        final boolean wasActive = hadSession;
        return engine.stop(playerId).thenApply(stopped -> stopped || wasActive
                ? new IndividualResult.Stopped()
                : new IndividualResult.Rejected(IndividualResult.Reason.NOTHING_PLAYING, "stop"));
    }

    @Override
    public CompletableFuture<IndividualResult> pause(UUID playerId) {
        if (playerId == null) {
            return rejected(IndividualResult.Reason.INVALID_ARGUMENT, "player");
        }
        return engine.pause(playerId).thenApply(paused -> {
            if (!paused) {
                return new IndividualResult.Rejected(IndividualResult.Reason.NOTHING_PLAYING, "pause");
            }
            updateState(playerId, PlaybackState.PAUSED);
            return new IndividualResult.Paused();
        });
    }

    @Override
    public CompletableFuture<IndividualResult> resume(UUID playerId) {
        if (playerId == null) {
            return rejected(IndividualResult.Reason.INVALID_ARGUMENT, "player");
        }
        return engine.resume(playerId).thenApply(resumed -> {
            if (!resumed) {
                return new IndividualResult.Rejected(IndividualResult.Reason.NOTHING_PLAYING, "resume");
            }
            updateState(playerId, PlaybackState.PLAYING);
            return new IndividualResult.Resumed();
        });
    }

    @Override
    public CompletableFuture<IndividualResult> next(UUID playerId) {
        if (closed) {
            return rejected(IndividualResult.Reason.PLAYBACK_FAILED, "individual module is disabled");
        }
        IndividualSession session = playerId == null ? null : sessions.get(playerId);
        if (session == null) {
            return rejected(IndividualResult.Reason.NO_SESSION, "next");
        }
        RepeatMode repeat = engine.repeat(playerId);
        String next;
        long generation;
        synchronized (session) {
            next = session.advance(repeat, false);
            generation = session.beginGeneration();
            if (next == null) {
                // Our own stop must not wipe the history: Previous can still walk back.
                session.setEngineSessionId(null);
                session.setState(PlaybackState.STOPPED);
            }
        }
        if (next == null) {
            return engine.stop(playerId).thenApply(ignored ->
                    new IndividualResult.Rejected(IndividualResult.Reason.EMPTY_QUEUE, "next"));
        }
        return start(playerId, session, generation, next);
    }

    @Override
    public CompletableFuture<IndividualResult> previous(UUID playerId) {
        if (closed) {
            return rejected(IndividualResult.Reason.PLAYBACK_FAILED, "individual module is disabled");
        }
        IndividualSession session = playerId == null ? null : sessions.get(playerId);
        if (session == null) {
            return rejected(IndividualResult.Reason.NO_SESSION, "previous");
        }
        String previous;
        long generation;
        synchronized (session) {
            previous = session.previous();
            if (previous == null) {
                // Nothing to go back to: leave the current (possibly still
                // starting) song alone instead of orphaning it.
                return rejected(IndividualResult.Reason.EMPTY_QUEUE, "previous");
            }
            generation = session.beginGeneration();
        }
        return start(playerId, session, generation, previous);
    }

    @Override
    public CompletableFuture<IndividualResult> removeFromQueue(UUID playerId, int position) {
        IndividualSession session = playerId == null ? null : sessions.get(playerId);
        if (session == null) {
            return rejected(IndividualResult.Reason.NO_SESSION, "remove");
        }
        String removed;
        synchronized (session) {
            removed = session.removeAt(position);
        }
        if (removed == null) {
            return rejected(IndividualResult.Reason.INVALID_ARGUMENT, String.valueOf(position));
        }
        return CompletableFuture.completedFuture(new IndividualResult.Removed(removed, position));
    }

    @Override
    public CompletableFuture<IndividualResult> removeFromQueue(UUID playerId, int position, String expectedSong) {
        IndividualSession session = playerId == null ? null : sessions.get(playerId);
        if (session == null) {
            return rejected(IndividualResult.Reason.NO_SESSION, "remove");
        }
        String removed = null;
        synchronized (session) {
            List<String> queue = session.queue();
            if (position >= 1 && position <= queue.size() && queue.get(position - 1).equals(expectedSong)) {
                removed = session.removeAt(position);
            }
        }
        if (removed == null) {
            return rejected(IndividualResult.Reason.INVALID_ARGUMENT, String.valueOf(position));
        }
        return CompletableFuture.completedFuture(new IndividualResult.Removed(removed, position));
    }

    @Override
    public CompletableFuture<IndividualResult> clearQueue(UUID playerId) {
        IndividualSession session = playerId == null ? null : sessions.get(playerId);
        if (session == null) {
            return rejected(IndividualResult.Reason.NO_SESSION, "clear");
        }
        int removed;
        synchronized (session) {
            removed = session.clearQueue();
        }
        return CompletableFuture.completedFuture(new IndividualResult.Cleared(removed));
    }

    // ------------------------------------------------------------------
    // Preferences and reads
    // ------------------------------------------------------------------

    @Override
    public void fadeIn(UUID playerId) {
        if (playerId != null) {
            engine.fadeIn(playerId);
        }
    }

    @Override
    public void fadeOut(UUID playerId) {
        if (playerId != null) {
            engine.fadeOut(playerId);
        }
    }

    @Override
    public int volume(UUID playerId) {
        return playerId == null ? 100 : settings.getSettings(playerId).volume();
    }

    @Override
    public void setVolume(UUID playerId, int volume) {
        if (playerId != null) {
            settings.update(playerId, current -> current.withVolume(volume));
        }
    }

    @Override
    public double speed(UUID playerId) {
        return playerId == null ? 1.0 : settings.getSettings(playerId).playbackSpeed();
    }

    @Override
    public void setSpeed(UUID playerId, double speed) {
        if (playerId != null) {
            settings.update(playerId, current -> current.withSpeed(speed));
        }
    }

    @Override
    public RepeatMode repeat(UUID playerId) {
        return playerId == null ? RepeatMode.NONE : engine.repeat(playerId);
    }

    @Override
    public RepeatMode setRepeat(UUID playerId, RepeatMode mode) {
        if (playerId == null) {
            return RepeatMode.NONE;
        }
        RepeatMode stored = engine.setRepeat(playerId, mode);
        settings.update(playerId, current -> current.withRepeat(stored));
        return stored;
    }

    @Override
    public Optional<IndividualStatus> status(UUID playerId) {
        IndividualSession session = playerId == null ? null : sessions.get(playerId);
        if (session == null) {
            return Optional.empty();
        }
        String current;
        PlaybackState state;
        List<String> queue;
        int history;
        String error;
        synchronized (session) {
            current = session.currentSong();
            state = session.state();
            queue = session.queue();
            history = session.historySize();
            error = session.lastError();
        }
        PlayerSettings preferences = settings.getSettings(playerId);
        boolean favorite = current != null && favorites.isFavorite(playerId, current);
        long listening = stats.getStats(playerId).totalListeningMillis();
        return Optional.of(new IndividualStatus(current, state, engine.repeat(playerId),
                preferences.volume(), preferences.playbackSpeed(), queue, history, favorite,
                listening, error));
    }

    @Override
    public CompletableFuture<Optional<IndividualProgress>> progress(UUID playerId) {
        if (playerId == null || !sessions.containsKey(playerId)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return engine.status(playerId).thenApply(status -> status
                .filter(MusicEngineService.Status::isActive)
                .map(live -> new IndividualProgress(live.songId(), live.artist(), live.state(),
                        live.positionSeconds(), live.lengthSeconds())));
    }

    @Override
    public List<String> queue(UUID playerId) {
        IndividualSession session = playerId == null ? null : sessions.get(playerId);
        return session == null ? List.of() : session.queue();
    }

    @Override
    public Set<String> favorites(UUID playerId) {
        return playerId == null ? Set.of() : favorites.list(playerId);
    }

    @Override
    public boolean toggleFavorite(UUID playerId, String songId) {
        return playerId != null && songId != null && favorites.toggle(playerId, songId);
    }

    @Override
    public boolean addFavorite(UUID playerId, String songId) {
        return playerId != null && songId != null && favorites.add(playerId, songId);
    }

    @Override
    public boolean removeFavorite(UUID playerId, String songId) {
        return playerId != null && songId != null && favorites.remove(playerId, songId);
    }

    @Override
    public PlayerStats statistics(UUID playerId) {
        return playerId == null ? PlayerStats.empty() : stats.getStats(playerId);
    }

    /** Stops and forgets every session; called when the module is disabled. */
    void stopAll() {
        closed = true;
        for (UUID playerId : List.copyOf(sessions.keySet())) {
            stop(playerId);
        }
        sessions.clear();
    }

    // ------------------------------------------------------------------
    // PlaybackListener (playback owner thread)
    // ------------------------------------------------------------------

    @Override
    public void onFinish(PlaybackSession finished) {
        if (finished == null || finished.getPlayerId() == null) {
            return;
        }
        IndividualSession session = sessions.get(finished.getPlayerId());
        if (session == null) {
            return;
        }
        RepeatMode repeat = engine.repeat(finished.getPlayerId());
        String next;
        long generation;
        synchronized (session) {
            if (!finished.getId().equals(session.engineSessionId())) {
                return;
            }
            session.setEngineSessionId(null);
            session.setState(PlaybackState.STOPPED);
            next = session.advance(repeat, true);
            generation = session.beginGeneration();
        }
        if (next != null) {
            start(finished.getPlayerId(), session, generation, next);
        }
    }

    @Override
    public void onStop(PlaybackSession stopped) {
        if (stopped == null || stopped.getPlayerId() == null) {
            return;
        }
        IndividualSession session = sessions.get(stopped.getPlayerId());
        if (session == null) {
            return;
        }
        synchronized (session) {
            if (!stopped.getId().equals(session.engineSessionId())) {
                return;
            }
            session.setEngineSessionId(null);
            session.setState(PlaybackState.STOPPED);
            session.clear();
        }
    }

    @Override
    public void onPause(PlaybackSession paused) {
        updateStateIfOwned(paused, PlaybackState.PAUSED);
    }

    @Override
    public void onResume(PlaybackSession resumed) {
        updateStateIfOwned(resumed, PlaybackState.PLAYING);
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    /**
     * Starts one song for the session. The engine session is cleared first so
     * the stop of the replaced session is ignored, and the generation is
     * re-checked when the result arrives.
     */
    private CompletableFuture<IndividualResult> start(UUID playerId, IndividualSession session,
                                                      long generation, String songId) {
        int skipBudget;
        synchronized (session) {
            skipBudget = session.remainingSongs();
        }
        return start(playerId, session, generation, songId, skipBudget);
    }

    /**
     * {@code skipBudget}: how many further songs may be tried when this one
     * cannot be played (missing or unreadable). A broken track is logged and
     * skipped instead of silently ending a session that still has songs
     * queued (R-18); the budget bounds it when every song is broken.
     */
    private CompletableFuture<IndividualResult> start(UUID playerId, IndividualSession session,
                                                      long generation, String songId, int skipBudget) {
        synchronized (session) {
            if (session.generation() != generation) {
                return CompletableFuture.completedFuture(
                        new IndividualResult.Rejected(IndividualResult.Reason.REPLACED, songId));
            }
            session.setEngineSessionId(null);
        }
        RepeatMode repeat = engine.repeat(playerId);
        String[] skipTo = new String[1];
        long[] skipGeneration = new long[1];
        return engine.play(playerId, songId, MusicEngineService.PlaybackOptions.once())
                .handle((receipt, error) -> {
                    if (error != null) {
                        return fail(session, generation,
                                error.getMessage() == null ? error.getClass().getSimpleName()
                                        : error.getMessage());
                    }
                    synchronized (session) {
                        if (session.generation() != generation || closed) {
                            // A newer action (or module shutdown) replaced this start. If
                            // the engine still started it, stop exactly that session so
                            // nothing plays without an owner; a newer session is unaffected.
                            if (receipt instanceof MusicEngineService.Started orphan) {
                                engine.stopSession(playerId, orphan.sessionId());
                            }
                            return new IndividualResult.Rejected(
                                    IndividualResult.Reason.REPLACED, songId);
                        }
                        if (receipt instanceof MusicEngineService.Superseded) {
                            // A newer play or stop for this player (from any owner) won.
                            session.setCurrentSong(null);
                            session.setState(PlaybackState.STOPPED);
                            return new IndividualResult.Rejected(
                                    IndividualResult.Reason.REPLACED, songId);
                        }
                        if (receipt instanceof MusicEngineService.Started started) {
                            session.setEngineSessionId(started.sessionId());
                            session.setState(PlaybackState.PLAYING);
                            session.setLastError(null);
                            return new IndividualResult.Playing(started.songId());
                        }
                        MusicEngineService.Rejected rejected = (MusicEngineService.Rejected) receipt;
                        session.setLastError(rejected.reason());
                        session.setCurrentSong(null);
                        IndividualResult.Reason reason = "unknown song".equals(rejected.reason())
                                ? IndividualResult.Reason.UNKNOWN_SONG
                                : IndividualResult.Reason.PLAYBACK_FAILED;
                        if (skipBudget > 0 && session.remainingSongs() > 0) {
                            logger.log(Level.WARNING, "TofeMusic: skipping unplayable song '"
                                    + rejected.songId() + "' for " + playerId + ": " + rejected.reason());
                            skipTo[0] = session.advance(repeat, false);
                            skipGeneration[0] = session.beginGeneration();
                        }
                        return new IndividualResult.Rejected(reason, rejected.songId());
                    }
                })
                .thenCompose(result -> skipTo[0] == null
                        ? CompletableFuture.completedFuture(result)
                        : start(playerId, session, skipGeneration[0], skipTo[0], skipBudget - 1));
    }

    private IndividualResult fail(IndividualSession session, long generation, String detail) {
        logger.log(Level.WARNING, "TofeMusic: individual playback failed for "
                + session.playerId() + ": " + detail);
        synchronized (session) {
            if (session.generation() == generation) {
                session.setLastError(detail);
                session.setCurrentSong(null);
                session.setState(PlaybackState.STOPPED);
            }
        }
        return new IndividualResult.Rejected(IndividualResult.Reason.PLAYBACK_FAILED, detail);
    }

    private void updateState(UUID playerId, PlaybackState state) {
        IndividualSession session = sessions.get(playerId);
        if (session != null) {
            synchronized (session) {
                session.setState(state);
            }
        }
    }

    private void updateStateIfOwned(PlaybackSession engineSession, PlaybackState state) {
        IndividualSession session = sessions.get(engineSession.getPlayerId());
        if (session == null) {
            return;
        }
        synchronized (session) {
            if (engineSession.getId().equals(session.engineSessionId())) {
                session.setState(state);
            }
        }
    }

    private static CompletableFuture<IndividualResult> rejected(IndividualResult.Reason reason,
                                                                String detail) {
        return CompletableFuture.completedFuture(new IndividualResult.Rejected(reason, detail));
    }
}
