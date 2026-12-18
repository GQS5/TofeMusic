package com.tofemusic.gui.view;

import com.tofemusic.model.Song;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Immutable snapshot the Songs view renders from. Carries the library name
 * index (so the view can paginate), the metadata for the current page only
 * (lazy-loading contract: never the whole library), the id of the song
 * currently playing, the page state (loading / error), the player's favorite
 * ids and whether the view is showing only favorites.
 *
 * @param unavailable page songs whose file could not be read (shown as unavailable)
 * @param playable    false when the player cannot start songs here (Group mode:
 *                    music is owned by regions and the default soundtrack)
 */
public record SongsData(List<String> names, Map<String, Song> metadata, String currentSongId,
                        String error, boolean loading, Set<String> favorites,
                        boolean favoritesOnly, Set<String> unavailable, boolean playable) {

    public SongsData {
        names = names == null ? List.of() : List.copyOf(names);
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
        favorites = favorites == null ? Set.of() : Set.copyOf(favorites);
        unavailable = unavailable == null ? Set.of() : Set.copyOf(unavailable);
    }

    /** Compatibility shape: every song playable, none unavailable. */
    public SongsData(List<String> names, Map<String, Song> metadata, String currentSongId,
                     String error, boolean loading, Set<String> favorites, boolean favoritesOnly) {
        this(names, metadata, currentSongId, error, loading, favorites, favoritesOnly, Set.of(), true);
    }

    public static SongsData provisioning() {
        return new SongsData(List.of(), Map.of(), null, null, true, Set.of(), false);
    }

    public static SongsData provisioning(boolean favoritesOnly) {
        return new SongsData(List.of(), Map.of(), null, null, true, Set.of(), favoritesOnly);
    }

    public static SongsData of(List<String> names, Map<String, Song> metadata, String currentSongId) {
        return new SongsData(names, metadata, currentSongId, null, false, Set.of(), false);
    }

    public static SongsData of(List<String> names, Map<String, Song> metadata, String currentSongId,
                               Set<String> favorites, boolean favoritesOnly) {
        return new SongsData(names, metadata, currentSongId, null, false, favorites, favoritesOnly);
    }

    public static SongsData of(List<String> names, Map<String, Song> metadata, String currentSongId,
                               Set<String> favorites, boolean favoritesOnly, Set<String> unavailable,
                               boolean playable) {
        return new SongsData(names, metadata, currentSongId, null, false, favorites, favoritesOnly,
                unavailable, playable);
    }

    public static SongsData error(String message) {
        return new SongsData(List.of(), Map.of(), null, message, false, Set.of(), false);
    }

    public static SongsData empty() {
        return new SongsData(List.of(), Map.of(), null, null, false, Set.of(), false);
    }

    public boolean hasError() {
        return error != null;
    }

    public boolean isLoading() {
        return loading && !hasError();
    }

    /** True when the song id is in the player's favorites. */
    public boolean isFavorite(String songId) {
        return favorites.contains(songId);
    }

    /** True when the song's file could not be read. */
    public boolean isUnavailable(String songId) {
        return unavailable.contains(songId);
    }
}
