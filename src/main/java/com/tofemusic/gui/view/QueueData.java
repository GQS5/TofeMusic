package com.tofemusic.gui.view;

import java.util.List;

/**
 * Read-only snapshot of the active playlist session shown on the player
 * screen: the queue order, which entry is current, and whether it is playing.
 * The GUI never edits playlists anymore; this is display-only.
 */
public record QueueData(String playlistName, List<String> songs, int currentIndex, boolean playing) {

    public QueueData {
        songs = songs == null ? List.of() : List.copyOf(songs);
        if (songs.isEmpty()) {
            currentIndex = -1;
        } else {
            currentIndex = Math.max(-1, Math.min(currentIndex, songs.size() - 1));
        }
    }

    public static QueueData empty() {
        return new QueueData(null, List.of(), -1, false);
    }

    public boolean hasQueue() {
        return !songs.isEmpty();
    }

    public boolean isCurrent(int index) {
        return index == currentIndex;
    }
}
