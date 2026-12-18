package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;

import java.util.List;

/**
 * The playlist cursor of one Group session: a fixed ordered song list plus an
 * index, with the repeat rules applied. Pure and independently testable.
 *
 * <ul>
 *   <li>{@link #onFinished} applies Repeat ONE (same song), ALL (wrap) or OFF
 *       (end after the last song).</li>
 *   <li>{@link #next}/{@link #previous} are the manual controls; they wrap only
 *       with Repeat ALL.</li>
 * </ul>
 */
final class GroupQueue {

    private final List<String> songs;
    private int index;

    GroupQueue(List<String> songs) {
        this.songs = songs == null ? List.of() : List.copyOf(songs);
    }

    List<String> songs() {
        return songs;
    }

    boolean isEmpty() {
        return songs.isEmpty();
    }

    int index() {
        return index;
    }

    int size() {
        return songs.size();
    }

    /** Starts over at the first song. */
    void reset() {
        index = 0;
    }

    String current() {
        return index >= 0 && index < songs.size() ? songs.get(index) : null;
    }

    /** What plays after the current song finishes; null when the playlist ends. */
    String onFinished(RepeatMode repeat) {
        if (songs.isEmpty()) {
            return null;
        }
        if (repeat == RepeatMode.ONE) {
            return current();
        }
        index++;
        if (index >= songs.size()) {
            if (repeat == RepeatMode.ALL) {
                index = 0;
            } else {
                index = songs.size();
                return null;
            }
        }
        return current();
    }

    /** Manual skip; wraps only with Repeat ALL. Null when the playlist ends. */
    String next(RepeatMode repeat) {
        if (songs.isEmpty()) {
            return null;
        }
        index++;
        if (index >= songs.size()) {
            if (repeat == RepeatMode.ALL) {
                index = 0;
            } else {
                index = songs.size();
                return null;
            }
        }
        return current();
    }

    /** Manual back; at the first song it restarts it. */
    String previous(RepeatMode repeat) {
        if (songs.isEmpty()) {
            return null;
        }
        index--;
        if (index < 0) {
            index = repeat == RepeatMode.ALL ? songs.size() - 1 : 0;
        }
        return current();
    }
}
