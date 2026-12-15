package com.tofemusic.playlist;

import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaylistSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Mutable runtime cursor for one player's active playlist. Lives only while a
 * playlist is loaded for a player and is mutated from two threads: plugin
 * command handlers (main thread) and playback listener callbacks (owner
 * thread), so every mutation is synchronized. {@code effectiveOrder} follows
 * shuffle when enabled; {@code persistedOrder} is the on-disk order.
 */
final class ActivePlaylist {

    private final UUID playerId;
    private final UUID owner;
    private String playlistName;
    private final List<String> persistedOrder;
    private final Random random;

    private List<String> effectiveOrder;
    private int currentIndex = -1;
    private PlaybackState state = PlaybackState.STOPPED;
    private PlaylistRepeat repeat;
    private boolean shuffle;
    private boolean freshStart = true;
    private boolean restarting;

    ActivePlaylist(UUID playerId, String playlistName, List<String> persistedOrder,
                   PlaylistRepeat repeat, boolean shuffle, Random random) {
        this(playerId, PlaylistStore.SERVER_OWNER, playlistName, persistedOrder, repeat, shuffle, random);
    }

    ActivePlaylist(UUID playerId, UUID owner, String playlistName, List<String> persistedOrder,
                   PlaylistRepeat repeat, boolean shuffle, Random random) {
        this.playerId = playerId;
        this.owner = owner == null ? PlaylistStore.SERVER_OWNER : owner;
        this.playlistName = playlistName;
        this.persistedOrder = List.copyOf(persistedOrder);
        this.random = random == null ? new Random() : random;
        this.repeat = repeat == null ? PlaylistRepeat.NONE : repeat;
        this.shuffle = shuffle;
        this.effectiveOrder = shuffle ? shuffledCopy(this.persistedOrder) : this.persistedOrder;
    }

    synchronized boolean isEmpty() {
        return effectiveOrder.isEmpty();
    }

    synchronized int size() {
        return effectiveOrder.size();
    }

    synchronized UUID playerId() {
        return playerId;
    }

    synchronized UUID owner() {
        return owner;
    }

    synchronized String playlistName() {
        return playlistName;
    }

    synchronized void renameTo(String newName) {
        playlistName = newName;
    }

    synchronized String currentSongId() {
        if (currentIndex < 0 || currentIndex >= effectiveOrder.size()) {
            return null;
        }
        return effectiveOrder.get(currentIndex);
    }

    synchronized boolean isCurrent(String songId) {
        return songId != null && songId.equals(currentSongId());
    }

    synchronized boolean isPlaying() {
        return state == PlaybackState.PLAYING;
    }

    synchronized boolean isActive() {
        return state == PlaybackState.PLAYING || state == PlaybackState.PAUSED;
    }

    synchronized PlaybackState state() {
        return state;
    }

    /** Selects the song at {@code index} as the playing song; returns its id or null. */
    synchronized String beginAt(int index) {
        if (index < 0 || index >= effectiveOrder.size()) {
            return null;
        }
        currentIndex = index;
        state = PlaybackState.PLAYING;
        return effectiveOrder.get(index);
    }

    synchronized void setState(PlaybackState newState) {
        state = newState;
    }

    synchronized void updateRepeat(PlaylistRepeat newRepeat) {
        repeat = newRepeat;
    }

    synchronized PlaylistRepeat repeat() {
        return repeat;
    }

    synchronized int currentIndex() {
        return currentIndex;
    }

    /** Peek the song id at {@code index} without moving the cursor; null if out of range. */
    synchronized String songAt(int index) {
        if (index < 0 || index >= effectiveOrder.size()) {
            return null;
        }
        return effectiveOrder.get(index);
    }

    /**
     * Natural next index when the current song finishes: wraps to 0 for
     * {@link PlaylistRepeat#ALL}, -1 (stop) for every other repeat at the end.
     */
    synchronized int nextIndex() {
        if (effectiveOrder.isEmpty()) {
            return -1;
        }
        int next = currentIndex + 1;
        if (next >= effectiveOrder.size()) {
            return repeat == PlaylistRepeat.ALL ? 0 : -1;
        }
        return next;
    }

    /** Manual {@code next}: always wraps around, regardless of repeat mode. */
    synchronized int manualNextIndex() {
        if (effectiveOrder.isEmpty()) {
            return -1;
        }
        return (currentIndex + 1) % effectiveOrder.size();
    }

    /** Manual {@code previous}: always wraps around. */
    synchronized int previousIndex() {
        if (effectiveOrder.isEmpty()) {
            return -1;
        }
        return (currentIndex - 1 + effectiveOrder.size()) % effectiveOrder.size();
    }

    synchronized boolean isFreshStart() {
        return freshStart;
    }

    synchronized void markStarted() {
        freshStart = false;
    }

    /**
     * Marks the playlist as mid-restart. An internal restart of the current
     * song (repeat toggle) goes through the engine, which stops the existing
     * session before playing the new one; the coordinator must not treat that
     * internal stop as the player stopping the playlist.
     */
    synchronized void markRestarting() {
        restarting = true;
    }

    /**
     * Returns and clears the restart flag. True only when the last stop event
     * was caused by an internal restart rather than an explicit playlist stop.
     */
    synchronized boolean consumeRestartFlag() {
        boolean was = restarting;
        restarting = false;
        return was;
    }

    /** Toggles shuffle, keeping the current song anchored at the same cursor position. */
    synchronized void setShuffle(boolean newShuffle) {
        if (shuffle == newShuffle) {
            return;
        }
        shuffle = newShuffle;
        String current = currentSongId();
        if (shuffle) {
            effectiveOrder = shuffledCopy(persistedOrder);
            if (current != null) {
                int index = effectiveOrder.indexOf(current);
                if (index >= 0) {
                    moveCurrentTo(index, currentIndex);
                }
            }
        } else {
            effectiveOrder = persistedOrder;
            if (current != null) {
                int index = effectiveOrder.indexOf(current);
                if (index >= 0) {
                    currentIndex = index;
                }
            }
        }
    }

    private void moveCurrentTo(int from, int to) {
        if (from == to) {
            return;
        }
        List<String> copy = new ArrayList<>(effectiveOrder);
        String value = copy.remove(from);
        copy.add(to, value);
        effectiveOrder = copy;
        currentIndex = to;
    }

    synchronized PlaylistSnapshot snapshot(double positionTicks) {
        return new PlaylistSnapshot(playerId, playlistName, currentIndex, effectiveOrder, currentSongId(),
                repeat, shuffle, state, positionTicks);
    }

    private List<String> shuffledCopy(List<String> source) {
        List<String> copy = new ArrayList<>(source);
        Collections.shuffle(copy, random);
        return List.copyOf(copy);
    }
}
