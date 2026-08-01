package com.tofemusic.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable playlist definition: a name, an ordered list of entries (duplicates
 * allowed), and playlist-wide repeat/shuffle flags. Every copy is defensive, so
 * callers can never mutate a playlist held by the store or the coordinator.
 * The playlist layer validates names before they reach this model; the model
 * still trims and rejects blank names so no code path can build a degenerate
 * playlist.
 */
public final class Playlist {

    private final String name;
    private final List<PlaylistEntry> entries;
    private final PlaylistRepeat repeat;
    private final boolean shuffle;

    public Playlist(String name, List<PlaylistEntry> entries, PlaylistRepeat repeat, boolean shuffle) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Playlist name must not be blank");
        }
        this.name = trimmed;
        this.entries = entries == null ? List.of() : List.copyOf(entries);
        this.repeat = repeat == null ? PlaylistRepeat.NONE : repeat;
        this.shuffle = shuffle;
    }

    public String getName() {
        return name;
    }

    public List<PlaylistEntry> getEntries() {
        return entries;
    }

    public PlaylistRepeat getRepeat() {
        return repeat;
    }

    public boolean isShuffle() {
        return shuffle;
    }

    public List<String> getSongIds() {
        List<String> ids = new ArrayList<>(entries.size());
        for (PlaylistEntry entry : entries) {
            ids.add(entry.songId());
        }
        return List.copyOf(ids);
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public int size() {
        return entries.size();
    }

    public Playlist withName(String newName) {
        return new Playlist(newName, entries, repeat, shuffle);
    }

    public Playlist withEntries(List<PlaylistEntry> newEntries) {
        return new Playlist(name, newEntries, repeat, shuffle);
    }

    public Playlist withRepeat(PlaylistRepeat newRepeat) {
        return new Playlist(name, entries, newRepeat, shuffle);
    }

    public Playlist withShuffle(boolean newShuffle) {
        return new Playlist(name, entries, repeat, newShuffle);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Playlist that)) {
            return false;
        }
        return shuffle == that.shuffle
                && name.equals(that.name)
                && getSongIds().equals(that.getSongIds())
                && repeat == that.repeat;
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, getSongIds(), repeat, shuffle);
    }

    @Override
    public String toString() {
        return "Playlist{name='" + name + "', entries=" + entries.size() + ", repeat=" + repeat
                + ", shuffle=" + shuffle + '}';
    }
}
