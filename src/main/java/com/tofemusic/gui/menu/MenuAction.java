package com.tofemusic.gui.menu;

public sealed interface MenuAction permits MenuAction.Open, MenuAction.Back, MenuAction.Close,
        MenuAction.NextPage, MenuAction.PreviousPage, MenuAction.GoToPage, MenuAction.Refresh,
        MenuAction.PlaySong, MenuAction.Repeat, MenuAction.Shuffle, MenuAction.Search,
        MenuAction.ClearSearch, MenuAction.ToggleFavorite, MenuAction.OpenFavorites,
        MenuAction.OpenPlaylists, MenuAction.CreatePlaylist, MenuAction.OpenPlaylist,
        MenuAction.EditPlaylist, MenuAction.RenamePlaylist, MenuAction.DeletePlaylist,
        MenuAction.ClearPlaylist, MenuAction.Confirm, MenuAction.Cancel,
        MenuAction.SelectSongForPlaylist, MenuAction.PlayPlaylist, MenuAction.PlayPlaylistAt,
        MenuAction.StopPlaylist,
        MenuAction.SelectAllSongs, MenuAction.ClearAllSongs, MenuAction.NextSetting,
        MenuAction.PreviousSetting, MenuAction.OpenSettingsCategory, MenuAction.PlayPause,
        MenuAction.PreviousTrack, MenuAction.NextTrack, MenuAction.FavoriteCurrent {

    record Open(String viewId) implements MenuAction {}

    /** Settings hub category card; opens that category's page. */
    record OpenSettingsCategory(String category) implements MenuAction {}

    record Back() implements MenuAction {}

    record Close() implements MenuAction {}

    record NextPage() implements MenuAction {}

    record PreviousPage() implements MenuAction {}

    record GoToPage(int page) implements MenuAction {}

    record Refresh() implements MenuAction {}

    /** Left-click a song row in the Songs menu; plays the selected song. */
    record PlaySong(String songName) implements MenuAction {}

    /** Right-click a song row in the Songs menu; toggles its favorite state. */
    record ToggleFavorite(String songName) implements MenuAction {}

    /** Bar Repeat: cycles the active playlist's repeat, or the session repeat when none is active. */
    record Repeat() implements MenuAction {}

    /** Bar Shuffle: toggles the active playlist's shuffle, or plays a random visible song. */
    record Shuffle() implements MenuAction {}

    /** Opens the anvil search prompt. */
    record Search() implements MenuAction {}

    /** Search mode: leave the filtered view and show the full library again. */
    record ClearSearch() implements MenuAction {}

    /** Main Menu Favorites card; opens the Songs menu in favorites mode. */
    record OpenFavorites() implements MenuAction {}

    /** Main Menu Playlists card; opens the playlist browser. */
    record OpenPlaylists() implements MenuAction {}

    /** Playlist browser Create button; opens the create-playlist wizard screen. */
    record CreatePlaylist() implements MenuAction {}

    /** Left-click a playlist row; opens that playlist's view. */
    record OpenPlaylist(String name) implements MenuAction {}

    /** Playlist view Edit button; opens the playlist editor for the named playlist. */
    record EditPlaylist(String name) implements MenuAction {}

    /** Playlist view Rename button; opens the anvil rename prompt for the named playlist. */
    record RenamePlaylist(String name) implements MenuAction {}

    /** Playlist view Delete button; asks for confirmation before deleting the named playlist. */
    record DeletePlaylist(String name) implements MenuAction {}

    /** Asks for confirmation before clearing every song from the named playlist. */
    record ClearPlaylist(String name) implements MenuAction {}

    /** Editor primary / confirm dialog confirm: commits the pending action. */
    record Confirm() implements MenuAction {}

    /** Editor back / confirm dialog cancel: abandons the pending action without an API call. */
    record Cancel() implements MenuAction {}

    /** Editor row click; toggles the song in/out of the ordered selection. */
    record SelectSongForPlaylist(String songName) implements MenuAction {}

    /** Playlist view primary Play; starts playing the named playlist. */
    record PlayPlaylist(String name) implements MenuAction {}

    /** Playlist row click; starts the named playlist at a 1-based song index. */
    record PlayPlaylistAt(String name, int index) implements MenuAction {}

    /** Playlist view primary Stop; stops the player's active playlist session. */
    record StopPlaylist() implements MenuAction {}

    /** Editor nav slot 32; selects every library song. */
    record SelectAllSongs() implements MenuAction {}

    /** Editor nav slot 33 / context slot 26; clears the selection. */
    record ClearAllSongs() implements MenuAction {}

    /** Settings row left-click; advances the setting to its next value. */
    record NextSetting(String key) implements MenuAction {}

    /** Settings row right-click; moves the setting to its previous value. */
    record PreviousSetting(String key) implements MenuAction {}

    /** Player bar Play/Pause: toggles whatever is currently playing. */
    record PlayPause() implements MenuAction {}

    /** Player bar Previous: previous track of the active playlist session. */
    record PreviousTrack() implements MenuAction {}

    /** Player bar Next: next track of the active playlist session. */
    record NextTrack() implements MenuAction {}

    /** Player bar Favorite: toggles the current song's favorite state. */
    record FavoriteCurrent() implements MenuAction {}
}
