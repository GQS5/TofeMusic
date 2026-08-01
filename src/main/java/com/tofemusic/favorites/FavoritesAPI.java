package com.tofemusic.favorites;

import java.util.Set;
import java.util.UUID;

/**
 * The favorites feature surface: per-player add/remove/toggle/check/list over
 * the song library. Fully independent from {@code PlaylistAPI} — a favorite is
 * just a stored song id, and membership is read synchronously from memory so
 * the GUI never blocks on disk.
 */
public interface FavoritesAPI {

    /** True when the song id is in the player's favorites. */
    boolean isFavorite(UUID playerId, String songId);

    /** Adds a favorite; returns true when it was newly added. */
    boolean add(UUID playerId, String songId);

    /** Removes a favorite; returns true when it was present. */
    boolean remove(UUID playerId, String songId);

    /** Adds or removes the song, returning its new favorite state. */
    boolean toggle(UUID playerId, String songId);

    /** An immutable snapshot of the player's favorite song ids. */
    Set<String> list(UUID playerId);

    /** The number of favorite songs the player has. */
    int count(UUID playerId);
}
