package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.model.RepeatMode;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Logger;

/**
 * Facade implementing {@link GroupPlaybackService}: region CRUD goes through
 * {@link GroupRegionManager}, playback through {@link GroupSessionManager}, and
 * playlist references are validated against the shared {@link PlaylistAPI}.
 */
public final class GroupPlaybackApi implements GroupPlaybackService {

    private final GroupRegionManager regions;
    private final GroupSessionManager sessions;
    private final PlaylistAPI playlists;
    private final Logger logger;
    private final List<GroupListener> listeners = new CopyOnWriteArrayList<>();
    private final Map<UUID, String> lastRegion = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile Runnable regionRefresh = () -> {
    };

    public GroupPlaybackApi(GroupRegionManager regions, GroupSessionManager sessions,
                            PlaylistAPI playlists, Logger logger) {
        this.regions = regions;
        this.sessions = sessions;
        this.playlists = playlists;
        this.logger = logger;
        sessions.setAdvanceObserver(regionName -> regions.find(regionName)
                .ifPresent(region -> fireSession(region)));
    }

    /** Called after a region changed, so online players inside it are re-evaluated. */
    public void setRegionRefresh(Runnable regionRefresh) {
        this.regionRefresh = regionRefresh == null ? () -> {
        } : regionRefresh;
    }

    // ------------------------------------------------------------------
    // Region CRUD
    // ------------------------------------------------------------------

