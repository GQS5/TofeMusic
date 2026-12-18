package com.tofemusic.gui;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The single source of truth for which GUI session is current for each
 * player. At most one session per player is current; installing a new one
 * disposes the one it replaces, and removal only succeeds for the exact
 * session passed in, so a late close event of a replaced inventory can never
 * remove its successor.
 *
 * <p>Thread-safe: backed by a {@link ConcurrentHashMap} with atomic
 * replace/remove; disposal itself is idempotent on the session.</p>
 */
public final class GuiSessionRegistry {

    private final Map<UUID, PlayerGui> sessions = new ConcurrentHashMap<>();

    /**
     * Makes {@code session} the player's current session and disposes the
     * previous one (exactly once). Returns the replaced session, if any.
     */
    public Optional<PlayerGui> install(PlayerGui session) {
        PlayerGui previous = sessions.put(session.playerId(), session);
        if (previous != null && previous != session) {
            previous.dispose();
            return Optional.of(previous);
        }
        return Optional.empty();
    }

    public Optional<PlayerGui> current(UUID playerId) {
        return Optional.ofNullable(playerId == null ? null : sessions.get(playerId));
    }

    /** True when {@code session} is still the player's live, undisposed session. */
    public boolean isCurrent(PlayerGui session) {
        return session != null && !session.isDisposed() && sessions.get(session.playerId()) == session;
    }

    /**
     * Removes and disposes {@code session} only if it is still current.
     * Returns true when this call ended it.
     */
    public boolean end(PlayerGui session) {
        if (session == null) {
            return false;
        }
        boolean removed = sessions.remove(session.playerId(), session);
        boolean disposed = session.dispose();
        return removed && disposed;
    }

    /** Ends whatever session the player has. */
    public Optional<PlayerGui> endFor(UUID playerId) {
        PlayerGui session = playerId == null ? null : sessions.remove(playerId);
        if (session != null) {
            session.dispose();
        }
        return Optional.ofNullable(session);
    }

    public Collection<PlayerGui> all() {
        return List.copyOf(sessions.values());
    }

    public int size() {
        return sessions.size();
    }

    /** Disposes and forgets every session (module/plugin shutdown). */
    public List<PlayerGui> clear() {
        List<PlayerGui> ended = List.copyOf(sessions.values());
        sessions.clear();
        ended.forEach(PlayerGui::dispose);
        return ended;
    }
}
