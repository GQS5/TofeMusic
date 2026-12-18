package com.tofemusic.api.v1.group;

/**
 * How a Music Disco region plays its playlist. The semantics below are part of
 * the API contract.
 *
 * @since 1.0
 */
public enum PlaybackMode {

    /**
     * One shared timeline per region.
     * <ul>
     *   <li>The first participant starts the playlist from the beginning.</li>
     *   <li>New participants join at the current position.</li>
     *   <li>When the last participant leaves, the session stops completely.</li>
     *   <li>The next entry after that starts the playlist from the beginning.</li>
     * </ul>
     */
    SYNC,

    /**
     * One independent timeline per player.
     * <ul>
     *   <li>Every entrant starts the region playlist from the beginning.</li>
     *   <li>Leaving stops only that player's session.</li>
     *   <li>Re-entry starts a fresh session.</li>
     * </ul>
     */
    ON_ENTRY
}
