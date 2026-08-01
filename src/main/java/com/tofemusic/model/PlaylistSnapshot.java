package com.tofemusic.model;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable, thread-safe snapshot of one player's active playlist playback.
 * Built by the coordinator and consumed by commands, formatters and
 * {@code PlaylistListener} events. {@code currentIndex} is the index into
 * {@code effectiveOrder} (which follows shuffle when enabled); it is -1 when
 * nothing is playing. {@code currentSongId} is null when no song is active.
 */
public final class PlaylistSnapshot {

    private final UUID playerId;
    private final String playlistName;
    private final int currentIndex;
    private final List<String> effectiveOrder;
    private final String currentSongId;
    private final PlaylistRepeat repeat;
    private final boolean shuffle;
    private final PlaybackState state;
    private final double positionTicks;

    public PlaylistSnapshot(UUID playerId, String playlistName, int currentIndex,
                            List<String> effectiveOrder, String currentSongId,
                            PlaylistRepeat repeat, boolean shuffle,
                            PlaybackState state, double positionTicks) {
        this.playerId = Objects.requireNonNull(playerId, "playerId");
        this.playlistName = playlistName == null ? "" : playlistName;
        this.currentIndex = Math.max(-1, currentIndex);
        this.effectiveOrder = effectiveOrder == null ? List.of() : List.copyOf(effectiveOrder);
        this.currentSongId = currentSongId;
        this.repeat = repeat == null ? PlaylistRepeat.NONE : repeat;
        this.shuffle = shuffle;
        this.state = state == null ? PlaybackState.STOPPED : state;
        this.positionTicks = Math.max(0.0, positionTicks);
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public String getPlaylistName() {
        return playlistName;
    }

    /** Index into {@link #getEffectiveOrder()}; -1 when nothing is playing. */
    public int getCurrentIndex() {
        return currentIndex;
    }

    public List<String> getEffectiveOrder() {
        return effectiveOrder;
    }

    /** Normalized library song id of the active song; null when nothing is playing. */
    public String getCurrentSongId() {
        return currentSongId;
    }

    public PlaylistRepeat getRepeat() {
        return repeat;
    }

    public boolean isShuffle() {
        return shuffle;
    }

    public PlaybackState getState() {
        return state;
    }

    public double getPositionTicks() {
        return positionTicks;
    }

    public boolean isActive() {
        return state == PlaybackState.PLAYING || state == PlaybackState.PAUSED;
    }

    /** Builder-copy that keeps identity fields and replaces playback state. */
    public PlaylistSnapshot withPlayback(int newIndex, String newSongId, PlaybackState newState, double newPosition) {
        return new PlaylistSnapshot(playerId, playlistName, newIndex, effectiveOrder, newSongId,
                repeat, shuffle, newState, newPosition);
    }

    /** Copy that reflects a new runtime order (shuffle toggle). */
    public PlaylistSnapshot withOrder(List<String> newOrder) {
        return new PlaylistSnapshot(playerId, playlistName, currentIndex, newOrder, currentSongId,
                repeat, shuffle, state, positionTicks);
    }
}
