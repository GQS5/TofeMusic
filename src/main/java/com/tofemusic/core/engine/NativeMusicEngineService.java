package com.tofemusic.core.engine;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackListener;
import com.tofemusic.api.PlaybackStartResult;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.playback.FadeManager;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** The module-facing engine service backed by the native MusicAPI. */
public final class NativeMusicEngineService implements MusicEngineService {

    private final MusicAPI musicAPI;
    private final FadeManager fadeManager;

    public NativeMusicEngineService(MusicAPI musicAPI) {
        this(musicAPI, null);
    }

    public NativeMusicEngineService(MusicAPI musicAPI, FadeManager fadeManager) {
        this.musicAPI = java.util.Objects.requireNonNull(musicAPI, "musicAPI");
        this.fadeManager = fadeManager;
    }

    @Override
    public CompletableFuture<Receipt> play(UUID playerId, String songId, PlaybackOptions options) {
        return playAt(playerId, songId, options, 0.0);
    }

    @Override
    public CompletableFuture<Receipt> playAt(UUID playerId, String songId, PlaybackOptions options,
                                             double startTick) {
        PlaybackOptions safe = options == null ? PlaybackOptions.once() : options;
        return musicAPI.play(playerId, songId, safe.loop(), Math.max(0.0, startTick), safe.personalSpeed())
                .thenApply(result -> switch (result) {
                    case PlaybackStartResult.Started(PlaybackSession session) ->
                            new Started(session.getSong() == null ? songId : session.getSong().id(),
                                    session.getId());
                    case PlaybackStartResult.NotFound(String name) ->
                            new Rejected(name, "unknown song");
                    case PlaybackStartResult.ParseFailed(String id, String message) ->
                            new Rejected(id, message);
                    case PlaybackStartResult.Superseded(String id) -> new Superseded(id);
                });
    }

    @Override
    public CompletableFuture<Boolean> stop(UUID playerId) {
        return musicAPI.stopAsync(playerId);
    }

    @Override
    public CompletableFuture<Boolean> stopSession(UUID playerId, UUID sessionId) {
        return musicAPI.stopSession(playerId, sessionId);
    }

    @Override
    public CompletableFuture<Boolean> pause(UUID playerId) {
        return musicAPI.pauseAsync(playerId);
    }

    @Override
    public CompletableFuture<Boolean> resume(UUID playerId) {
        return musicAPI.resumeAsync(playerId);
    }

    @Override
    public CompletableFuture<Optional<Status>> status(UUID playerId) {
        return musicAPI.getSessionAsync(playerId).thenApply(session -> session
                .filter(current -> current.getSong() != null)
                .map(current -> new Status(current.getSong().id(),
                        current.getSong().metadata().author(),
                        current.getState(),
                        current.getSong().tempoMap().secondsFor(current.getPositionTicks()),
                        current.getSong().durationSeconds())));
    }

    @Override
    public AutoCloseable observe(PlaybackListener listener) {
        if (listener == null) {
            return () -> {
            };
        }
        musicAPI.addListener(listener);
        return () -> musicAPI.removeListener(listener);
    }

    @Override
    public RepeatMode repeat(UUID playerId) {
        return musicAPI.getRepeat(playerId);
    }

    @Override
    public RepeatMode setRepeat(UUID playerId, RepeatMode mode) {
        return musicAPI.setRepeat(playerId, mode);
    }

    @Override
    public Collection<String> songIds() {
        return musicAPI.listSongs();
    }

    @Override
    public Optional<com.tofemusic.model.Song> cachedSong(String songId) {
        return musicAPI.getCachedSong(songId);
    }

    @Override
    public void fadeIn(UUID playerId) {
        if (fadeManager != null) {
            fadeManager.startFadeIn(playerId);
        }
    }

    @Override
    public void fadeOut(UUID playerId) {
        if (fadeManager != null) {
            fadeManager.startFadeOut(playerId);
        }
    }

    @Override
    public void cancelFade(UUID playerId) {
        if (fadeManager != null) {
            fadeManager.cancel(playerId);
        }
    }

    @Override
    public Snapshot snapshot() {
        return new Snapshot(musicAPI.getActiveSessionCount(), musicAPI.getTotalNotesPlayed(),
                musicAPI.getCachedSongCount());
    }
}
