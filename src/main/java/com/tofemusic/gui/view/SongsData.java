package com.tofemusic.gui.view;

import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Immutable snapshot the Songs view renders from. Carries the library name
 * index (so the view can paginate), the metadata for the current page only
 * (lazy-loading contract: never the whole library), the id of the song
 * currently playing, the page state (loading / error), the active search
 * query, the player's favorite ids, whether the view is in favorites mode, and
 * the session repeat mode shown in the context strip.
 */
public record SongsData(List<String> names, Map<String, Song> metadata, String currentSongId,
                        String error, boolean loading, String searchQuery,
                        Set<String> favorites, boolean favoritesOnly, RepeatMode repeat) {

    public SongsData {
        names = names == null ? List.of() : List.copyOf(names);
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
        favorites = favorites == null ? Set.of() : Set.copyOf(favorites);
        repeat = repeat == null ? RepeatMode.NONE : repeat;
    }

    public static SongsData provisioning() {
        return new SongsData(List.of(), Map.of(), null, null, true, null, Set.of(), false, RepeatMode.NONE);
    }

    public static SongsData provisioning(String searchQuery) {
        return new SongsData(List.of(), Map.of(), null, null, true, searchQuery, Set.of(), false, RepeatMode.NONE);
    }

    public static SongsData provisioning(String searchQuery, boolean favoritesOnly) {
        return new SongsData(List.of(), Map.of(), null, null, true, searchQuery, Set.of(), favoritesOnly,
                RepeatMode.NONE);
    }

    public static SongsData of(List<String> names, Map<String, Song> metadata, String currentSongId) {
        return new SongsData(names, metadata, currentSongId, null, false, null, Set.of(), false, RepeatMode.NONE);
    }

    public static SongsData of(List<String> names, Map<String, Song> metadata, String currentSongId,
                               String searchQuery) {
        return new SongsData(names, metadata, currentSongId, null, false, searchQuery, Set.of(), false,
                RepeatMode.NONE);
    }

    public static SongsData of(List<String> names, Map<String, Song> metadata, String currentSongId,
                               String searchQuery, Set<String> favorites, boolean favoritesOnly, RepeatMode repeat) {
        return new SongsData(names, metadata, currentSongId, null, false, searchQuery, favorites, favoritesOnly,
                repeat);
    }

    public static SongsData error(String message) {
        return new SongsData(List.of(), Map.of(), null, message, false, null, Set.of(), false, RepeatMode.NONE);
    }

    public static SongsData empty() {
        return new SongsData(List.of(), Map.of(), null, null, false, null, Set.of(), false, RepeatMode.NONE);
    }

    public boolean hasError() {
        return error != null;
    }

    public boolean isLoading() {
        return loading && !hasError();
    }

    /** True when this snapshot is a live search (a query was actually entered). */
    public boolean isSearch() {
        return searchQuery != null && !searchQuery.isBlank();
    }

    /** True when the song id is in the player's favorites. */
    public boolean isFavorite(String songId) {
        return favorites.contains(songId);
    }
}
