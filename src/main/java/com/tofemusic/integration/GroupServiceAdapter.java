package com.tofemusic.integration;

import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.ServiceType;
import com.tofemusic.api.v1.Subscription;
import com.tofemusic.api.v1.group.GroupListener;
import com.tofemusic.api.v1.group.GroupMusicService;
import com.tofemusic.api.v1.group.GroupResult;
import com.tofemusic.api.v1.group.MembershipChange;
import com.tofemusic.api.v1.group.PlaybackMode;
import com.tofemusic.api.v1.group.Region;
import com.tofemusic.api.v1.group.RegionBounds;
import com.tofemusic.api.v1.group.RegionStatus;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.modules.group.GroupPlaybackService;
import com.tofemusic.modules.group.GroupRegion;
import com.tofemusic.modules.group.GroupStatus;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * The public {@link GroupMusicService}, delegating to the Group module's
 * internal {@link GroupPlaybackService}. Region rules, SYNC / ON_ENTRY
 * behaviour and persistence stay in the module; this class only adds the
 * external contract.
 */
final class GroupServiceAdapter extends ServiceHandle<GroupPlaybackService> implements GroupMusicService {

    private final WorldPresence worlds;

    GroupServiceAdapter(GroupPlaybackService service, ServiceRegistry registry, WorldPresence worlds,
                        Logger logger) {
        super(ServiceType.GROUP, GroupPlaybackService.class, service, registry, logger);
        this.worlds = worlds;
    }

    // ------------------------------------------------------------------
    // Region definition
    // ------------------------------------------------------------------

    @Override
    public CompletionStage<GroupResult> createRegion(String name, UUID worldId, RegionBounds bounds,
                                                     PlaybackMode mode, String playlist, RepeatMode repeat) {
        if (!GroupRegion.isValidName(name)) {
            return done(rejected(GroupResult.Reason.INVALID_NAME, String.valueOf(name)));
        }
        if (worldId == null) {
            return done(rejected(GroupResult.Reason.INVALID_WORLD, "null"));
        }
        if (bounds == null) {
            return done(rejected(GroupResult.Reason.INVALID_BOUNDS, "null"));
        }
        GroupPlaybackService service = live().orElse(null);
        if (service == null) {
            return done(unavailable());
        }
        if (!worlds.exists(worldId)) {
            return done(rejected(GroupResult.Reason.INVALID_WORLD, worldId.toString()));
        }
        return call(service, s -> s.createRegion(name, worldId, ApiMapper.bounds(bounds),
                ApiMapper.mode(mode == null ? PlaybackMode.SYNC : mode), blank(playlist) ? null : playlist.trim(),
                ApiMapper.repeat(repeat == null ? RepeatMode.OFF : repeat)));
    }

    @Override
    public CompletionStage<GroupResult> deleteRegion(String name) {
        return named(name, s -> s.deleteRegion(name));
    }

    @Override
    public CompletionStage<GroupResult> assignPlaylist(String name, String playlist) {
        if (blank(playlist)) {
            return done(rejected(GroupResult.Reason.INVALID_ARGUMENT, "playlist"));
        }
        return named(name, s -> s.assignPlaylist(name, playlist.trim()));
    }

    @Override
    public CompletionStage<GroupResult> setMode(String name, PlaybackMode mode) {
        if (mode == null) {
            return done(rejected(GroupResult.Reason.INVALID_ARGUMENT, "mode"));
        }
        return named(name, s -> s.setMode(name, ApiMapper.mode(mode)));
    }

    @Override
    public CompletionStage<GroupResult> setRepeat(String name, RepeatMode repeat) {
        if (repeat == null) {
            return done(rejected(GroupResult.Reason.INVALID_ARGUMENT, "repeat"));
        }
        return named(name, s -> s.setRepeat(name, ApiMapper.repeat(repeat)));
    }

    @Override
    public CompletionStage<GroupResult> setSilent(String name, boolean silent) {
        return named(name, s -> s.setSilent(name, silent));
    }

    // ------------------------------------------------------------------
    // Playback control
    // ------------------------------------------------------------------

    @Override
    public CompletionStage<GroupResult> start(String name) {
        return named(name, s -> s.start(name));
    }

    @Override
    public CompletionStage<GroupResult> stop(String name) {
        return named(name, s -> s.stop(name));
    }

    @Override
    public CompletionStage<GroupResult> next(String name) {
        return named(name, s -> s.next(name));
    }

    @Override
    public CompletionStage<GroupResult> previous(String name) {
        return named(name, s -> s.previous(name));
    }

    // ------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------

    @Override
    public List<Region> regions() {
        return require().regions().stream().map(ApiMapper::region).toList();
    }

    @Override
    public Optional<Region> region(String name) {
        GroupPlaybackService service = require();
        return name == null ? Optional.empty() : service.region(normalize(name)).map(ApiMapper::region);
    }