    @Override
    public CompletableFuture<GroupResult> createRegion(String name, UUID worldId, RegionBounds bounds,
                                                       GroupPlaybackMode mode, String playlist,
                                                       RepeatMode repeat) {
        if (!GroupRegion.isValidName(name)) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.INVALID_NAME, name));
        }
        if (worldId == null || bounds == null) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.INVALID_BOUNDS,
                    String.valueOf(bounds)));
        }
        GroupRegion region = new GroupRegion(name, worldId, bounds, mode, playlist, repeat,
                System.currentTimeMillis());
        return afterRegionChange(regions.create(region));
    }

    @Override
    public CompletableFuture<GroupResult> deleteRegion(String name) {
        GroupRegion region = regions.find(name).orElse(null);
        if (region == null) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.REGION_NOT_FOUND, name));
        }
        return regions.delete(name).thenApply(result -> {
            if (result instanceof GroupResult.RegionDeleted deleted) {
                sessions.regionRemoved(deleted.name());
                fire(listener -> listener.onRegionDeleted(deleted.name()));
                regionRefresh.run();
            }
            return result;
        });
    }

    @Override
    public CompletableFuture<GroupResult> assignPlaylist(String name, String playlist) {
        GroupRegion region = regions.find(name).orElse(null);
        if (region == null) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.REGION_NOT_FOUND, name));
        }
        if (playlist == null || playlist.isBlank()) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.INVALID_ARGUMENT, "playlist"));
        }
        return playlists.show(playlist.trim()).thenCompose(result -> switch (result) {
            case PlaylistResult.Shown(var snapshot) -> {
                if (snapshot.getEffectiveOrder().isEmpty()) {
                    yield completed(new GroupResult.Rejected(GroupResult.Reason.PLAYLIST_EMPTY, playlist));
                }
                yield applyUpdate(region.withPlaylist(playlist.trim()));
            }
            case PlaylistResult.NotFound(String missing) ->
                    completed(new GroupResult.Rejected(GroupResult.Reason.PLAYLIST_NOT_FOUND, missing));
            default -> completed(new GroupResult.Rejected(GroupResult.Reason.STORAGE_FAILURE, playlist));
        });
    }

    @Override
    public CompletableFuture<GroupResult> setMode(String name, GroupPlaybackMode mode) {
        Optional<GroupRegion> region = regions.find(name);
        if (region.isEmpty()) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.REGION_NOT_FOUND, name));
        }
        return applyUpdate(region.get().withMode(mode));
    }

    @Override
    public CompletableFuture<GroupResult> setRepeat(String name, RepeatMode repeat) {
        Optional<GroupRegion> region = regions.find(name);
        if (region.isEmpty()) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.REGION_NOT_FOUND, name));
        }
        return applyUpdate(region.get().withRepeat(repeat));
    }

    @Override
    public CompletableFuture<GroupResult> setSilent(String name, boolean silent) {
        Optional<GroupRegion> region = regions.find(name);
        if (region.isEmpty()) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.REGION_NOT_FOUND, name));
        }
        return applyUpdate(region.get().withSilent(silent));
    }

    private CompletableFuture<GroupResult> applyUpdate(GroupRegion region) {
        return regions.update(region).thenApply(result -> {
            if (result instanceof GroupResult.RegionSaved saved) {
                sessions.regionUpdated(saved.region());
                fire(listener -> listener.onRegionSaved(saved.region()));
                regionRefresh.run();
                fireSession(saved.region());
            }
            return result;
        });
    }

    private CompletableFuture<GroupResult> afterRegionChange(CompletableFuture<GroupResult> pending) {
        return pending.thenApply(result -> {
            if (result instanceof GroupResult.RegionSaved saved) {
                fire(listener -> listener.onRegionSaved(saved.region()));
                regionRefresh.run();
            }
            return result;
        });
    }

    // ------------------------------------------------------------------
    // Playback control
    // ------------------------------------------------------------------

    @Override
    public CompletableFuture<GroupResult> start(String name) {
        GroupRegion region = regions.find(name).orElse(null);
        if (region == null) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.REGION_NOT_FOUND, name));
        }
        if (region.playlist() == null) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.PLAYLIST_EMPTY,
                    "no playlist assigned"));
        }
        sessions.startRegion(region);
        GroupStatus status = sessions.status(region);
        fireSession(region);
        return completed(new GroupResult.Started(status));
    }

    @Override
    public CompletableFuture<GroupResult> stop(String name) {
        GroupRegion region = regions.find(name).orElse(null);
        if (region == null) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.REGION_NOT_FOUND, name));
        }
        sessions.stopRegion(region.name());
        fireSession(region);
        return completed(new GroupResult.Stopped(region.name()));
    }

    @Override
    public CompletableFuture<GroupResult> next(String name) {
        return move(name, true);
    }

    @Override
    public CompletableFuture<GroupResult> previous(String name) {
        return move(name, false);
    }

    private CompletableFuture<GroupResult> move(String name, boolean forward) {
        GroupRegion region = regions.find(name).orElse(null);
        if (region == null) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.REGION_NOT_FOUND, name));
        }
        boolean moved = forward ? sessions.next(region.name()) : sessions.previous(region.name());
        if (!moved) {
            return completed(new GroupResult.Rejected(GroupResult.Reason.NO_SESSION, name));
        }
        GroupStatus status = sessions.status(region);
        fireSession(region);
        return completed(new GroupResult.Advanced(status));
    }

    // ------------------------------------------------------------------
    // Queries and events
    // ------------------------------------------------------------------

    @Override
    public List<GroupRegion> regions() {
        return regions.regions();
    }

    @Override
    public Optional<GroupRegion> region(String name) {
        return regions.find(name);
    }

    @Override
    public Optional<GroupStatus> status(String name) {
        return regions.find(name).map(sessions::status);
    }

    @Override
    public List<GroupStatus> sessions() {
        Map<String, GroupRegion> byName = new java.util.LinkedHashMap<>();
        for (GroupRegion region : regions.regions()) {
            byName.put(region.name(), region);
        }
        return sessions.activeStatuses(byName);
    }

    @Override
    public Optional<String> regionOf(UUID playerId) {
        return playerId == null ? Optional.empty() : sessions.regionOf(playerId);
    }

    @Override
    public java.util.Set<UUID> membersOf(String regionName) {
        if (regionName == null) {
            return java.util.Set.of();
        }
        return java.util.Set.copyOf(sessions.membersOf(regionName.trim().toLowerCase(java.util.Locale.ROOT)));
    }

    /**
     * Forwards authoritative membership changes to the listeners as
     * {@link GroupListener#onMembershipChanged} events. Installed next to the
     * Default Music observer; it only reports, it never changes playback.
     */
    public GroupSessionManager.MembershipObserver membershipEvents() {
        return new GroupSessionManager.MembershipObserver() {
            @Override
            public void onMembershipChanged(UUID playerId, UUID worldId, GroupRegion region,
                                            boolean regionSourceStopping) {
                String current = region == null ? null : region.name();
                String previous = current == null ? lastRegion.remove(playerId)
                        : lastRegion.put(playerId, current);
                if (!java.util.Objects.equals(previous, current)) {
                    fire(listener -> listener.onMembershipChanged(playerId, previous, current, false));
                }
            }

            @Override
            public void onPlayerQuit(UUID playerId) {
                String previous = lastRegion.remove(playerId);
                if (previous != null) {
                    fire(listener -> listener.onMembershipChanged(playerId, previous, null, true));
                }
            }
        };
    }

    @Override
    public void addListener(GroupListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    @Override
    public void removeListener(GroupListener listener) {
        listeners.remove(listener);
    }

    private void fireSession(GroupRegion region) {
        GroupStatus status = sessions.status(region);
        fire(listener -> listener.onSessionChanged(status));
    }

    private void fire(java.util.function.Consumer<GroupListener> event) {
        for (GroupListener listener : listeners) {
            try {
                event.accept(listener);
            } catch (RuntimeException e) {
                logger.warning("TofeMusic: group listener " + listener.getClass().getName()
                        + " threw: " + e.getMessage());
            }
        }
    }

    private static CompletableFuture<GroupResult> completed(GroupResult result) {
        return CompletableFuture.completedFuture(result);
    }
}
