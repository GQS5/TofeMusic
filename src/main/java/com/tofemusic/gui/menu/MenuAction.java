package com.tofemusic.gui.menu;

/**
 * Every interactive GUI slot maps to exactly one of these explicit actions.
 * Player actions are executed by {@code PlayerGuiController}, admin actions by
 * {@code AdminGuiController}; a controller ignores the actions of the other.
 */
public sealed interface MenuAction permits MenuAction.Open, MenuAction.OpenSettingsCategory,
        MenuAction.Back, MenuAction.NextPage, MenuAction.PreviousPage, MenuAction.Refresh,
        MenuAction.PlaySong, MenuAction.Repeat, MenuAction.ToggleFavorite, MenuAction.OpenFavorites,
        MenuAction.NextSetting, MenuAction.PreviousSetting, MenuAction.PreviousTrack,
        MenuAction.NextTrack, MenuAction.EnqueueSong, MenuAction.PauseResume, MenuAction.Stop,
        MenuAction.ClearQueue, MenuAction.RemoveFromQueue, MenuAction.Inform,
        MenuAction.AdminOpenRegion, MenuAction.AdminRegionOp, MenuAction.AdminPickPlaylist,
        MenuAction.AdminChooseTarget, MenuAction.AdminDefaultOp, MenuAction.AdminSelectionOp,
        MenuAction.AdminConfirm {

    record Open(String viewId) implements MenuAction {}

    /** Settings hub category card; opens that category's page. */
    record OpenSettingsCategory(String category) implements MenuAction {}

    record Back() implements MenuAction {}

    record NextPage() implements MenuAction {}

    record PreviousPage() implements MenuAction {}

    record Refresh() implements MenuAction {}

    /** Left-click a song row in the Songs menu; plays the selected song. */
    record PlaySong(String songName) implements MenuAction {}

    /** Right-click a song row in the Songs menu; toggles its favorite state. */
    record ToggleFavorite(String songName) implements MenuAction {}

    /** Bar Repeat: toggles repeating the current song on or off. */
    record Repeat() implements MenuAction {}

    /** Main Menu Favorites card; opens the Songs menu in favorites mode. */
    record OpenFavorites() implements MenuAction {}

    /** Settings row left-click; advances the setting to its next value. */
    record NextSetting(String key) implements MenuAction {}

    /** Settings row right-click; moves the setting to its previous value. */
    record PreviousSetting(String key) implements MenuAction {}

    /** Player bar Previous: previous song of the player's Individual session. */
    record PreviousTrack() implements MenuAction {}

    /** Player bar Next: next song of the player's Individual session. */
    record NextTrack() implements MenuAction {}

    /** Shift-left-click a song row: append it to the player's queue. */
    record EnqueueSong(String songName) implements MenuAction {}

    /** Now Playing: pause a playing song or resume a paused one. */
    record PauseResume() implements MenuAction {}

    /** Now Playing: stop playback and end the Individual session. */
    record Stop() implements MenuAction {}

    /** Now Playing: remove every queued song (the current one keeps playing). */
    record ClearQueue() implements MenuAction {}

    /**
     * Now Playing: remove the queued song at the 1-based {@code position}. The
     * song id guards against a queue that moved since the page was rendered.
     */
    record RemoveFromQueue(int position, String songId) implements MenuAction {}

    /** A disabled control: tells the player why, changes nothing. */
    record Inform(String messageKey) implements MenuAction {}

    // ---- Administrator GUI ------------------------------------------------

    /** Opens the detail screen of one Music Disco region. */
    record AdminOpenRegion(String region) implements MenuAction {}

    /** A region control (start, stop, next, mode, delete, ...). */
    record AdminRegionOp(String region, AdminOp op) implements MenuAction {}

    /** Playlist picker: assign {@code playlist} (null removes) to the pending target. */
    record AdminPickPlaylist(String playlist) implements MenuAction {}

    /**
     * Default Music: opens the playlist picker for a target ({@code global} or
     * a world UUID).
     */
    record AdminChooseTarget(String target) implements MenuAction {}

    /** Default Music configuration step. */
    record AdminDefaultOp(AdminOp op) implements MenuAction {}

    /** Region creation through the existing selection model. */
    record AdminSelectionOp(AdminOp op) implements MenuAction {}

    /** Delete confirmation answer. */
    record AdminConfirm(boolean confirmed) implements MenuAction {}
}
