package com.tofemusic.api.v1.group;

import java.util.Objects;

/**
 * The explicit outcome of a {@link GroupMusicService} operation. Immutable.
 * The set of variants is fixed for API major version 1; {@link Reason} may
 * gain constants in a minor version.
 *
 * @since 1.0
 */
public sealed interface GroupResult permits GroupResult.RegionSaved, GroupResult.RegionDeleted,
        GroupResult.Started, GroupResult.Stopped, GroupResult.Advanced, GroupResult.Rejected {

    /** True for every variant except {@link Rejected}. */
    default boolean isSuccess() {
        return !(this instanceof Rejected);
    }

    /** A region was created or updated, and the change was persisted. */
    record RegionSaved(Region region) implements GroupResult {
        public RegionSaved {
            Objects.requireNonNull(region, "region");
        }
    }

    /** A region was deleted, and the removal was persisted. */
    record RegionDeleted(String regionName) implements GroupResult {
        public RegionDeleted {
            Objects.requireNonNull(regionName, "regionName");
        }
    }

    /**
     * The region's music was started or restarted for everyone inside. A region
     * without participants reports {@code sessionActive == false}: it starts on
     * the next entry.
     */
    record Started(RegionStatus status) implements GroupResult {
        public Started {
            Objects.requireNonNull(status, "status");
        }
    }

    /** The region's music stopped; membership is kept. */
    record Stopped(String regionName) implements GroupResult {
        public Stopped {
            Objects.requireNonNull(regionName, "regionName");
        }
    }

    /** The region moved to another song. */
    record Advanced(RegionStatus status) implements GroupResult {
        public Advanced {
            Objects.requireNonNull(status, "status");
        }
    }

    /** The operation did not run, or failed; {@code detail} names the offending value. */
    record Rejected(Reason reason, String detail) implements GroupResult {
        public Rejected {
            Objects.requireNonNull(reason, "reason");
            detail = detail == null ? "" : detail;
        }
    }

    /**
     * Why a Group operation was rejected.
     *
     * @since 1.0
     */
    enum Reason {
        /** The service handle is no longer valid (module disabled or reloaded, plugin shut down). */
        UNAVAILABLE,
        /** A required argument was null or out of range. */
        INVALID_ARGUMENT,
        /** The region name is not 1-32 characters of a-z, 0-9, '_' or '-'. */
        INVALID_NAME,
        /** No loaded world has this UUID. */
        INVALID_WORLD,
        /** The bounds are invalid or larger than the configured maximum volume. */
        INVALID_BOUNDS,
        /** A region with this name already exists. */
        REGION_EXISTS,
        /** No region has this name. */
        REGION_NOT_FOUND,
        /** The bounds overlap another region in the same world. */
        OVERLAP,
        /** The configured maximum number of regions is reached. */
        LIMIT_REACHED,
        /** The playlist does not exist. */
        PLAYLIST_NOT_FOUND,
        /** The playlist has no songs. */
        PLAYLIST_EMPTY,
        /** The region has no running session to advance. */
        NO_SESSION,
        /** Region storage has not finished loading, or could not be loaded. */
        NOT_READY,
        /** The change could not be persisted; the in-memory state was rolled back. */
        STORAGE_FAILURE,
        /** An unexpected internal error; {@code detail} has the message. Report it. */
        INTERNAL_ERROR
    }
}
