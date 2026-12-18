package com.tofemusic.api.v1.group;

/**
 * Region lifecycle, session and membership events. Override only what you
 * need; new callbacks are added as default methods in minor versions.
 *
 * <h2>Callback context</h2>
 * <p>Callbacks run synchronously on the thread that made the change: a
 * player's entity thread (membership, Folia), the main or global region
 * thread (commands), the storage I/O thread (region saved or deleted after a
 * write) or the playback owner thread (song advanced). Do not block, do not
 * touch {@code Player} or world state directly, and schedule follow-up work
 * with the Bukkit/Folia scheduler. Event data is immutable and identifies
 * players by UUID. An exception thrown by a callback is logged and does not
 * affect TofeMusic or other listeners.</p>
 *
 * @since 1.0
 */
public interface GroupListener {

    /** A region was created or changed (after the change was persisted). */
    default void onRegionSaved(Region region) {
    }

    /** A region was deleted (after the removal was persisted). */
    default void onRegionDeleted(String regionName) {
    }

    /** A region session started, advanced, failed or stopped; see the status. */
    default void onSessionChanged(RegionStatus status) {
    }

    /** A player entered, left or changed region, or left the server while in one. */
    default void onMembershipChanged(MembershipChange change) {
    }
}
