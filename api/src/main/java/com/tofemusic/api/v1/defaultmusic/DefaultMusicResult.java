package com.tofemusic.api.v1.defaultmusic;

import java.util.Objects;
import java.util.UUID;

/**
 * The explicit outcome of a {@link DefaultMusicService} operation. Immutable.
 * The set of variants is fixed for API major version 1; {@link Reason} may
 * gain constants in a minor version.
 *
 * @since 1.0
 */
public sealed interface DefaultMusicResult permits DefaultMusicResult.Applied,
        DefaultMusicResult.TransitionRequested, DefaultMusicResult.Rejected {

    /** True for every variant except {@link Rejected}. */
    default boolean isSuccess() {
        return !(this instanceof Rejected);
    }

    /** The assignment or setting changed and was persisted; both snapshots are current. */
    record Applied(DefaultAssignments assignments, DefaultMusicSettings settings)
            implements DefaultMusicResult {
        public Applied {
            Objects.requireNonNull(assignments, "assignments");
            Objects.requireNonNull(settings, "settings");
        }
    }

    /** The player's source will be re-evaluated; {@code source} is the state when it was scheduled. */
    record TransitionRequested(UUID playerId, MusicSource source) implements DefaultMusicResult {
        public TransitionRequested {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(source, "source");
        }
    }

    /** The operation did not run, or failed; {@code detail} names the offending value. */
    record Rejected(Reason reason, String detail) implements DefaultMusicResult {
        public Rejected {
            Objects.requireNonNull(reason, "reason");
            detail = detail == null ? "" : detail;
        }
    }

    /**
     * Why a Default Music operation was rejected.
     *
     * @since 1.0
     */
    enum Reason {
        /** The service handle is no longer valid (module disabled or reloaded, plugin shut down). */
        UNAVAILABLE,
        /** A required argument was null, blank or out of range. */
        INVALID_ARGUMENT,
        /** No loaded world has this UUID. */
        INVALID_WORLD,
        /** The player is not online. */
        PLAYER_OFFLINE,
        /** The playlist does not exist. */
        PLAYLIST_NOT_FOUND,
        /** The playlist has no songs. */
        PLAYLIST_EMPTY,
        /** Default Music storage has not finished loading, or could not be loaded. */
        NOT_READY,
        /** The change could not be persisted; the in-memory state was rolled back. */
        STORAGE_FAILURE,
        /** An unexpected internal error; {@code detail} has the message. Report it. */
        INTERNAL_ERROR
    }
}
