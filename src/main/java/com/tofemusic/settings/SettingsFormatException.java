package com.tofemusic.settings;

/**
 * Thrown by {@link SettingsYaml} when a settings file cannot be decoded
 * (blank content, unknown keys, or malformed values). The settings store
 * catches it and skips the offending file, keeping defaults in memory.
 */
public final class SettingsFormatException extends RuntimeException {

    public SettingsFormatException(String message) {
        super(message);
    }
}
