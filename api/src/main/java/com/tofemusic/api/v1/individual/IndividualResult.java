package com.tofemusic.api.v1.individual;

import com.tofemusic.api.v1.RepeatMode;

import java.util.Objects;

/**
 * The explicit outcome of an {@link IndividualMusicService} operation. Every
 * variant is an immutable record, so a result can cross threads.
 *
 * <p>Failures are never hidden in a boolean or a silently successful value:
 * every failure is a {@link Rejected} with a machine-readable
 * {@link Reason}. The set of variants is fixed for API major version 1;
 * {@link Reason} may gain constants in a minor version, so keep a
 * {@code default} branch when switching on it.</p>
 *
 * <pre>{@code
 * switch (result) {
 *     case IndividualResult.Playing playing -> ...;
 *     case IndividualResult.Rejected rejected -> log(rejected.reason(), rejected.detail());
 *     default -> { }
 * }
 * }</pre>
 *
 * @since 1.0
 */
public sealed interface IndividualResult permits IndividualResult.Playing,
        IndividualResult.Queued, IndividualResult.Removed, IndividualResult.Cleared,
        IndividualResult.Stopped, IndividualResult.Paused, IndividualResult.Resumed,
        IndividualResult.VolumeSet, IndividualResult.SpeedSet, IndividualResult.RepeatSet,
        IndividualResult.FavoriteSet, IndividualResult.FadeRequested, IndividualResult.Rejected {

    /** True for every variant except {@link Rejected}. */
    default boolean isSuccess() {
        return !(this instanceof Rejected);
    }

    /** A song (or the first song of a playlist) started. */
    record Playing(String songId) implements IndividualResult {
        public Playing {
            Objects.requireNonNull(songId, "songId");
        }
    }

    /** A song was appended to the queue at the 1-based {@code position}. */
    record Queued(String songId, int position) implements IndividualResult {
        public Queued {
            Objects.requireNonNull(songId, "songId");
        }
    }

    /** A queued song was removed from the 1-based {@code position}. */
    record Removed(String songId, int position) implements IndividualResult {
        public Removed {
            Objects.requireNonNull(songId, "songId");
        }
    }

    /** The queue was emptied; {@code removedCount} entries were dropped. */
    record Cleared(int removedCount) implements IndividualResult {
    }

    /** Playback stopped and the player's Individual session ended. */
    record Stopped() implements IndividualResult {
    }

    /** Playback is paused at its current position. */
    record Paused() implements IndividualResult {
    }

    /** Playback continues from where it was paused. */
    record Resumed() implements IndividualResult {
    }

    /** The volume preference now has this value (0-100, after clamping). */
    record VolumeSet(int volume) implements IndividualResult {
    }

    /** The speed preference now has this value (after snapping to an allowed step). */
    record SpeedSet(double speed) implements IndividualResult {
    }

    /** The repeat mode now has this value. */
    record RepeatSet(RepeatMode repeat) implements IndividualResult {
        public RepeatSet {
            Objects.requireNonNull(repeat, "repeat");
        }
    }

    /**
     * The song's favorite flag now has {@code favorite}; {@code changed} is false
     * when it already had that value.
     */
    record FavoriteSet(String songId, boolean favorite, boolean changed) implements IndividualResult {
        public FavoriteSet {
            Objects.requireNonNull(songId, "songId");
        }
    }

    /**
     * A fade was handed to the engine. {@code fadeIn} tells which direction. The
     * fade itself runs over time; this result does not wait for it to finish.
     */
    record FadeRequested(boolean fadeIn) implements IndividualResult {
    }

    /** The operation did not run, or failed; {@code detail} names the offending value. */
    record Rejected(Reason reason, String detail) implements IndividualResult {
        public Rejected {
            Objects.requireNonNull(reason, "reason");
            detail = detail == null ? "" : detail;
        }
    }

    /**
     * Why an Individual operation was rejected.
     *
     * @since 1.0
     */
    enum Reason {
        /** The service handle is no longer valid (module disabled or reloaded, plugin shut down). */
        UNAVAILABLE,
        /** The player is not online, so their session and data are not loaded. */
        PLAYER_OFFLINE,
        /** A required argument was null, blank or out of range. */
        INVALID_ARGUMENT,
        /** The song id is not in the song library. */
        UNKNOWN_SONG,
        /** The playlist does not exist or is not visible to this player. */
        PLAYLIST_NOT_FOUND,
        /** The playlist exists but has no songs. */
        PLAYLIST_EMPTY,
        /** Nothing is playing for the player. */
        NOTHING_PLAYING,
        /** The player has no Individual session (queue, next and previous need one). */
        NO_SESSION,
        /** There is nothing to skip to or remove. */
        EMPTY_QUEUE,
        /** Stored player data could not be read or written. */
        STORAGE_FAILURE,
        /** The playback engine refused or failed to start the song. */
        PLAYBACK_FAILED,
        /** A newer request for the same player replaced this one before it finished. */
        REPLACED,
        /** An unexpected internal error; {@code detail} has the message. Report it. */
        INTERNAL_ERROR
    }
}
