package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;

import java.util.List;
import java.util.UUID;

/**
 * Immutable snapshot of a region and its live session, for commands and for
 * the developer API.
 */
public record GroupStatus(String region, GroupPlaybackMode mode, String playlist, RepeatMode repeat,
                          boolean sessionActive, String currentSong, double positionSeconds,
                          List<UUID> participants, int queuedSongs, String lastError) {

    public GroupStatus {
        repeat = repeat == null ? RepeatMode.NONE : repeat;
        mode = mode == null ? GroupPlaybackMode.SYNC : mode;
        participants = participants == null ? List.of() : List.copyOf(participants);
        positionSeconds = Math.max(0.0, positionSeconds);
        queuedSongs = Math.max(0, queuedSongs);
    }

    public static GroupStatus idle(GroupRegion region) {
        return new GroupStatus(region.name(), region.mode(), region.playlist(), region.repeat(),
                false, null, 0.0, List.of(), 0, null);
    }

    public int participantCount() {
        return participants.size();
    }
}
