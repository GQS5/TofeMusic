package com.tofemusic.integration;

import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.ServiceType;
import com.tofemusic.api.v1.individual.IndividualMusicService;
import com.tofemusic.api.v1.individual.IndividualResult;
import com.tofemusic.api.v1.individual.ListeningStats;
import com.tofemusic.api.v1.individual.PlaybackProgress;
import com.tofemusic.api.v1.individual.PlaybackStatus;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.modules.individual.IndividualPlaybackService;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * The public {@link IndividualMusicService}, delegating to the Individual
 * module's internal {@link IndividualPlaybackService}. It adds the external
 * contract: argument and online checks, explicit UNAVAILABLE results, mapping
 * to public records, and stages that never complete exceptionally. Playback
 * behaviour is entirely the module's.
 */
final class IndividualServiceAdapter extends ServiceHandle<IndividualPlaybackService>
        implements IndividualMusicService {

    private final PlayerPresence presence;

    IndividualServiceAdapter(IndividualPlaybackService service, ServiceRegistry registry,
                             PlayerPresence presence, Logger logger) {
        super(ServiceType.INDIVIDUAL, IndividualPlaybackService.class, service, registry, logger);
        this.presence = presence;
    }

    // ------------------------------------------------------------------
    // Asynchronous operations
    // ------------------------------------------------------------------

    @Override
    public CompletionStage<IndividualResult> play(UUID playerId, String songId) {
        if (blank(songId)) {
            return done(invalid("songId"));
        }
        return async(playerId, service -> service.play(playerId, songId.trim()));
    }

    @Override
    public CompletionStage<IndividualResult> playPlaylist(UUID playerId, String playlistName) {
        if (blank(playlistName)) {
            return done(invalid("playlistName"));
        }
        return async(playerId, service -> service.playPlaylist(playerId, playlistName.trim()));
    }

    @Override
    public CompletionStage<IndividualResult> enqueue(UUID playerId, String songId) {
        if (blank(songId)) {
            return done(invalid("songId"));
        }
        return async(playerId, service -> service.enqueue(playerId, songId.trim()));
    }

    @Override
    public CompletionStage<IndividualResult> stop(UUID playerId) {
        return async(playerId, service -> service.stop(playerId));
    }

    @Override
    public CompletionStage<IndividualResult> pause(UUID playerId) {
        return async(playerId, service -> service.pause(playerId));
    }

    @Override
    public CompletionStage<IndividualResult> resume(UUID playerId) {
        return async(playerId, service -> service.resume(playerId));
    }

    @Override
    public CompletionStage<IndividualResult> next(UUID playerId) {
        return async(playerId, service -> service.next(playerId));
    }

    @Override
    public CompletionStage<IndividualResult> previous(UUID playerId) {
        return async(playerId, service -> service.previous(playerId));
    }

    @Override
    public CompletionStage<IndividualResult> removeFromQueue(UUID playerId, int position) {
        if (position < 1) {
            return done(invalid("position " + position));
        }
        return async(playerId, service -> service.removeFromQueue(playerId, position));
    }

    @Override
    public CompletionStage<IndividualResult> clearQueue(UUID playerId) {
        return async(playerId, service -> service.clearQueue(playerId));
    }

    @Override
    public CompletionStage<Optional<PlaybackProgress>> progress(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        IndividualPlaybackService service = require();
        if (!presence.isOnline(playerId)) {
            return done(Optional.empty());
        }
        CompletableFuture<Optional<com.tofemusic.modules.individual.IndividualProgress>> pending;
        try {
            pending = service.progress(playerId);
        } catch (RuntimeException e) {
            return done(Optional.empty());
        }
        return adapt(pending, value -> isAvailable() ? value.map(ApiMapper::progress) : Optional.empty(),
                error -> Optional.empty());
    }

    // ------------------------------------------------------------------
    // Synchronous operations
    // ------------------------------------------------------------------

    @Override
    public IndividualResult setVolume(UUID playerId, int volume) {
        return sync(playerId, service -> {
            service.setVolume(playerId, volume);
            return new IndividualResult.VolumeSet(service.volume(playerId));
        });
    }

    @Override
    public IndividualResult setSpeed(UUID playerId, double speed) {
        if (Double.isNaN(speed) || Double.isInfinite(speed) || speed <= 0.0) {
            return invalid("speed " + speed);
        }
        return sync(playerId, service -> {
            service.setSpeed(playerId, speed);
            return new IndividualResult.SpeedSet(service.speed(playerId));
        });
    }

    @Override
    public IndividualResult setRepeat(UUID playerId, RepeatMode repeat) {
        if (repeat == null) {
            return invalid("repeat");
        }
        return sync(playerId, service -> new IndividualResult.RepeatSet(
                ApiMapper.repeat(service.setRepeat(playerId, ApiMapper.repeat(repeat)))));
    }

    @Override
    public IndividualResult fadeIn(UUID playerId) {
        return sync(playerId, service -> {
            service.fadeIn(playerId);
            return new IndividualResult.FadeRequested(true);
        });
    }

    @Override
    public IndividualResult fadeOut(UUID playerId) {
        return sync(playerId, service -> {
            service.fadeOut(playerId);
            return new IndividualResult.FadeRequested(false);
        });
    }

    @Override
    public IndividualResult addFavorite(UUID playerId, String songId) {
        return favorite(playerId, songId, true);
    }

    @Override
    public IndividualResult removeFavorite(UUID playerId, String songId) {
        return favorite(playerId, songId, false);
    }

    private IndividualResult favorite(UUID playerId, String songId, boolean add) {
        if (blank(songId)) {
            return invalid("songId");
        }
        String song = songId.trim();
        return sync(playerId, service -> {
            boolean changed = add ? service.addFavorite(playerId, song)
                    : service.removeFavorite(playerId, song);
            boolean favorite = service.favorites(playerId).contains(song);
            if (favorite != add) {
                // The change did not land: favorites storage is not loaded or refused it.
                return new IndividualResult.Rejected(IndividualResult.Reason.STORAGE_FAILURE,
                        "favorites for " + playerId);
            }
            return new IndividualResult.FavoriteSet(song, favorite, changed);
        });
    }

    // ------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------

    @Override
    public Optional<PlaybackStatus> status(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return require().status(playerId).map(status -> ApiMapper.status(playerId, status));
    }

    @Override
    public List<String> queue(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        List<String> queue = require().queue(playerId);
        return queue == null ? List.of() : List.copyOf(queue);
    }

    @Override
    public int volume(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return require().volume(playerId);
    }

    @Override
    public double speed(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return require().speed(playerId);
    }

    @Override
    public RepeatMode repeat(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return ApiMapper.repeat(require().repeat(playerId));
    }

    @Override
    public Set<String> favorites(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        Set<String> favorites = require().favorites(playerId);
        return favorites == null ? Set.of() : Set.copyOf(favorites);
    }

    @Override
    public boolean isFavorite(UUID playerId, String songId) {
        return songId != null && favorites(playerId).contains(songId.trim());
    }

    @Override
    public ListeningStats statistics(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return ApiMapper.stats(require().statistics(playerId));
    }

    // ------------------------------------------------------------------
    // Plumbing
    // ------------------------------------------------------------------

    private CompletionStage<IndividualResult> async(
            UUID playerId,
            Function<IndividualPlaybackService, CompletableFuture<com.tofemusic.modules.individual.IndividualResult>> call) {
        IndividualResult refusal = precheck(playerId);
        if (refusal != null) {
            return done(refusal);
        }
        IndividualPlaybackService service = live().orElse(null);
        if (service == null) {
            return done(unavailable());
        }
        CompletableFuture<com.tofemusic.modules.individual.IndividualResult> pending;
        try {
            pending = call.apply(service);
        } catch (RuntimeException e) {
            return done(internalError(e));
        }
        return adapt(pending, IndividualServiceAdapter::map, IndividualServiceAdapter::internalError);
    }

    private IndividualResult sync(UUID playerId, Function<IndividualPlaybackService, IndividualResult> call) {
        IndividualResult refusal = precheck(playerId);
        if (refusal != null) {
            return refusal;
        }
        IndividualPlaybackService service = live().orElse(null);
        if (service == null) {
            return unavailable();
        }
        try {
            return call.apply(service);
        } catch (RuntimeException e) {
            return internalError(e);
        }
    }

    private IndividualResult precheck(UUID playerId) {
        if (playerId == null) {
            return invalid("playerId");
        }
        if (live().isEmpty()) {
            return unavailable();
        }
        if (!presence.isOnline(playerId)) {
            return new IndividualResult.Rejected(IndividualResult.Reason.PLAYER_OFFLINE,
                    playerId.toString());
        }
        return null;
    }

    private static IndividualResult invalid(String detail) {
        return new IndividualResult.Rejected(IndividualResult.Reason.INVALID_ARGUMENT, detail);
    }

    private static IndividualResult unavailable() {
        return new IndividualResult.Rejected(IndividualResult.Reason.UNAVAILABLE,
                "Individual service is not available");
    }

    private static IndividualResult internalError(Throwable error) {
        return new IndividualResult.Rejected(IndividualResult.Reason.INTERNAL_ERROR, describe(error));
    }

    static IndividualResult map(com.tofemusic.modules.individual.IndividualResult internal) {
        return switch (internal) {
            case com.tofemusic.modules.individual.IndividualResult.Playing playing ->
                    new IndividualResult.Playing(Objects.toString(playing.songId(), ""));
            case com.tofemusic.modules.individual.IndividualResult.Queued queued ->
                    new IndividualResult.Queued(Objects.toString(queued.songId(), ""), queued.position());
            case com.tofemusic.modules.individual.IndividualResult.Removed removed ->
                    new IndividualResult.Removed(Objects.toString(removed.songId(), ""), removed.position());
            case com.tofemusic.modules.individual.IndividualResult.Cleared cleared ->
                    new IndividualResult.Cleared(cleared.removedCount());
            case com.tofemusic.modules.individual.IndividualResult.Stopped ignored ->
                    new IndividualResult.Stopped();
            case com.tofemusic.modules.individual.IndividualResult.Paused ignored ->
                    new IndividualResult.Paused();
            case com.tofemusic.modules.individual.IndividualResult.Resumed ignored ->
                    new IndividualResult.Resumed();
            case com.tofemusic.modules.individual.IndividualResult.Rejected rejected ->
                    new IndividualResult.Rejected(reason(rejected.reason()), rejected.detail());
        };
    }

    static IndividualResult.Reason reason(com.tofemusic.modules.individual.IndividualResult.Reason internal) {
        return switch (internal) {
            case UNKNOWN_SONG -> IndividualResult.Reason.UNKNOWN_SONG;
            case NOTHING_PLAYING -> IndividualResult.Reason.NOTHING_PLAYING;
            case NO_SESSION -> IndividualResult.Reason.NO_SESSION;
            case EMPTY_QUEUE -> IndividualResult.Reason.EMPTY_QUEUE;
            case PLAYLIST_NOT_FOUND -> IndividualResult.Reason.PLAYLIST_NOT_FOUND;
            case PLAYLIST_EMPTY -> IndividualResult.Reason.PLAYLIST_EMPTY;
            case INVALID_ARGUMENT -> IndividualResult.Reason.INVALID_ARGUMENT;
            case STORAGE_FAILURE -> IndividualResult.Reason.STORAGE_FAILURE;
            case PLAYBACK_FAILED -> IndividualResult.Reason.PLAYBACK_FAILED;
            case REPLACED -> IndividualResult.Reason.REPLACED;
        };
    }
}
