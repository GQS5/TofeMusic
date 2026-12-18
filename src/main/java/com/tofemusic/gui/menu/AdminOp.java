package com.tofemusic.gui.menu;

/** The explicit administrator operations an admin GUI slot can carry. */
public enum AdminOp {
    // Region controls
    START,
    STOP,
    NEXT,
    PREVIOUS,
    CYCLE_MODE,
    CYCLE_REPEAT,
    TOGGLE_SILENT,
    ASSIGN_PLAYLIST,
    DELETE,
    // Default Music
    FADE_UP,
    FADE_DOWN,
    DEFAULT_REPEAT,
    CLEAR_TARGET,
    // Region creation
    SET_POS1,
    SET_POS2,
    CLEAR_SELECTION,
    CREATE
}
