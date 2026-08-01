package com.tofemusic.settings;

/**
 * The channel used to show the now-playing overlay. Defined here (rather than
 * in the GUI package) so the settings feature is an independent data concern,
 * exactly like stats/favorites/playlists: the settings package never imports
 * the GUI, the engine, or Bukkit.
 */
public enum OverlayStyle {
    ACTIONBAR,
    BOSSBAR,
    OFF
}
