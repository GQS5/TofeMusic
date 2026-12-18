package com.tofemusic.api.v1.group;

import com.tofemusic.api.v1.MusicService;
import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.ServiceUnavailableException;
import com.tofemusic.api.v1.Subscription;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/**
 * Music Disco regions, available only in Group mode. See {@link PlaybackMode}
 * for the exact SYNC and ON_ENTRY semantics, and {@link Region} for the
 * difference between a silent region and a region without a playlist.
 *
 * <h2>Threads and completion</h2>
 * <ul>
 *   <li><b>Operations</b> return a {@link CompletionStage} of
 *       {@link GroupResult}, may be called from any thread and never block. The
 *       stage never completes exceptionally. Validation failures complete it
 *       immediately on the calling thread. Region changes complete it on the
 *       storage I/O thread after the write; the in-memory change is visible to
 *       queries before the stage completes, and a failed write is rolled back
 *       and reported as {@code STORAGE_FAILURE}. Start, stop, next and previous
 *       complete on the calling thread once the change is handed to the
 *       engine.</li>
 *   <li><b>Queries</b> read in-memory state, return immediately from any
 *       thread and throw {@link ServiceUnavailableException} on an invalid
 *       handle.</li>
 *   <li>No method touches {@code Player} or world objects; players and worlds
 *       are UUIDs. Worlds are checked against the server's loaded worlds.</li>
 * </ul>
 *
 * @since 1.0
 */
public interface GroupMusicService extends MusicService {

    // ------------------------------------------------------------------
    // Region definition (persisted)
    // ------------------------------------------------------------------

    /**
     * Creates a region. {@code playlist} may be null (assign one later);
     * {@code mode} and {@code repeat} default to SYNC and OFF when null.
     * Completes with {@link GroupResult.RegionSaved}, or {@code INVALID_NAME},
     * {@code INVALID_WORLD}, {@code INVALID_BOUNDS}, {@code REGION_EXISTS},
     * {@code OVERLAP}, {@code LIMIT_REACHED}, {@code NOT_READY} or
     * {@code STORAGE_FAILURE}.
     *
     * <p>The playlist name given here is stored as is, without checking that
     * it exists. To validate it, create the region without a playlist and then
     * call {@link #assignPlaylist}.</p>
     */
    CompletionStage<GroupResult> createRegion(String name, UUID worldId, RegionBounds bounds,
                                              PlaybackMode mode, String playlist, RepeatMode repeat);

    /** Deletes a region and stops everything it played. Completes with {@link GroupResult.RegionDeleted}. */
    CompletionStage<GroupResult> deleteRegion(String name);

    /**
     * Assigns or replaces the region playlist. The playlist must exist and must
     * not be empty. Completes with {@link GroupResult.RegionSaved}.
     */
    CompletionStage<GroupResult> assignPlaylist(String name, String playlist);

    /** Changes SYNC / ON_ENTRY; active playback restarts in the new mode. */
    CompletionStage<GroupResult> setMode(String name, PlaybackMode mode);

    /** Changes the repeat mode of the region and its live sessions. */
    CompletionStage<GroupResult> setRepeat(String name, RepeatMode repeat);

    /** Makes the region a quiet zone, or audible again. See {@link Region}. */
    CompletionStage<GroupResult> setSilent(String name, boolean silent);

    // ------------------------------------------------------------------
    // Playback control (not persisted)
    // ------------------------------------------------------------------

    /** Starts or restarts the region's music for everyone inside. Completes with {@link GroupResult.Started}. */
    CompletionStage<GroupResult> start(String name);

    /** Stops the region's music; players stay members. Completes with {@link GroupResult.Stopped}. */
    CompletionStage<GroupResult> stop(String name);

    /** Next song. Completes with {@link GroupResult.Advanced} or {@code NO_SESSION}. */
    CompletionStage<GroupResult> next(String name);

    /** Previous song. Completes with {@link GroupResult.Advanced} or {@code NO_SESSION}. */
    CompletionStage<GroupResult> previous(String name);

    // ------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------

    /** Every region (unmodifiable snapshot). */
    List<Region> regions();

    /** One region by name (case-insensitive). */
    Optional<Region> region(String name);

    /** The region containing a block position, if any. */
    Optional<Region> regionAt(UUID worldId, int x, int y, int z);

    /** A region with its live session, by name. */
    Optional<RegionStatus> status(String name);

    /** Every region that has a running session. */
    List<RegionStatus> activeSessions();

    /** The region the player is currently a member of, if any. */
    Optional<String> regionOf(UUID playerId);

    /** The players currently inside a region (unmodifiable, empty for an unknown region). */
    Set<UUID> participants(String regionName);

    // ------------------------------------------------------------------
    // Events
    // ------------------------------------------------------------------

    /**
     * Registers a listener for this handle's lifetime. The subscription is
     * cancelled automatically when the handle becomes invalid. On an invalid
     * handle it returns an inactive subscription and registers nothing.
     */
    Subscription addListener(GroupListener listener);
}
