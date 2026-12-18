package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The Group module's developer API, published through the core
 * {@code ServiceRegistry}.
 *
 * <h2>Thread affinity</h2>
 * <ul>
 *   <li>Queries ({@link #regions}, {@link #region}, {@link #status},
 *       {@link #sessions}) are in-memory and return immediately from any
 *       thread.</li>
 *   <li>Mutations return a {@link CompletableFuture} that completes on the
 *       thread that finished the storage write (the storage I/O thread) or
 *       immediately for a validation refusal. The in-memory change is applied
 *       before the future completes.</li>
 *   <li>{@link GroupListener} callbacks run on the thread that changed the
 *       state (server/entity thread or storage thread); they must not block.</li>
 *   <li>The API never touches Bukkit {@code Player} state; region sessions use
 *       the engine's thread-safe contract, so it is Folia-safe.</li>
 * </ul>
 */
public interface GroupPlaybackService {

    /** Creates a region; the playlist may be null (assigned later). */
    CompletableFuture<GroupResult> createRegion(String name, UUID worldId, RegionBounds bounds,
                                                GroupPlaybackMode mode, String playlist,
                                                RepeatMode repeat);

    /** Deletes a region and stops everything it owned. */
    CompletableFuture<GroupResult> deleteRegion(String name);

    /** Assigns or replaces a region playlist (validated against the shared storage). */
    CompletableFuture<GroupResult> assignPlaylist(String name, String playlist);

    /** Changes the playback mode; active playback restarts in the new mode. */
    CompletableFuture<GroupResult> setMode(String name, GroupPlaybackMode mode);

    /** Changes the repeat mode of an existing region and its live sessions. */
    CompletableFuture<GroupResult> setRepeat(String name, RepeatMode repeat);

    /** Marks a region silent (suppresses region and default music) or audible again. */
    CompletableFuture<GroupResult> setSilent(String name, boolean silent);

    /** Starts (or restarts) the region's music for everyone inside. */
    CompletableFuture<GroupResult> start(String name);

    /** Stops the region's music; membership is kept. */
    CompletableFuture<GroupResult> stop(String name);

    /** Next song for the region's session(s). */
    CompletableFuture<GroupResult> next(String name);

    /** Previous song for the region's session(s). */
    CompletableFuture<GroupResult> previous(String name);

    List<GroupRegion> regions();

    Optional<GroupRegion> region(String name);

    Optional<GroupStatus> status(String name);

    /** Every live session, as statuses. */
    List<GroupStatus> sessions();

    /** The region the player is currently a member of, if any. */
    default Optional<String> regionOf(UUID playerId) {
        return Optional.empty();
    }

    /** The players currently inside the region (a snapshot). */
    default java.util.Set<UUID> membersOf(String regionName) {
        return java.util.Set.of();
    }

    void addListener(GroupListener listener);

    void removeListener(GroupListener listener);
}
