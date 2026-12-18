package com.tofemusic.modules.group;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.core.engine.MusicEngineService;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.RepeatMode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Owns Group playback sessions and the player-to-region membership.
 *
 * <h2>Membership</h2>
 * A player is a member of at most one region. Transitions are serialized per
 * player; entering resolves the region playlist asynchronously, and a
 * per-player token makes a resolution that completes after the player left (or
 * moved on) a no-op. The final session always matches actual membership.
 *
 * <h2>Locking</h2>
 * The manager lock covers only membership bookkeeping. Playlist resolution and
 * session work happen outside it; sessions serialize their own state.
 */
public final class GroupSessionManager implements PlaybackListener {

    /** Resolves a playlist name to its ordered song ids. */
    @FunctionalInterface
    public interface PlaylistResolver {
        CompletableFuture<List<String>> songs(String playlistName);
    }

    /**
     * Authoritative membership changes, emitted by this manager after the
     * per-player transition. Default Music reacts to these instead of running
     * its own region detection.
     */
    public interface MembershipObserver {

        MembershipObserver NONE = (playerId, worldId, region, stopping) -> {
        };

        /**
         * @param regionSourceStopping true when a previous region's engine
         *                             source is still stopping; default
         *                             playback must wait for
         *                             {@link #onRegionSourceStopped}
         */
        void onMembershipChanged(UUID playerId, UUID worldId, GroupRegion region,
                                 boolean regionSourceStopping);

        /** The region-owned engine source finished stopping. */
        default void onRegionSourceStopped(UUID playerId, String regionName) {
        }

        default void onPlayerQuit(UUID playerId) {
        }
    }

    /**
     * Called before a region starts its engine session. Default Music uses it
     * to fade its own source out first, so a region never starts on top of a
     * still-running default soundtrack.
     */
    @FunctionalInterface
    public interface RegionEntryGate {

        RegionEntryGate IMMEDIATE = (playerId, region) -> CompletableFuture.completedFuture(null);

        CompletableFuture<Void> beforeRegionStart(UUID playerId, GroupRegion region);
    }

    private final MusicEngineService engine;
    private final PlaylistResolver playlists;
    private final Logger logger;

    private final Map<String, SyncRegionSession> syncSessions = new ConcurrentHashMap<>();
    private final Map<UUID, OnEntryPlayerSession> onEntrySessions = new ConcurrentHashMap<>();
    private final Map<UUID, String> membership = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> worlds = new ConcurrentHashMap<>();
    private final Map<UUID, Long> tokens = new ConcurrentHashMap<>();
    private final Map<UUID, Object> playerLocks = new ConcurrentHashMap<>();
    private volatile java.util.function.Consumer<String> advanceObserver = region -> {
    };
    private volatile MembershipObserver membershipObserver = MembershipObserver.NONE;
    private volatile RegionEntryGate entryGate = RegionEntryGate.IMMEDIATE;
    /** Set by {@link #shutdown}: no region session may start afterwards. */
    private volatile boolean closed;
    /** Test seam: runs after the join re-check, immediately before the region session starts. */
    volatile Runnable beforeRegionStart = () -> {
    };
    /** Test seam: runs after a participant left a SYNC session, before it may close. */
    volatile Runnable afterSyncExit = () -> {
    };

    public GroupSessionManager(MusicEngineService engine, PlaylistResolver playlists, Logger logger) {
        this.engine = engine;
        this.playlists = playlists;
        this.logger = logger;
    }

    /** Called after a session advanced or failed, with the region name. */
    public void setAdvanceObserver(java.util.function.Consumer<String> observer) {
        this.advanceObserver = observer == null ? region -> {
        } : observer;
    }

    /** Installs the authoritative membership observer (Default Music). */
    public void setMembershipObserver(MembershipObserver observer) {
        this.membershipObserver = observer == null ? MembershipObserver.NONE : observer;
    }

    /** Installs the gate consulted before a region source starts. */
    public void setEntryGate(RegionEntryGate gate) {
        this.entryGate = gate == null ? RegionEntryGate.IMMEDIATE : gate;
    }

    // ------------------------------------------------------------------
    // Membership
    // ------------------------------------------------------------------

