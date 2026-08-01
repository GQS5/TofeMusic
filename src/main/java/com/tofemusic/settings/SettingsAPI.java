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

    /** Moves the setting to its previous value (right-click); returns the new snapshot. */
    PlayerSettings previous(UUID playerId, SettingKey key);
}
