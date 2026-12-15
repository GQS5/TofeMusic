package com.tofemusic.settings;

/**
 * The per-player preferences a Settings row can change. Each key maps to
 * exactly one field of {@link PlayerSettings}; rows carry one of these keys so
 * the GUI can turn a click into a typed {@link SettingsAPI} call without ever
 * seeing the settings store.
 */
public enum SettingKey {

    /** Volume as a percentage, 0-100 in steps of 10 (clamped at the bounds). */
    VOLUME,

    /** Playback speed from the fixed set {0.5, 0.75, 1.0, 1.25, 1.5, 2.0}. */
    SPEED,

    /** Session repeat mode (Off / One / All). */
    REPEAT,

    /** Shuffle on/off. */
    SHUFFLE,

    /** Whether the now-playing overlay is shown. */
    OVERLAY_ENABLED,

    /** The overlay channel (ActionBar / BossBar / Off). */
    OVERLAY_STYLE,

    /** Resume the last song on rejoin. */
    AUTO_RESUME,

    /** Advance to the next song automatically. */
    AUTO_PLAY_NEXT,

    /** Songs per page in the library browser. */
    PAGE_SIZE,

    /** Whether the persistent progress action bar is shown. */
    ACTION_BAR,

    /** Whether region/disco music plays for this player. */
    DISCO
}