    @Override
    public Optional<Region> regionAt(UUID worldId, int x, int y, int z) {
        GroupPlaybackService service = require();
        if (worldId == null) {
            return Optional.empty();
        }
        for (GroupRegion region : service.regions()) {
            if (region.contains(worldId, x, y, z)) {
                return Optional.of(ApiMapper.region(region));
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<RegionStatus> status(String name) {
        GroupPlaybackService service = require();
        return name == null ? Optional.empty() : service.status(normalize(name)).map(ApiMapper::status);
    }

    @Override
    public List<RegionStatus> activeSessions() {
        return require().sessions().stream().map(ApiMapper::status).toList();
    }

    @Override
    public Optional<String> regionOf(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return require().regionOf(playerId);
    }

    @Override
    public Set<UUID> participants(String regionName) {
        GroupPlaybackService service = require();
        return regionName == null ? Set.of() : Set.copyOf(service.membersOf(normalize(regionName)));
    }

    // ------------------------------------------------------------------
    // Events
    // ------------------------------------------------------------------

    @Override
    public Subscription addListener(GroupListener listener) {
        Objects.requireNonNull(listener, "listener");
        GroupPlaybackService service = live().orElse(null);
        if (service == null) {
            return HandleSubscription.inactive();
        }
        return subscribe(subscription -> new com.tofemusic.modules.group.GroupListener() {
            @Override
            public void onRegionSaved(GroupRegion region) {
                deliver(subscription, "onRegionSaved",
                        () -> listener.onRegionSaved(ApiMapper.region(region)));
            }

            @Override
            public void onRegionDeleted(String name) {
                deliver(subscription, "onRegionDeleted", () -> listener.onRegionDeleted(name));
            }

            @Override
            public void onSessionChanged(GroupStatus status) {
                deliver(subscription, "onSessionChanged",
                        () -> listener.onSessionChanged(ApiMapper.status(status)));
            }

            @Override
            public void onMembershipChanged(UUID playerId, String previous, String current, boolean quit) {
                deliver(subscription, "onMembershipChanged", () -> listener.onMembershipChanged(
                        new MembershipChange(playerId, previous, current, quit)));
            }
        }, service::addListener, service::removeListener);
    }

    // ------------------------------------------------------------------
    // Plumbing
    // ------------------------------------------------------------------

    private CompletionStage<GroupResult> named(String name,
                                               Function<GroupPlaybackService, CompletableFuture<com.tofemusic.modules.group.GroupResult>> action) {
        if (blank(name)) {
            return done(rejected(GroupResult.Reason.INVALID_ARGUMENT, "name"));
        }
        GroupPlaybackService service = live().orElse(null);
        if (service == null) {
            return done(unavailable());
        }
        return call(service, action);
    }

    private CompletionStage<GroupResult> call(GroupPlaybackService service,
                                              Function<GroupPlaybackService, CompletableFuture<com.tofemusic.modules.group.GroupResult>> action) {
        CompletableFuture<com.tofemusic.modules.group.GroupResult> pending;
        try {
            pending = action.apply(service);
        } catch (IllegalArgumentException e) {
            return done(rejected(GroupResult.Reason.INVALID_ARGUMENT, e.getMessage()));
        } catch (RuntimeException e) {
            return done(internalError(e));
        }
        return adapt(pending, GroupServiceAdapter::map, GroupServiceAdapter::internalError);
    }

    private static String normalize(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }

    private static GroupResult rejected(GroupResult.Reason reason, String detail) {
        return new GroupResult.Rejected(reason, detail);
    }

    private static GroupResult unavailable() {
        return rejected(GroupResult.Reason.UNAVAILABLE, "Group service is not available");
    }

    private static GroupResult internalError(Throwable error) {
        return rejected(GroupResult.Reason.INTERNAL_ERROR, describe(error));
    }

    static GroupResult map(com.tofemusic.modules.group.GroupResult internal) {
        return switch (internal) {
            case com.tofemusic.modules.group.GroupResult.RegionSaved saved ->
                    new GroupResult.RegionSaved(ApiMapper.region(saved.region()));
            case com.tofemusic.modules.group.GroupResult.RegionDeleted deleted ->
                    new GroupResult.RegionDeleted(deleted.name());
            case com.tofemusic.modules.group.GroupResult.Started started ->
                    new GroupResult.Started(ApiMapper.status(started.status()));
            case com.tofemusic.modules.group.GroupResult.Stopped stopped ->
                    new GroupResult.Stopped(stopped.region());
            case com.tofemusic.modules.group.GroupResult.Advanced advanced ->
                    new GroupResult.Advanced(ApiMapper.status(advanced.status()));
            case com.tofemusic.modules.group.GroupResult.Rejected rejected ->
                    new GroupResult.Rejected(reason(rejected.reason()), rejected.detail());
        };
    }

    static GroupResult.Reason reason(com.tofemusic.modules.group.GroupResult.Reason internal) {
        return switch (internal) {
            case REGION_EXISTS -> GroupResult.Reason.REGION_EXISTS;
            case REGION_NOT_FOUND -> GroupResult.Reason.REGION_NOT_FOUND;
            case INVALID_NAME -> GroupResult.Reason.INVALID_NAME;
            case INVALID_BOUNDS -> GroupResult.Reason.INVALID_BOUNDS;
            case OVERLAP -> GroupResult.Reason.OVERLAP;
            case LIMIT_REACHED -> GroupResult.Reason.LIMIT_REACHED;
            case PLAYLIST_NOT_FOUND -> GroupResult.Reason.PLAYLIST_NOT_FOUND;
            case PLAYLIST_EMPTY -> GroupResult.Reason.PLAYLIST_EMPTY;
            case STORAGE_FAILURE -> GroupResult.Reason.STORAGE_FAILURE;
            case NOT_READY -> GroupResult.Reason.NOT_READY;
            case NO_SESSION -> GroupResult.Reason.NO_SESSION;
            case INVALID_ARGUMENT -> GroupResult.Reason.INVALID_ARGUMENT;
        };
    }
}
