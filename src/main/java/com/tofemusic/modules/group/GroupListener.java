package com.tofemusic.modules.group;

/** Lifecycle and playback events for integrations. Handlers must stay short. */
public interface GroupListener {

    /** A region was created or changed. */
    default void onRegionSaved(GroupRegion region) {
    }

    /** A region was deleted. */
    default void onRegionDeleted(String name) {
    }

    /** A region session started, advanced, failed or stopped (see the status). */
    default void onSessionChanged(GroupStatus status) {
    }

    /**
     * A player entered, left or changed region. {@code previous} and
     * {@code current} are region names or null; {@code quit} is true when the
     * player left the server. Runs on the thread that observed the movement
     * (the player's entity thread on Folia).
     */
    default void onMembershipChanged(java.util.UUID playerId, String previous, String current,
                                     boolean quit) {
    }
}
