package com.tofemusic.playlist;

import java.util.Locale;

/**
 * Playlist name rules. Display names are allowed to contain spaces and
 * unicode, but must be non-blank, length-bounded, and free of control
 * characters. File names are derived through {@link #toFileNameBase(String)}:
 * a strictly safe {@code [a-z0-9-]} slug so no playlist file can traverse
 * directories or collide with reserved names.
 */
public final class PlaylistNames {

    public static final int MAX_NAME_LENGTH = 64;
    public static final String FILE_EXTENSION = "yml";

    private PlaylistNames() {
    }

    /**
     * Returns the trimmed, valid name or throws {@link PlaylistFormatException}
     * with a friendly reason.
     */
    public static String validateName(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) {
            throw new PlaylistFormatException("playlist.errors.name-blank");
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new PlaylistFormatException("playlist.errors.name-too-long");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isISOControl(trimmed.charAt(i))) {
                throw new PlaylistFormatException("playlist.errors.name-invalid");
            }
        }
        String slug = toFileNameBase(trimmed);
        if (slug.isEmpty()) {
            throw new PlaylistFormatException("playlist.errors.name-invalid");
        }
        return trimmed;
    }

    /** The safe, lowercased file-name slug for a playlist name (no extension). */
    public static String toFileNameBase(String name) {
        StringBuilder slug = new StringBuilder();
        for (int i = 0; i < name.length() && slug.length() < MAX_NAME_LENGTH; i++) {
            char c = Character.toLowerCase(name.charAt(i));
            if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
                slug.append(c);
            } else if (c == ' ' || c == '-' || c == '_') {
                slug.append('-');
            }
        }
        while (slug.indexOf("--") >= 0) {
            slug.replace(slug.indexOf("--"), slug.indexOf("--") + 2, "-");
        }
        while (slug.length() > 0 && slug.charAt(0) == '-') {
            slug.deleteCharAt(0);
        }
        while (slug.length() > 0 && slug.charAt(slug.length() - 1) == '-') {
            slug.deleteCharAt(slug.length() - 1);
        }
        return slug.toString().toLowerCase(Locale.ROOT);
    }
}
