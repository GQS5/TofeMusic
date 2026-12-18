package com.tofemusic.core.config;

/**
 * The core's own view of the plugin configuration. Deliberately a plain value
 * type (no Bukkit types) so modules and tests can build it directly.
 */
public record CoreConfig(boolean individualEnabled, boolean groupEnabled, String storageDirectory) {

    public static final String DEFAULT_STORAGE_DIRECTORY = "data";

    public CoreConfig {
        storageDirectory = storageDirectory == null || storageDirectory.isBlank()
                ? DEFAULT_STORAGE_DIRECTORY
                : storageDirectory.trim();
        java.nio.file.Path path = java.nio.file.Path.of(storageDirectory);
        if (path.isAbsolute() || storageDirectory.contains("..")) {
            throw new IllegalArgumentException(
                    "storage.directory must be a relative path inside the plugin folder: " + storageDirectory);
        }
    }

    public static CoreConfig defaults() {
        return new CoreConfig(true, false, DEFAULT_STORAGE_DIRECTORY);
    }
}
