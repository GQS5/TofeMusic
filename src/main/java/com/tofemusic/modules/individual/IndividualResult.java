package com.tofemusic.modules.individual;

/**
 * The explicit outcome of an {@link IndividualPlaybackService} call. Every
 * variant is immutable, so a result can cross threads safely.
 *
 * <p>Failures are never swallowed into a boolean: {@link Rejected} carries a
 * machine-readable {@link Reason} and the offending value.</p>
 */
public sealed interface IndividualResult permits IndividualResult.Playing,
        IndividualResult.Queued, IndividualResult.Removed, IndividualResult.Cleared,
        IndividualResult.Stopped, IndividualResult.Paused, IndividualResult.Resumed,
        IndividualResult.Rejected {

    /** A song (or the first song of a playlist) started. */
    record Playing(String songId) implements IndividualResult {
    }

    /** A song was appended to the queue at the 1-based {@code position}. */
    record Queued(String songId, int position) implements IndividualResult {
    }

    /** A queued song was removed from the 1-based {@code position}. */
    record Removed(String songId, int position) implements IndividualResult {
    }

    /** The queue was emptied; {@code removedCount} entries were dropped. */
    record Cleared(int removedCount) implements IndividualResult {
    }

    record Stopped() implements IndividualResult {
    }

    record Paused() implements IndividualResult {
    }

    record Resumed() implements IndividualResult {
    }

    /** The requested action could not run; {@code detail} names what was wrong. */
    record Rejected(Reason reason, String detail) implements IndividualResult {

        public Rejected {
            reason = reason == null ? Reason.INVALID_ARGUMENT : reason;
            detail = detail == null ? "" : detail;
        }
    }

    /** Why an action was rejected. */
    enum Reason {
        /** The song id is not in the shared library. */
        UNKNOWN_SONG,
        /** The player has no live playback session. */
        NOTHING_PLAYING,
        /** The player has no Individual session (queue/next/previous need one). */
        NO_SESSION,
        /** There is nothing to skip to or remove. */
        EMPTY_QUEUE,
        /** The playlist does not exist (or is not visible to this player). */
        PLAYLIST_NOT_FOUND,
        /** The playlist exists but has no songs. */
        PLAYLIST_EMPTY,
        /** The argument was missing or out of range. */
        INVALID_ARGUMENT,
        /** The shared storage could not be read. */
        STORAGE_FAILURE,
        /** The engine refused or failed to start the song. */
        PLAYBACK_FAILED,
        /** A newer action replaced this one before it completed. */
        REPLACED
    }
}
