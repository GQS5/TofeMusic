package com.tofemusic.integration;

import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.ServiceType;
import com.tofemusic.api.v1.Subscription;
import com.tofemusic.api.v1.defaultmusic.DefaultAssignments;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicListener;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicResult;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicService;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicSettings;
import com.tofemusic.api.v1.defaultmusic.MusicSource;
import com.tofemusic.api.v1.defaultmusic.Resolution;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.modules.group.DefaultMusicAssignment;
import com.tofemusic.modules.group.DefaultMusicConfig;
import com.tofemusic.modules.group.PlayerMusicSourceState;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * The public {@link DefaultMusicService}, delegating to the Group module's
 * internal {@code DefaultMusicService}. Precedence, transitions and
 * persistence stay in the module.
 */
final class DefaultMusicServiceAdapter
        extends ServiceHandle<com.tofemusic.modules.group.DefaultMusicService>
        implements DefaultMusicService {

    private final PlayerPresence presence;
    private final WorldPresence worlds;

    DefaultMusicServiceAdapter(com.tofemusic.modules.group.DefaultMusicService service,
                               ServiceRegistry registry, PlayerPresence presence, WorldPresence worlds,
                               Logger logger) {
        super(ServiceType.DEFAULT_MUSIC, com.tofemusic.modules.group.DefaultMusicService.class, service,
                registry, logger);
        this.presence = presence;
        this.worlds = worlds;
    }

    @Override
    public CompletionStage<DefaultMusicResult> setGlobalPlaylist(String playlist) {
        if (blank(playlist)) {
            return done(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "playlist"));
        }
        return call(s -> s.setGlobalPlaylist(playlist.trim()));
    }

    @Override
    public CompletionStage<DefaultMusicResult> clearGlobalPlaylist() {
        return call(com.tofemusic.modules.group.DefaultMusicService::clearGlobalPlaylist);
    }

    @Override
    public CompletionStage<DefaultMusicResult> setWorldPlaylist(UUID worldId, String playlist) {
        if (worldId == null) {
            return done(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "worldId"));
        }
        if (blank(playlist)) {
            return done(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "playlist"));
        }
        if (live().isPresent() && !worlds.exists(worldId)) {
            return done(rejected(DefaultMusicResult.Reason.INVALID_WORLD, worldId.toString()));
        }
        return call(s -> s.setWorldPlaylist(worldId, playlist.trim()));
    }

    /** A stale assignment for a deleted world can still be cleared, so no world check here. */
    @Override
    public CompletionStage<DefaultMusicResult> clearWorldPlaylist(UUID worldId) {
        if (worldId == null) {
            return done(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "worldId"));
        }
        return call(s -> s.clearWorldPlaylist(worldId));
    }

    @Override
    public CompletionStage<DefaultMusicResult> setFadeMillis(long fadeMillis) {
        if (fadeMillis < 0) {
            return done(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "fadeMillis " + fadeMillis));
        }
        return call(s -> s.setFadeMillis(fadeMillis));
    }

    @Override
    public CompletionStage<DefaultMusicResult> setRepeat(RepeatMode repeat) {
        if (repeat == null) {
            return done(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "repeat"));
        }
        return call(s -> s.setRepeat(ApiMapper.repeat(repeat)));
    }

    @Override
    public CompletionStage<DefaultMusicResult> requestTransition(UUID playerId) {
        if (playerId == null) {
            return done(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "playerId"));
        }
        if (live().isPresent() && !presence.isOnline(playerId)) {
            return done(rejected(DefaultMusicResult.Reason.PLAYER_OFFLINE, playerId.toString()));
        }
        return call(s -> s.requestTransition(playerId));
    }

    @Override
    public DefaultAssignments assignments() {
        return ApiMapper.assignments(require().assignments());
    }

    @Override
    public DefaultMusicSettings settings() {
        return ApiMapper.settings(require().config());
    }

    @Override
    public Resolution resolve(UUID worldId) {
        return ApiMapper.resolution(require().resolve(worldId));
    }

    @Override
    public Optional<MusicSource> currentSource(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return require().currentSource(playerId).map(ApiMapper::source);
    }

    @Override
    public Subscription addListener(DefaultMusicListener listener) {
        Objects.requireNonNull(listener, "listener");
        com.tofemusic.modules.group.DefaultMusicService service = live().orElse(null);
        if (service == null) {
            return HandleSubscription.inactive();
        }
        return subscribe(subscription -> new com.tofemusic.modules.group.DefaultMusicListener() {
            @Override
            public void onAssignmentsChanged(DefaultMusicAssignment assignment, DefaultMusicConfig config) {
                deliver(subscription, "onAssignmentsChanged", () -> listener.onAssignmentsChanged(
                        ApiMapper.assignments(assignment), ApiMapper.settings(config)));
            }

            @Override
            public void onSourceChanged(PlayerMusicSourceState state) {
                deliver(subscription, "onSourceChanged",
                        () -> listener.onSourceChanged(ApiMapper.source(state)));
            }

            @Override
            public void onPlaybackProblem(UUID playerId, String message) {
                deliver(subscription, "onPlaybackProblem",
                        () -> listener.onPlaybackProblem(playerId, message));
            }
        }, service::addListener, service::removeListener);
    }

    private CompletionStage<DefaultMusicResult> call(
            Function<com.tofemusic.modules.group.DefaultMusicService,
                    CompletableFuture<com.tofemusic.modules.group.DefaultMusicResult>> action) {
        com.tofemusic.modules.group.DefaultMusicService service = live().orElse(null);
        if (service == null) {
            return done(rejected(DefaultMusicResult.Reason.UNAVAILABLE,
                    "Default Music service is not available"));
        }
        CompletableFuture<com.tofemusic.modules.group.DefaultMusicResult> pending;
        try {
            pending = action.apply(service);
        } catch (RuntimeException e) {
            return done(internalError(e));
        }
        return adapt(pending, DefaultMusicServiceAdapter::map, DefaultMusicServiceAdapter::internalError);
    }

    private static DefaultMusicResult rejected(DefaultMusicResult.Reason reason, String detail) {
        return new DefaultMusicResult.Rejected(reason, detail);
    }

    private static DefaultMusicResult internalError(Throwable error) {
        return rejected(DefaultMusicResult.Reason.INTERNAL_ERROR, describe(error));
    }

    static DefaultMusicResult map(com.tofemusic.modules.group.DefaultMusicResult internal) {
        return switch (internal) {
            case com.tofemusic.modules.group.DefaultMusicResult.Applied applied ->
                    new DefaultMusicResult.Applied(ApiMapper.assignments(applied.assignment()),
                            ApiMapper.settings(applied.config()));
            case com.tofemusic.modules.group.DefaultMusicResult.TransitionRequested requested ->
                    new DefaultMusicResult.TransitionRequested(requested.playerId(),
                            requested.state() == null
                                    ? new MusicSource(requested.playerId(), MusicSource.Kind.SILENT,
                                    null, null, null, false)
                                    : ApiMapper.source(requested.state()));
            case com.tofemusic.modules.group.DefaultMusicResult.Rejected rejected ->
                    new DefaultMusicResult.Rejected(reason(rejected.reason()), rejected.detail());
        };
    }

    static DefaultMusicResult.Reason reason(com.tofemusic.modules.group.DefaultMusicResult.Reason internal) {
        return switch (internal) {
            case INVALID_ARGUMENT -> DefaultMusicResult.Reason.INVALID_ARGUMENT;
            case PLAYLIST_NOT_FOUND -> DefaultMusicResult.Reason.PLAYLIST_NOT_FOUND;
            case PLAYLIST_EMPTY -> DefaultMusicResult.Reason.PLAYLIST_EMPTY;
            case WORLD_NOT_FOUND -> DefaultMusicResult.Reason.INVALID_WORLD;
            case STORAGE_FAILURE -> DefaultMusicResult.Reason.STORAGE_FAILURE;
            case NOT_READY -> DefaultMusicResult.Reason.NOT_READY;
        };
    }
}
