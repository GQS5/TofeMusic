package com.tofemusic.gui.view;

import com.tofemusic.api.PlaylistInfo;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.Song;

import java.util.List;
import java.util.Map;

/**
 * Immutable snapshot of the playlist screens' data. One record serves the
 * browser (the {@link PlaylistInfo} list plus the active playlist for the
 * "now playing" marker), the single-playlist view (the ordered song ids,
 * page metadata, repeat/shuffle and live status), and the editor (the ordered
 * selection and whether it is building a new playlist). Views are pure render
 * functions over this snapshot; all async provisioning lives in the GUI
 * controller.
 */
public record PlaylistData(
        List<PlaylistInfo> playlists,
        String activePlaylist,
        String name,
        List<String> songIds,
        PlaylistRepeat repeat,
        boolean shuffle,
        Map<String, Song> metadata,
        String currentSongId,
        boolean playing,
        int currentIndex,
        List<String> selection,
        boolean createMode,
        boolean loading,
        String error) {

    public PlaylistData {
        playlists = playlists == null ? List.of() : List.copyOf(playlists);
        songIds = songIds == null ? List.of() : List.copyOf(songIds);
        repeat = repeat == null ? PlaylistRepeat.NONE : repeat;
        java.util.Map<String, Song> safeMetadata = new java.util.HashMap<>();
        if (metadata != null) {
            safeMetadata.putAll(metadata);
        }
        metadata = java.util.Collections.unmodifiableMap(safeMetadata);
        selection = selection == null ? List.of() : List.copyOf(selection);
    }

    public static PlaylistData empty() {
        return new PlaylistData(List.of(), null, null, List.of(), PlaylistRepeat.NONE, false,
                Map.of(), null, false, -1, List.of(), false, false, null);
    }

    public static PlaylistData browserLoading() {
        return new PlaylistData(List.of(), null, null, List.of(), PlaylistRepeat.NONE, false,
                Map.of(), null, false, -1, List.of(), false, true, null);
    }

    public static PlaylistData browserError(String message) {
        return new PlaylistData(List.of(), null, null, List.of(), PlaylistRepeat.NONE, false,
                Map.of(), null, false, -1, List.of(), false, false, message);
    }

    public static PlaylistData browser(List<PlaylistInfo> playlists, String activePlaylist) {
        return new PlaylistData(playlists, activePlaylist, null, List.of(), PlaylistRepeat.NONE, false,
                Map.of(), null, false, -1, List.of(), false, false, null);
    }

    public static PlaylistData playlistLoading(String name) {
        return new PlaylistData(List.of(), null, name, List.of(), PlaylistRepeat.NONE, false,
                Map.of(), null, false, -1, List.of(), false, true, null);
    }

    public static PlaylistData playlistError(String name, String message) {
        return new PlaylistData(List.of(), null, name, List.of(), PlaylistRepeat.NONE, false,
                Map.of(), null, false, -1, List.of(), false, false, message);
    }

    public static PlaylistData playlist(String name, List<String> songIds, PlaylistRepeat repeat,
                                        boolean shuffle, Map<String, Song> metadata, String currentSongId,
                                        boolean playing, int currentIndex) {
        return new PlaylistData(List.of(), null, name, songIds, repeat, shuffle, metadata,
                currentSongId, playing, currentIndex, List.of(), false, false, null);
    }

    public static PlaylistData editor(String name, boolean createMode, List<String> selection) {
        return new PlaylistData(List.of(), null, name, List.of(), PlaylistRepeat.NONE, false,
                Map.of(), null, false, -1, selection, createMode, false, null);
    }

    /** Editor snapshot carrying the playlist's stored song count for the name/count context. */
    public static PlaylistData editor(String name, boolean createMode, List<String> selection,
                                      List<String> storedSongs) {
        return new PlaylistData(List.of(), null, name, storedSongs, PlaylistRepeat.NONE, false,
                Map.of(), null, false, -1, selection, createMode, false, null);
    }

    public boolean hasError() {
        return error != null;
    }

    public boolean isLoading() {
        return loading && !hasError();
    }

    public boolean isSelected(String songId) {
        return selection.contains(songId);
    }

    /** 1-based position of the song in the selection order; 0 when not selected. */
    public int selectionPosition(String songId) {
        return selection.indexOf(songId) + 1;
    }
}
