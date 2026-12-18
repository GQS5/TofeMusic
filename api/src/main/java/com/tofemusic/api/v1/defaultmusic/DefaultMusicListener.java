package com.tofemusic.api.v1.defaultmusic;

import java.util.UUID;

/**
 * Default Music events. Override only what you need; new callbacks are added
 * as default methods in minor versions.
 *
 * <h2>Callback context</h2>
 * <p>Callbacks run synchronously on the thread that made the change: the
 * storage I/O thread for assignment changes, a player's entity thread or the
 * playback owner thread for source changes. Do not block, do not touch
 * {@code Player} state directly, and schedule follow-up work yourself. An
 * exception thrown by a callback is logged and does not affect TofeMusic or
 * other listeners.</p>
 *
 * @since 1.0
 */
public interface DefaultMusicListener {

    /** A global or world assignment, the fade duration or the repeat mode changed. */
    default void onAssignmentsChanged(DefaultAssignments assignments, DefaultMusicSettings settings) {
    }

    /** A player's music source changed: a transition started, finished or was superseded. */
    default void onSourceChanged(MusicSource source) {
    }

    /** A playlist or song could not be played for a player; TofeMusic already told the player. */
    default void onPlaybackProblem(UUID playerId, String message) {
    }
}
