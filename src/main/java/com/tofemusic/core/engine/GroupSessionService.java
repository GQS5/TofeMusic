package com.tofemusic.core.engine;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Contract for group playback: one shared session for several listeners, or
 * one independent session per listener. Phase 2 only fixes the shape; the
 * implementation arrives with the Group module.
 */
public interface GroupSessionService {

    CompletableFuture<GroupSession> startShared(String songId, List<UUID> listeners, GroupOptions options);

    CompletableFuture<GroupSession> startIndependent(UUID playerId, String songId, GroupOptions options);

    CompletableFuture<Void> stop(UUID sessionId);

    enum Kind {
        SHARED,
        INDEPENDENT
    }

    /** How a group session plays. */
    record GroupOptions(boolean loop, boolean synchronizedStart) {

        public static GroupOptions defaults() {
            return new GroupOptions(false, true);
        }
    }

    /** An opaque handle to a running group session. */
    record GroupSession(UUID sessionId, String songId, Kind kind, List<UUID> listeners) {

        public GroupSession {
            listeners = listeners == null ? List.of() : List.copyOf(listeners);
        }
    }
}
