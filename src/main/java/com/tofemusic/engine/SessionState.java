package com.tofemusic.engine;

import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Song;

import java.util.Arrays;
import java.util.UUID;

/**
 * Mutable playback cursor owned exclusively by {@link PlaybackEngine}. All
 * mutation happens on the single playback owner thread (see
 * {@link PlaybackDispatcher}); outside code only ever sees immutable
 * {@link PlaybackSession} snapshots.
 */
final class SessionState {

    private final UUID id;
    private final UUID playerId;
    private final Song song;
    private final LoopPolicy loopPolicy;
    private final long startedAtMillis;
    private final int[] layerPointers;
    /** Fixed playback speed, or null to follow the listener's personal speed setting. */
    private final Double speedOverride;

    private PlaybackState state = PlaybackState.PLAYING;
    private double positionTicks;
    private long notesPlayed;
    private int loopsFired;

    SessionState(UUID playerId, Song song, LoopPolicy loopPolicy) {
        this(playerId, song, loopPolicy, null);
    }

    SessionState(UUID playerId, Song song, LoopPolicy loopPolicy, Double speedOverride) {
        this.speedOverride = speedOverride;
        this.id = UUID.randomUUID();
        this.playerId = playerId;
        this.song = song;
        this.loopPolicy = loopPolicy == null ? LoopPolicy.disabled() : loopPolicy;
        this.startedAtMillis = System.currentTimeMillis();
        this.layerPointers = new int[song.layers().size()];
    }

    /** The fixed speed of this session, or null when the personal setting applies. */
    Double speedOverride() {
        return speedOverride;
    }

    UUID getId() {
        return id;
    }

    UUID getPlayerId() {
        return playerId;
    }

    Song getSong() {
        return song;
    }

    LoopPolicy getLoopPolicy() {
        return loopPolicy;
    }

    boolean isLooping() {
        return loopPolicy.enabled();
    }

    long getStartedAtMillis() {
        return startedAtMillis;
    }

    PlaybackState getState() {
        return state;
    }

    double getPositionTicks() {
        return positionTicks;
    }

    boolean isActive() {
        return state == PlaybackState.PLAYING;
    }

    boolean isFinished() {
        return state == PlaybackState.FINISHED || state == PlaybackState.STOPPED;
    }

    void pause() {
        if (state == PlaybackState.PLAYING) {
            state = PlaybackState.PAUSED;
        }
    }

    void resume() {
        if (state == PlaybackState.PAUSED) {
            state = PlaybackState.PLAYING;
        }
    }

    void stop() {
        state = PlaybackState.STOPPED;
    }

    void finish() {
        state = PlaybackState.FINISHED;
    }

    void setPositionTicks(double positionTicks) {
        this.positionTicks = positionTicks;
    }

    int getLayerPointer(int layer) {
        return layerPointers[layer];
    }

    void setLayerPointer(int layer, int value) {
        layerPointers[layer] = value;
    }

    void resetLayerPointersTo(int startTick) {
        for (int i = 0; i < layerPointers.length; i++) {
            layerPointers[i] = firstNoteIndexAtOrAfter(song.layers().get(i).notes(), startTick);
        }
    }

    private static int firstNoteIndexAtOrAfter(java.util.List<com.tofemusic.model.Note> notes, int tick) {
        int low = 0;
        int high = notes.size() - 1;
        int result = notes.size();
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (notes.get(mid).tick() >= tick) {
                result = mid;
                high = mid - 1;
            } else {
                low = mid + 1;
            }
        }
        return result;
    }

    void notePlayed() {
        notesPlayed++;
    }

    long getNotesPlayed() {
        return notesPlayed;
    }

    void loopFired() {
        loopsFired++;
    }

    int getLoopsFired() {
        return loopsFired;
    }

    PlaybackSession snapshot() {
        return new PlaybackSession(id, playerId, song, loopPolicy, startedAtMillis, state, positionTicks, notesPlayed);
    }
}
