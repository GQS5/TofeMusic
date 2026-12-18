package com.tofemusic.api.v1.individual;

import com.tofemusic.api.v1.PlaybackState;
import com.tofemusic.api.v1.RepeatMode;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable snapshot of one player's Individual session.
 *
 * @param playerId        the player
 * @param currentSong     the song the session is on, or null when idle
 * @param state           last known playback state
 * @param repeat          the session repeat mode
 * @param volume          volume preference, 0-100
 * @param speed           playback speed multiplier
 * @param queue           songs waiting behind the current one, in order (unmodifiable)
 * @param historySize     how many songs Previous can return to
 * @param favorite        whether the current song is one of the player's favorites
 * @param listeningMillis total listening time from the player's statistics
 * @param lastError       the last playback failure detail, or null
 * @since 1.0
 */
public record PlaybackStatus(UUID playerId, String currentSong, PlaybackState state, RepeatMode repeat,
                             int volume, double speed, List<String> queue, int historySize,
                             boolean favorite, long listeningMillis, String lastError) {

    public PlaybackStatus {
        Objects.requireNonNull(playerId, "playerId");
        state = state == null ? PlaybackState.STOPPED : state;
        repeat = repeat == null ? RepeatMode.OFF : repeat;
        queue = queue == null ? List.of() : List.copyOf(queue);
        historySize = Math.max(0, historySize);
        listeningMillis = Math.max(0L, listeningMillis);
    }

    /** True when the session has a current song. */
    public boolean isActive() {
        return currentSong != null;
    }

    public Optional<String> current() {
        return Optional.ofNullable(currentSong);
    }

    public Optional<String> error() {
        return Optional.ofNullable(lastError);
    }
}
