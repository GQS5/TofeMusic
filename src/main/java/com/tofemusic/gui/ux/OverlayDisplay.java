package com.tofemusic.gui.ux;

import java.util.UUID;

/**
 * Player-agnostic sink for overlay text. Implementations own the actual
 * display channel (action bar, boss bar, ...) and any threading concerns; the
 * overlay logic only ever talks to this interface, so it stays testable.
 */
public interface OverlayDisplay {

    /**
     * Shows {@code formattedText} to the player. {@code progress} is the fade
     * alpha in [0, 1] and doubles as a boss-bar progress hint.
     */
    void show(UUID playerId, String formattedText, double progress);

    /** Hides whatever the overlay was showing for the player. */
    void clear(UUID playerId);
}
