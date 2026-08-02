package com.tofemusic.gui.ux;

import java.util.UUID;

/**
 * Player-agnostic sink for the persistent action bar. Implementations own the
 * display channel and any threading concerns, so the bar logic stays testable
 * without a live server.
 */
public interface ActionBarDisplay {

    /** Sends a MiniMessage-formatted line to the player's action bar. */
    void show(UUID playerId, String miniMessage);

    /** Clears the persistent action bar for the player. */
    void clear(UUID playerId);
}