    /** The region a player is currently a member of, if any. */
    public Optional<String> regionOf(UUID playerId) {
        return Optional.ofNullable(membership.get(playerId));
    }

    public Set<UUID> membersOf(String regionName) {
        Set<UUID> members = ConcurrentHashMap.newKeySet();
        membership.forEach((playerId, region) -> {
            if (region.equals(regionName)) {
                members.add(playerId);
            }
        });
        return members;
    }

    /**
     * Moves one player to {@code region} (null = outside every region):
     * completes the previous exit, updates membership, then starts or joins the
     * new region.
     */
    public void playerMoved(UUID playerId, GroupRegion region) {
        playerMoved(playerId, region == null ? null : region.worldId(), region);
    }

    /**
     * Like {@link #playerMoved(UUID, GroupRegion)} but also carries the world
     * the player is in, so a world change outside every region still reaches
     * the Default Music observer.
     */
    public void playerMoved(UUID playerId, UUID worldId, GroupRegion region) {
        if (playerId == null) {
            return;
        }
        CompletableFuture<Void> regionStopped = CompletableFuture.completedFuture(null);
        String stoppedRegion = null;
        UUID effectiveWorld;
        synchronized (lockFor(playerId)) {
            String target = region == null ? null : region.name();
            String previous = membership.get(playerId);
            UUID previousWorld = worlds.get(playerId);
            if (worldId != null) {
                worlds.put(playerId, worldId);
            }
            boolean worldChanged = worldId != null && !worldId.equals(previousWorld);
            if (Objects.equals(previous, target) && !worldChanged) {
                return;
            }
            if (!Objects.equals(previous, target)) {
                if (previous != null) {
                    stoppedRegion = previous;
                    regionStopped = leave(playerId, previous);
                }
                if (target == null) {
                    membership.remove(playerId);
                } else {
                    membership.put(playerId, target);
                    join(region, playerId);
                }
            }
            effectiveWorld = worldId != null ? worldId
                    : (region != null ? region.worldId() : worlds.get(playerId));
        }
        membershipObserver.onMembershipChanged(playerId, effectiveWorld, region,
                stoppedRegion != null);
        if (stoppedRegion != null) {
            String stopped = stoppedRegion;
            regionStopped.thenRun(() -> {
                if (!stopped.equals(membership.get(playerId))) {
                    membershipObserver.onRegionSourceStopped(playerId, stopped);
                }
            });
        }
    }

    /** The player left the server: exit their region and drop every trace. */
    public void playerQuit(UUID playerId) {
        if (playerId == null) {
            return;
        }
        synchronized (lockFor(playerId)) {
            String previous = membership.remove(playerId);
            worlds.remove(playerId);
            if (previous != null) {
                leave(playerId, previous);
            }
            bumpToken(playerId);
            playerLocks.remove(playerId);
        }
        membershipObserver.onPlayerQuit(playerId);
    }

    private CompletableFuture<Void> leave(UUID playerId, String regionName) {
        bumpToken(playerId);
        CompletableFuture<Void> stopped = CompletableFuture.completedFuture(null);
        SyncRegionSession sync = syncSessions.get(regionName);
        if (sync != null) {
            stopped = sync.exit(playerId);
            afterSyncExit.run();
            if (sync.closeIfEmpty()) {
                syncSessions.remove(regionName, sync);
            }
        }
        OnEntryPlayerSession entry = onEntrySessions.get(playerId);
        if (entry != null && entry.regionName().equals(regionName)) {
            onEntrySessions.remove(playerId, entry);
            stopped = stopped.thenCombine(entry.stopAndAwait(), (first, second) -> null);
        }
        return stopped;
    }

