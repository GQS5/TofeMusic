package com.tofemusic.api.v1.group;

import com.tofemusic.api.v1.RepeatMode;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable snapshot of a region and its live playback.
 *
 * <p>For a {@link PlaybackMode#SYNC} region, {@code currentSong} and
 * {@code positionSeconds} describe the shared timeline. For an
 * {@link PlaybackMode#ON_ENTRY} region each participant has their own
 * timeline, so they describe one representative session and
 * {@code participants} lists everyone with a session.</p>
 *
 * @param region          region name
 * @param mode            playback mode
 * @param playlist        assigned playlist, or null
 * @param repeat          repeat mode
 * @param sessionActive   true while at least one timeline is running
 * @param currentSong     current song id, or null
 * @param positionSeconds timeline position in seconds
 * @param participants    players listening in this region (unmodifiable)
 * @param queuedSongs     songs left in the playlist queue
 * @param lastError       the last playback problem, or null
 * @since 1.0
 */
public record RegionStatus(String region, PlaybackMode mode, String playlist, RepeatMode repeat,
                           boolean sessionActive, String currentSong, double positionSeconds,
                           List<UUID> participants, int queuedSongs, String lastError) {

    public RegionStatus {
        Objects.requireNonNull(region, "region");
        mode = mode == null ? PlaybackMode.SYNC : mode;
        repeat = repeat == null ? RepeatMode.OFF : repeat;
        participants = participants == null ? List.of() : List.copyOf(participants);
        positionSeconds = Math.max(0.0, positionSeconds);
        queuedSongs = Math.max(0, queuedSongs);
    }

    public Optional<String> song() {
        return Optional.ofNullable(currentSong);
    }

    public Optional<String> error() {
        return Optional.ofNullable(lastError);
    }

    public int participantCount() {
        return participants.size();
    }
}
