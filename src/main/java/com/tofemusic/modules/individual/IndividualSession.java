package com.tofemusic.modules.individual;

import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Mutable state of one player's Individual session. Every accessor is
 * synchronized: the command thread and the playback owner thread both touch
 * it. Critical sections are tiny - callers compute the next action here and
 * perform the engine call outside the lock.
 */
final class IndividualSession {

    /** How many songs Previous can walk back through. */
    static final int MAX_HISTORY = 64;

    private final UUID playerId;
    private long generation;
    private String currentSong;
    private UUID engineSessionId;
    private final Deque<String> queue = new ArrayDeque<>();
    private final Deque<String> history = new ArrayDeque<>();
    /**
     * Every song that left the current slot going forward in this Repeat ALL
     * cycle, in order and unbounded (it only holds songs the player queued).
     * The wrap refills the queue from here, so a cycle longer than the
     * Previous history never loses its first songs (R-19).
     */
    private final List<String> cycle = new ArrayList<>();
    private PlaybackState state = PlaybackState.STOPPED;
    private String lastError;

    IndividualSession(UUID playerId) {
        this.playerId = playerId;
    }

    UUID playerId() {
        return playerId;
    }

    synchronized long generation() {
        return generation;
    }

    /** Starts a new generation; older async callbacks become stale. */
    synchronized long beginGeneration() {
        return ++generation;
    }

    synchronized String currentSong() {
        return currentSong;
    }

    synchronized UUID engineSessionId() {
        return engineSessionId;
    }

    synchronized void setEngineSessionId(UUID engineSessionId) {
        this.engineSessionId = engineSessionId;
    }

    synchronized PlaybackState state() {
        return state;
    }

    synchronized void setState(PlaybackState state) {
        this.state = state == null ? PlaybackState.STOPPED : state;
    }

    synchronized String lastError() {
        return lastError;
    }

    synchronized void setLastError(String lastError) {
        this.lastError = lastError;
    }

    synchronized void setCurrentSong(String currentSong) {
        this.currentSong = currentSong;
    }

    /** Replaces the whole session with a single song. */
    synchronized void replace(String song) {
        currentSong = song;
        queue.clear();
        history.clear();
        cycle.clear();
        engineSessionId = null;
        lastError = null;
    }

    /** Forgets everything; the session is over. */
    synchronized void clear() {
        currentSong = null;
        queue.clear();
        history.clear();
        cycle.clear();
        engineSessionId = null;
    }

    synchronized int enqueue(String song) {
        queue.addLast(song);
        return queue.size();
    }

    synchronized List<String> queue() {
        return List.copyOf(queue);
    }

    synchronized int historySize() {
        return history.size();
    }

    /** Songs a skip-on-failure may still try: the queue plus this Repeat ALL cycle. */
    synchronized int remainingSongs() {
        return queue.size() + cycle.size();
    }

    /**
     * Moves to the next song. With {@code automatic} (a song just finished) and
     * repeat ONE the current song is returned again; otherwise the current song
     * enters the history and the queue head becomes current. Repeat ALL refills
     * the queue from the history when it runs dry, so the whole session loops.
     *
     * @return the new current song, or null when nothing is left
     */
    synchronized String advance(RepeatMode repeat, boolean automatic) {
        String from = currentSong;
        if (from == null && queue.isEmpty()) {
            return null;
        }
        if (automatic && repeat == RepeatMode.ONE && from != null) {
            return from;
        }
        if (from != null) {
            history.addLast(from);
            trimHistory();
            cycle.add(from);
        }
        if (repeat == RepeatMode.ALL && queue.isEmpty() && !cycle.isEmpty()) {
            // Refill from the whole cycle; the history stays, so Previous
            // still walks back across the wrap.
            queue.addAll(cycle);
            cycle.clear();
        }
        currentSong = queue.pollFirst();
        return currentSong;
    }

    /** Goes back one song; the current one returns to the front of the queue. */
    synchronized String previous() {
        String previous = history.pollLast();
        if (previous == null) {
            return null;
        }
        if (!cycle.isEmpty() && previous.equals(cycle.get(cycle.size() - 1))) {
            cycle.remove(cycle.size() - 1);
        } else if (cycle.isEmpty() && previous.equals(queue.peekLast())) {
            // Going back across a wrap: the song was already refilled at the
            // end of the queue; take it from there so it is not played twice.
            queue.pollLast();
        }
        if (currentSong != null) {
            queue.addFirst(currentSong);
        }
        currentSong = previous;
        return previous;
    }

    /** Removes the queued song at the 1-based position; null when out of range. */
    synchronized String removeAt(int position) {
        if (position < 1 || position > queue.size()) {
            return null;
        }
        int index = 1;
        for (Iterator<String> iterator = queue.iterator(); iterator.hasNext(); index++) {
            String song = iterator.next();
            if (index == position) {
                iterator.remove();
                return song;
            }
        }
        return null;
    }

    synchronized int clearQueue() {
        int removed = queue.size();
        queue.clear();
        return removed;
    }

    private void trimHistory() {
        while (history.size() > MAX_HISTORY) {
            history.removeFirst();
        }
    }
}