    private void join(GroupRegion region, UUID playerId) {
        long token = bumpToken(playerId);
        if (region.playlist() == null || region.silent()) {
            return;
        }
        playlists.songs(region.playlist()).whenComplete((songs, error) -> {
            if (error != null) {
                logger.warning("TofeMusic: could not read playlist '" + region.playlist()
                        + "' for region '" + region.name() + "': " + error.getMessage());
                return;
            }
            if (songs == null || songs.isEmpty()) {
                logger.warning("TofeMusic: playlist '" + region.playlist() + "' for region '"
                        + region.name() + "' is empty or missing");
                return;
            }
            if (token != token(playerId) || !region.name().equals(membership.get(playerId))) {
                return; // the player left or moved while the playlist was loading
            }
            entryGate.beforeRegionStart(playerId, region).whenComplete((ignored, gateError) -> {
                if (gateError != null) {
                    logger.warning("TofeMusic: default music could not fade out before region '"
                            + region.name() + "' started: " + gateError.getMessage()
                            + " - starting the region anyway");
                }
                // Re-check and start under the player's lock: a leave or quit
                // that runs concurrently either happens first (and the check
                // fails) or waits until the session exists (and stops it).
                synchronized (lockFor(playerId)) {
                    if (token != token(playerId) || !region.name().equals(membership.get(playerId))) {
                        return;
                    }
                    beforeRegionStart.run();
                    startRegionSession(region, playerId, songs);
                }
            });
        });
    }

    private void startRegionSession(GroupRegion region, UUID playerId, List<String> songs) {
        if (closed) {
            return;
        }
        if (region.mode() == GroupPlaybackMode.SYNC) {
            // A session closes atomically when its last participant leaves; one
            // found closed is dropped and a fresh timeline is created instead,
            // so a region never has two timelines.
            while (true) {
                SyncRegionSession session = syncSessions.computeIfAbsent(region.name(),
                        name -> new SyncRegionSession(name, region.repeat(), engine, logger));
                if (session.enter(playerId, songs)) {
                    break;
                }
                syncSessions.remove(region.name(), session);
            }
        } else {
            OnEntryPlayerSession session = new OnEntryPlayerSession(region.name(), playerId,
                    region.repeat(), engine, logger);
            OnEntryPlayerSession previous = onEntrySessions.put(playerId, session);
            if (previous != null) {
                previous.shutdown();
            }
            session.start(songs);
        }
    }

    // ------------------------------------------------------------------
    // Region changes
    // ------------------------------------------------------------------

    /**
     * A region's configuration changed (playlist, mode or repeat): its music
     * restarts with the new configuration for everyone currently inside.
     */
    public void regionUpdated(GroupRegion region) {
        List<UUID> members = new ArrayList<>(membersOf(region.name()));
        stopRegion(region.name());
        for (UUID member : members) {
            synchronized (lockFor(member)) {
                // Only players still inside: one who left or quit while the
                // region was restarting must not come back as a ghost member.
                if (!region.name().equals(membership.get(member))) {
                    continue;
                }
                join(region, member);
            }
        }
    }

    /** A region was deleted: stop and forget everything it owned. */
    public void regionRemoved(String regionName) {
        stopRegion(regionName);
        // Every member leaves through the normal path, so observers (Default
        // Music, the public API's last-region tracking) see the exit (R-22).
        for (UUID member : membersOf(regionName)) {
            UUID world;
            synchronized (lockFor(member)) {
                world = worlds.get(member);
            }
            playerMoved(member, world, null);
        }
    }

    /** Stops every session of one region, keeping membership. */
    public void stopRegion(String regionName) {
        SyncRegionSession sync = syncSessions.remove(regionName);
        if (sync != null) {
            sync.shutdown();
        }
        for (OnEntryPlayerSession session : List.copyOf(onEntrySessions.values())) {
            if (session.regionName().equals(regionName)
                    && onEntrySessions.remove(session.participants().get(0), session)) {
                session.shutdown();
            }
        }
    }

    /** Restarts every session of one region from its playlist beginning. */
    public void startRegion(GroupRegion region) {
        regionUpdated(region);
    }

    /** Stops every Group-owned session and clears membership. */
    public void shutdown() {
        closed = true;
        for (SyncRegionSession session : syncSessions.values()) {
            session.shutdown();
        }
        syncSessions.clear();
        for (OnEntryPlayerSession session : onEntrySessions.values()) {
            session.shutdown();
        }
        onEntrySessions.clear();
        membership.clear();
        worlds.clear();
        tokens.clear();
        playerLocks.clear();
    }

    // ------------------------------------------------------------------
    // Controls
    // ------------------------------------------------------------------

