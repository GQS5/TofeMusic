package com.tofemusic.modules.group;

import java.util.UUID;

/**
 * Explicit outcome of a Default Music API call - never an ambiguous boolean.
 */
public sealed interface DefaultMusicResult permits DefaultMusicResult.Applied,
        DefaultMusicResult.TransitionRequested, DefaultMusicResult.Rejected {

    /** The assignment or configuration changed (and was persisted when storage exists). */
    record Applied(DefaultMusicAssignment assignment, DefaultMusicConfig config)
            implements DefaultMusicResult {
    }

    /** A source re-evaluation was scheduled for one player. */
    record TransitionRequested(UUID playerId, PlayerMusicSourceState state)
            implements DefaultMusicResult {
    }

    /** The call was refused; {@code detail} names the offending value. */
    record Rejected(Reason reason, String detail) implements DefaultMusicResult {

        public Rejected {
            reason = reason == null ? Reason.INVALID_ARGUMENT : reason;
            detail = detail == null ? "" : detail;
        }
    }

    enum Reason {
        INVALID_ARGUMENT,
        PLAYLIST_NOT_FOUND,
        PLAYLIST_EMPTY,
        WORLD_NOT_FOUND,
        STORAGE_FAILURE,
        NOT_READY
    }
}
