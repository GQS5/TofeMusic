package com.tofemusic.api;

import com.tofemusic.engine.PlaybackDispatcher;
import com.tofemusic.engine.SessionRepeat;
import com.tofemusic.engine.SongLibrary;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;
import com.tofemusic.settings.SettingsAPI;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class TofeMusicApi implements MusicAPI {

    private final PlaybackDispatcher dispatcher;
    private final SongLibrary library;
    private final SessionRepeat repeat;
    private final SettingsAPI settingsApi;

    public TofeMusicApi(PlaybackDispatcher dispatcher, SongLibrary library) {
        this(dispatcher, library, new SessionRepeat(), null);
    }

    public TofeMusicApi(PlaybackDispatcher dispatcher, SongLibrary library, SessionRepeat repeat) {
        this(dispatcher, library, repeat, null);
    }

    public TofeMusicApi(PlaybackDispatcher dispatcher, SongLibrary library, SessionRepeat repeat,
                        SettingsAPI settingsApi) {
        this.dispatcher = dispatcher;
        this.library = library;
        this.repeat = repeat;
        this.settingsApi = settingsApi;
    }

    @Override
    public CompletableFuture<SongLoadResult> loadSong(String songName) {
        return library.loadAsync(songName);
    }

    @Override
    public Optional<Song> getCachedSong(String songName) {
        return library.getCached(songName);
    }

    @Override
    public Collection<String> listSongs() {
        return library.listSongs();
    }

    @Override
    public CompletableFuture<PlaybackStartResult> play(UUID playerId, String songName) {
        return playByName(playerId, songName, null, 0.0);
    }

    @Override
    public CompletableFuture<PlaybackStartResult> play(UUID playerId, String songName, boolean loop) {
        return playByName(playerId, songName, LoopPolicy.fromFlag(loop), 0.0);
    }

    @Override
    public CompletableFuture<PlaybackStartResult> play(UUID playerId, String songName, boolean loop,
                                                       double startTick) {
        return playByName(playerId, songName, LoopPolicy.fromFlag(loop), startTick);
    }

    @Override
    public CompletableFuture<PlaybackStartResult> play(UUID playerId, String songName, boolean loop,
                                                       double startTick, boolean personalSpeed) {
        return playByName(playerId, songName, LoopPolicy.fromFlag(loop), startTick,
                personalSpeed ? null : 1.0);
    }

    private CompletableFuture<PlaybackStartResult> playByName(UUID playerId, String songName, LoopPolicy policy,
                                                              double startTick) {
        return playByName(playerId, songName, policy, startTick, null);
    }

    private CompletableFuture<PlaybackStartResult> playByName(UUID playerId, String songName, LoopPolicy policy,
                                                              double startTick, Double speedOverride) {
        // The ticket is taken now, before the (possibly slow) song load, so a
        // newer play or stop for this player always wins over this request.
        long ticket = dispatcher.beginRequest(playerId);
        return library.loadAsync(songName).thenCompose(result -> switch (result) {
            case SongLoadResult.Loaded(Song song) -> {
                LoopPolicy effective = policy == null ? resolveLoopPolicy(playerId, song) : policy;
                yield dispatcher.playTicketAsync(playerId, song, effective, startTick, ticket, speedOverride).thenApply(start ->
                        start.superseded() ? new PlaybackStartResult.Superseded(song.id())
                                : start.session() == null
                                ? new PlaybackStartResult.ParseFailed(song.id(), "Could not start playback")
                                : new PlaybackStartResult.Started(start.session()));
            }
            case SongLoadResult.NotFound() -> CompletableFuture.completedFuture(new PlaybackStartResult.NotFound(songName));
            case SongLoadResult.ParseFailed(String id, String message) -> CompletableFuture.completedFuture(new PlaybackStartResult.ParseFailed(id, message));
        });
    }

    private LoopPolicy resolveLoopPolicy(UUID playerId, Song song) {
        if (settingsApi == null) {
            return LoopPolicy.fromMetadata(song.metadata());
        }
        RepeatMode mode = settingsApi.getSettings(playerId).repeatMode();
        return switch (mode) {
            case ONE, ALL -> LoopPolicy.fromFlag(true);
            case NONE -> LoopPolicy.fromMetadata(song.metadata());
        };
    }

    @Override
    public Optional<PlaybackSession> play(UUID playerId, Song song, LoopPolicy loopPolicy) {
        return dispatcher.play(playerId, song, loopPolicy);
    }

    @Override
    public CompletableFuture<PlaybackSession> playAsync(UUID playerId, Song song, LoopPolicy loopPolicy) {
        return dispatcher.playAsync(playerId, song, loopPolicy);
    }

    @Override
    public CompletableFuture<PlaybackSession> playAsync(UUID playerId, Song song, LoopPolicy loopPolicy,
                                                        double startTick) {
        return dispatcher.playAtAsync(playerId, song, loopPolicy, startTick);
    }

    @Override
    public boolean pause(UUID playerId) {
        return dispatcher.pause(playerId).filter(s -> s.getState() == PlaybackState.PAUSED).isPresent();
    }

    @Override
    public boolean resume(UUID playerId) {
        return dispatcher.resume(playerId).filter(s -> s.getState() == PlaybackState.PLAYING).isPresent();
    }

    @Override
    public boolean stop(UUID playerId) {
        return dispatcher.stop(playerId).isPresent();
    }

    @Override
    public CompletableFuture<Boolean> pauseAsync(UUID playerId) {
        return dispatcher.pauseAsync(playerId)
                .thenApply(session -> session != null && session.getState() == PlaybackState.PAUSED);
    }

    @Override
    public CompletableFuture<Boolean> resumeAsync(UUID playerId) {
        return dispatcher.resumeAsync(playerId)
                .thenApply(session -> session != null && session.getState() == PlaybackState.PLAYING);
    }

    @Override
    public CompletableFuture<Boolean> stopAsync(UUID playerId) {
        return dispatcher.stopAsync(playerId).thenApply(java.util.Objects::nonNull);
    }

    @Override
    public long currentRequest(UUID playerId) {
        return dispatcher.currentRequest(playerId);
    }

    @Override
    public void releaseRequests(UUID playerId) {
        dispatcher.forget(playerId);
    }

    @Override
    public CompletableFuture<Boolean> stopIfCurrent(UUID playerId, long ticket) {
        return dispatcher.stopIfCurrentAsync(playerId, ticket).thenApply(java.util.Objects::nonNull);
    }

    @Override
    public CompletableFuture<Boolean> stopSession(UUID playerId, UUID sessionId) {
        return dispatcher.stopSessionAsync(playerId, sessionId).thenApply(java.util.Objects::nonNull);
    }

    @Override
    public void stopAll() {
        dispatcher.stopAll();
    }

    @Override
    public Optional<PlaybackSession> getSession(UUID playerId) {
        return dispatcher.getSession(playerId);
    }

    @Override
    public CompletableFuture<Optional<PlaybackSession>> getSessionAsync(UUID playerId) {
        return dispatcher.getSessionAsync(playerId);
    }

    @Override
    public boolean isOwnerThread() {
        return dispatcher.isOwnerThread();
    }

    @Override
    public void executeOnOwner(Runnable task) {
        dispatcher.execute(task);
    }

    @Override
    public RepeatMode getRepeat(UUID playerId) {
        return repeat.get(playerId);
    }

    @Override
    public RepeatMode setRepeat(UUID playerId, RepeatMode mode) {
        return repeat.set(playerId, mode);
    }

    @Override
    public RepeatMode cycleRepeat(UUID playerId) {
        return repeat.cycle(playerId);
    }

    @Override
    public Set<UUID> getActivePlayers() {
        return dispatcher.activePlayers();
    }

    @Override
    public int getActiveSessionCount() {
        return dispatcher.activeSessionCount();
    }

    @Override
    public int getCachedSongCount() {
        return library.cachedSongCount();
    }

    @Override
    public CacheStats getCacheStats() {
        return library.cacheStats();
    }

    @Override
    public long getTotalNotesPlayed() {
        return dispatcher.totalNotesPlayed();
    }

    @Override
    public void addListener(PlaybackListener listener) {
        dispatcher.addListener(listener);
    }

    @Override
    public void removeListener(PlaybackListener listener) {
        dispatcher.removeListener(listener);
    }

    @Override
    public void reloadSongs() {
        library.rescan();
    }

    @Override
    public void shutdown() {
        dispatcher.shutdown();
        library.shutdown();
    }
}