    public boolean next(String regionName) {
        SyncRegionSession sync = syncSessions.get(regionName);
        if (sync != null) {
            return sync.next();
        }
        boolean moved = false;
        for (OnEntryPlayerSession session : onEntrySessions.values()) {
            if (session.regionName().equals(regionName)) {
                moved |= session.next();
            }
        }
        return moved;
    }

    public boolean previous(String regionName) {
        SyncRegionSession sync = syncSessions.get(regionName);
        if (sync != null) {
            return sync.previous();
        }
        boolean moved = false;
        for (OnEntryPlayerSession session : onEntrySessions.values()) {
            if (session.regionName().equals(regionName)) {
                moved |= session.previous();
            }
        }
        return moved;
    }

    public void setRepeat(String regionName, RepeatMode repeat) {
        SyncRegionSession sync = syncSessions.get(regionName);
        if (sync != null) {
            sync.setRepeat(repeat);
        }
        for (OnEntryPlayerSession session : onEntrySessions.values()) {
            if (session.regionName().equals(regionName)) {
                session.setRepeat(repeat);
            }
        }
    }

    // ------------------------------------------------------------------
    // Inspection
    // ------------------------------------------------------------------

    /** The live status of a region, aggregating ON_ENTRY sessions. */
    public GroupStatus status(GroupRegion region) {
        SyncRegionSession sync = syncSessions.get(region.name());
        if (sync != null) {
            return sync.status(region);
        }
        List<OnEntryPlayerSession> entries = onEntrySessions.values().stream()
                .filter(session -> session.regionName().equals(region.name()))
                .sorted(Comparator.comparing(session -> session.participants().get(0)))
                .toList();
        if (entries.isEmpty()) {
            return GroupStatus.idle(region);
        }
        List<UUID> participants = entries.stream()
                .flatMap(session -> session.participants().stream()).toList();
        OnEntryPlayerSession first = entries.get(0);
        return new GroupStatus(region.name(), region.mode(), region.playlist(), region.repeat(),
                entries.stream().anyMatch(GroupPlaybackSession::isActive), first.currentSong(),
                first.positionSeconds(), participants,
                entries.stream().mapToInt(session -> session.status(region).queuedSongs()).sum(),
                first.status(region).lastError());
    }

    /** Every live session as a status, one per region (SYNC) or player (ON_ENTRY). */
    public List<GroupStatus> activeStatuses(Map<String, GroupRegion> regions) {
        List<GroupStatus> statuses = new ArrayList<>();
        for (SyncRegionSession session : syncSessions.values()) {
            GroupRegion region = regions.get(session.regionName());
            if (region != null) {
                statuses.add(session.status(region));
            }
        }
        for (OnEntryPlayerSession session : onEntrySessions.values()) {
            GroupRegion region = regions.get(session.regionName());
            if (region != null) {
                statuses.add(session.status(region));
            }
        }
        return statuses;
    }

    /** The live ON_ENTRY sessions (one per player). */
    public List<OnEntryPlayerSession> onEntrySessions() {
        return List.copyOf(onEntrySessions.values());
    }

    // ------------------------------------------------------------------
    // PlaybackListener
    // ------------------------------------------------------------------

    @Override
    public void onFinish(PlaybackSession finished) {
        if (finished == null || finished.getId() == null) {
            return;
        }
        for (SyncRegionSession session : syncSessions.values()) {
            if (session.owns(finished.getId())) {
                session.handleFinish(finished.getId());
                advanceObserver.accept(session.regionName());
                return;
            }
        }
        OnEntryPlayerSession entry = onEntrySessions.get(finished.getPlayerId());
        if (entry != null && entry.owns(finished.getId())) {
            entry.handleFinish(finished.getId());
            advanceObserver.accept(entry.regionName());
        }
    }

    // ------------------------------------------------------------------
    // Tokens
    // ------------------------------------------------------------------

    private long bumpToken(UUID playerId) {
        return tokens.merge(playerId, 1L, Long::sum);
    }

    private long token(UUID playerId) {
        return tokens.getOrDefault(playerId, 0L);
    }

    private Object lockFor(UUID playerId) {
        return playerLocks.computeIfAbsent(playerId, ignored -> new Object());
    }
}
