package com.tofemusic.gui.menu;

/**
 * The only click kinds that may trigger a GUI action. Everything else (number
 * keys, double-click collection, drops, middle/creative clicks, off-hand swaps)
 * is cancelled without an action.
 */
public enum GuiClick {
    LEFT,
    RIGHT,
    SHIFT_LEFT,
    SHIFT_RIGHT;

    public boolean isRight() {
        return this == RIGHT || this == SHIFT_RIGHT;
    }

    public boolean isShift() {
        return this == SHIFT_LEFT || this == SHIFT_RIGHT;
    }

    /**
     * Resolves what a click does on a slot whose primary (left-click) action is
     * {@code left}. Pure, so the mapping is unit-testable:
     * <ul>
     *   <li>right-click: song rows toggle the favorite, settings rows step back,
     *       the fade card steps down;</li>
     *   <li>shift-left: song rows are queued instead of played;</li>
     *   <li>anything else behaves like the plain click of the same button.</li>
     * </ul>
     */
    public static MenuAction resolve(MenuAction left, GuiClick click) {
        if (left == null || click == null) {
            return null;
        }
        if (click.isRight()) {
            return remapForRightClick(left);
        }
        if (click == SHIFT_LEFT && left instanceof MenuAction.PlaySong(var song)) {
            return new MenuAction.EnqueueSong(song);
        }
        return left;
    }

    /** Maps a left-click action to what a right-click means on the same slot. */
    public static MenuAction remapForRightClick(MenuAction action) {
        if (action instanceof MenuAction.PlaySong(var songName)) {
            return new MenuAction.ToggleFavorite(songName);
        }
        if (action instanceof MenuAction.NextSetting(var key)) {
            return new MenuAction.PreviousSetting(key);
        }
        if (action instanceof MenuAction.AdminDefaultOp(var op) && op == AdminOp.FADE_UP) {
            return new MenuAction.AdminDefaultOp(AdminOp.FADE_DOWN);
        }
        return action;
    }
}
