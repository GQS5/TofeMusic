package com.tofemusic.modules.group;

import java.util.List;
import java.util.UUID;

/**
 * Read-only view of one Group playback session. Implementations are
 * thread-safe; the manager serializes their state transitions.
 */
public interface GroupPlaybackSession {

    String regionName();

    GroupSessionKind kind();

    /** Bumped on every timeline change; stale callbacks compare against it. */
    long generation();

    boolean isActive();

    String currentSong();

    /** The shared timeline position in seconds (0 for an idle session). */
    double positionSeconds();

    List<UUID> participants();

    /** True when this session started the given engine session. */
    boolean owns(UUID engineSessionId);

    GroupStatus status(GroupRegion region);

    /** Stops every engine session this session started and releases its state. */
    void shutdown();
}
