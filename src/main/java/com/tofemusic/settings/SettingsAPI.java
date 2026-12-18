package com.tofemusic.settings;

import java.util.UUID;

/**
 * The per-player settings surface. The GUI consumes immutable
 * {@link PlayerSettings} snapshots and advances them with typed
 * {@link SettingKey} calls; it never sees the settings store or the YAML
 * codec. Every mutator applies the change synchronously to in-memory state,
 * queues an atomic write, and returns the fresh snapshot.
 */
public interface SettingsAPI {

    /** An immutable snapshot of the player's settings (defaults when unset). */
    PlayerSettings getSettings(UUID playerId);

    /** An immutable snapshot of the player's settings (defaults when unset). */
    PlayerSettings getSnapshot(UUID playerId);

    /** Advances the setting to its next value (left-click); returns the new snapshot. */
    PlayerSettings next(UUID playerId, SettingKey key);

    /**
     * Applies a change to the player's settings and persists the result.
     * Persistent implementations override this; read-only ones get the
     * in-memory result.
     */
    default PlayerSettings update(UUID playerId, java.util.function.UnaryOperator<PlayerSettings> change) {
        return change.apply(getSettings(playerId));
    }

    /** Moves the setting to its previous value (right-click); returns the new snapshot. */
    PlayerSettings previous(UUID playerId, SettingKey key);
}
