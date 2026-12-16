package com.tofemusic.gui.menu;

public sealed interface MenuAction permits MenuAction.Open, MenuAction.OpenSettingsCategory,
        MenuAction.Back, MenuAction.NextPage, MenuAction.PreviousPage, MenuAction.Refresh,
        MenuAction.PlaySong, MenuAction.Repeat, MenuAction.ToggleFavorite, MenuAction.OpenFavorites,
        MenuAction.NextSetting, MenuAction.PreviousSetting, MenuAction.PreviousTrack,
        MenuAction.NextTrack {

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

    /** Player bar Previous: previous track of the active playlist session. */
    record PreviousTrack() implements MenuAction {}

    /** Player bar Next: next track of the active playlist session. */
    record NextTrack() implements MenuAction {}
}
