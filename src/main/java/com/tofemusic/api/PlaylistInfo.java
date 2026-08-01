package com.tofemusic.api;

import com.tofemusic.model.Playlist;
import com.tofemusic.model.PlaylistRepeat;

/**
 * Lightweight read-only summary of a stored playlist, used by listing commands
 * so callers do not have to copy every entry just to show a table.
 */
public record PlaylistInfo(String name, int entryCount, PlaylistRepeat repeat, boolean shuffle) {

    public static PlaylistInfo of(Playlist playlist) {
        return new PlaylistInfo(playlist.getName(), playlist.size(), playlist.getRepeat(), playlist.isShuffle());
    }
}
