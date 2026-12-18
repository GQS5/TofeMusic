package com.tofemusic.modules.group;

import java.util.UUID;

/**
 * Events of the Default Music system. Handlers run on the thread that changed
 * the state (an entity thread, the playback owner thread, or the storage I/O
 * thread for assignment changes) and must stay short and must not block.
 */
public interface DefaultMusicListener {

    /** A global/world assignment, fade duration or repeat mode changed. */
    default void onAssignmentsChanged(DefaultMusicAssignment assignment, DefaultMusicConfig config) {
    }

    /** A player's source changed (transition started, finished, superseded). */
    default void onSourceChanged(PlayerMusicSourceState state) {
    }

    /** A playlist or track could not be played; the player was told what happened. */
    default void onPlaybackProblem(UUID playerId, String message) {
    }
}
