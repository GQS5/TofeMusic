package com.tofemusic.gui;

import org.bukkit.entity.Player;

/** Opens the GUI menus; implemented by {@link GuiManager}. */
public interface GuiLauncher {

    /** Opens the player menu; false when the GUI is disabled. */
    boolean open(Player player);

    /**
     * Opens the administrator menu (Music Disco and Default Music). Returns
     * false only when the GUI is disabled; refusals (permission, Group mode
     * off) are reported to the player and return true.
     */
    default boolean openAdmin(Player player) {
        return false;
    }
}
