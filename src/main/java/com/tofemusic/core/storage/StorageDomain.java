package com.tofemusic.core.storage;

/**
 * The shared storage domains. One central {@link StorageManager} owns all of
 * them; a module asks for the domain it needs instead of creating its own
 * files.
 */
public enum StorageDomain {

    SETTINGS("settings"),
    SONGS("songs"),
    PLAYLISTS("playlists"),
    REGIONS("regions"),
    FAVORITES("favorites"),
    STATS("statistics"),
    PLAYERS("players"),
    DEFAULT_MUSIC("default-music");

    private final String fileName;

    StorageDomain(String baseName) {
        this.fileName = baseName + ".yml";
    }

    public String fileName() {
        return fileName;
    }
}
