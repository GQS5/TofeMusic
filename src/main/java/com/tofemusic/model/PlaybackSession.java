package com.tofemusic.model;

import java.util.UUID;

/**
 * Immutable snapshot of a playback session. The engine keeps the mutable
 * cursor (layer pointers, position, state transitions) internally and hands
 * out these snapshots to callers, so external code can never corrupt engine
 * state by mutating a session object.
 */
public final class PlaybackSession {

    private final UUID id;
    private final UUID playerId;
    private final Song song;
    private final LoopPolicy loopPolicy;
    private final long startedAtMillis;
    private final PlaybackState state;
    private final double positionTicks;
    private final long notesPlayed;

    public PlaybackSession(UUID id, UUID playerId, Song song, LoopPolicy loopPolicy,
                           long startedAtMillis, PlaybackState state, double positionTicks, long notesPlayed) {
        this.id = id;
        this.playerId = playerId;
        this.song = song;
        this.loopPolicy = loopPolicy == null ? LoopPolicy.disabled() : loopPolicy;
        this.startedAtMillis = startedAtMillis;
        this.state = state == null ? PlaybackState.STOPPED : state;
        this.positionTicks = positionTicks;
        this.notesPlayed = notesPlayed;
    }

    public UUID getId() {
        return id;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public Song getSong() {
        return song;
    }

    public LoopPolicy getLoopPolicy() {
        return loopPolicy;
    }

    public boolean isLooping() {
        return loopPolicy.enabled();
    }

    public long getStartedAtMillis() {
        return startedAtMillis;
    }

    public PlaybackState getState() {
        return state;
    }

    public double getPositionTicks() {
        return positionTicks;
    }

    public boolean isActive() {
        return state == PlaybackState.PLAYING;
    }

    public boolean isFinished() {
        return state == PlaybackState.FINISHED || state == PlaybackState.STOPPED;
    }

    public double getProgress() {
        return positionTicks / Math.max(1, song.lengthTicks());
    }

    public long getNotesPlayed() {
        return notesPlayed;
    }
}
