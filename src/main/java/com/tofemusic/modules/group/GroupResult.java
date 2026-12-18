package com.tofemusic.modules.group;

/**
 * Explicit outcome of a Group API call. Failures carry a machine-readable
 * reason and the offending value - never an ambiguous boolean.
 */
public sealed interface GroupResult permits GroupResult.RegionSaved,
        GroupResult.RegionDeleted, GroupResult.Started, GroupResult.Stopped,
        GroupResult.Advanced, GroupResult.Rejected {

    /** A region was created or updated (and persisted). */
    record RegionSaved(GroupRegion region) implements GroupResult {
    }

    /** A region was removed (and the removal persisted). */
    record RegionDeleted(String name) implements GroupResult {
    }

    /** A region session started (or the region had no playlist/session). */
    record Started(GroupStatus status) implements GroupResult {
    }

    /** A region session stopped. */
    record Stopped(String region) implements GroupResult {
    }

    /** The session moved to another song. */
    record Advanced(GroupStatus status) implements GroupResult {
    }

    /** The action was refused; {@code detail} names what was wrong. */
    record Rejected(Reason reason, String detail) implements GroupResult {

        public Rejected {
            reason = reason == null ? Reason.INVALID_ARGUMENT : reason;
            detail = detail == null ? "" : detail;
        }
    }

    enum Reason {
        REGION_EXISTS,
        REGION_NOT_FOUND,
        INVALID_NAME,
        INVALID_BOUNDS,
        OVERLAP,
        LIMIT_REACHED,
        PLAYLIST_NOT_FOUND,
        PLAYLIST_EMPTY,
        STORAGE_FAILURE,
        NOT_READY,
        NO_SESSION,
        INVALID_ARGUMENT
    }
}
