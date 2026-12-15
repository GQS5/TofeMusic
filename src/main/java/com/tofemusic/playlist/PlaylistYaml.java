package com.tofemusic.playlist;

import com.tofemusic.model.Playlist;
import com.tofemusic.model.PlaylistEntry;
import com.tofemusic.model.PlaylistRepeat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Minimal, deterministic YAML subset for playlists. The schema is flat enough
 * that a hand-rolled codec keeps the playlist package free of Bukkit config
 * classes and matches the strict layering rule (api + model + java.*). Output
 * order is stable so files diff cleanly; unknown top-level keys and malformed
 * entries are rejected with a friendly reason rather than silently dropped.
 */
public final class PlaylistYaml {

    private PlaylistYaml() {
    }

    public static String serialize(Playlist playlist) {
        StringBuilder out = new StringBuilder();
        out.append("name: ").append(quote(playlist.getName())).append('\n');
        out.append("repeat: ").append(playlist.getRepeat().name()).append('\n');
        out.append("shuffle: ").append(playlist.isShuffle()).append('\n');
        out.append("entries:").append('\n');
        for (PlaylistEntry entry : playlist.getEntries()) {
            out.append("  - id: ").append(entry.entryId()).append('\n');
            out.append("    song: ").append(quote(entry.songId())).append('\n');
        }
        return out.toString();
    }

    public static Playlist deserialize(String content) {
        if (content == null || content.isBlank()) {
            throw new PlaylistFormatException("playlist.errors.corrupt");
        }
        String name = null;
        PlaylistRepeat repeat = PlaylistRepeat.NONE;
        boolean shuffle = false;
        boolean inEntries = false;
        List<PlaylistEntry> entries = new ArrayList<>();
        PendingEntry pending = new PendingEntry();

        for (String rawLine : content.split("\\R")) {
            String line = stripComment(rawLine);
            if (line.isBlank()) {
                continue;
            }
            String trimmed = line.trim();
            if (inEntries) {
                if (trimmed.startsWith("- ")) {
                    commit(entries, pending);
                    parseSubKey(trimmed.substring(2), value -> pending.id = parseUuid(value),
                            value -> pending.song = value);
                    continue;
                }
                if (line.startsWith("  ")) {
                    parseSubKey(line.substring(2), value -> pending.id = parseUuid(value),
                            value -> pending.song = value);
                    continue;
                }
            }
            int colon = line.indexOf(':');
            if (colon <= 0) {
                throw new PlaylistFormatException("playlist.errors.corrupt");
            }
            String key = line.substring(0, colon).trim();
            String value = unquote(line.substring(colon + 1).trim());
            switch (key) {
                case "name" -> name = value;
                case "repeat" -> repeat = parseRepeat(value);
                case "shuffle" -> shuffle = parseBoolean(value);
                case "entries" -> inEntries = true;
                default -> throw new PlaylistFormatException("playlist.errors.corrupt");
            }
        }
        commit(entries, pending);
        if (name == null) {
            throw new PlaylistFormatException("playlist.errors.corrupt");
        }
        try {
            return new Playlist(name, entries, repeat, shuffle);
        } catch (IllegalArgumentException e) {
            throw new PlaylistFormatException("playlist.errors.corrupt");
        }
    }

    private static void commit(List<PlaylistEntry> entries, PendingEntry pending) {
        if (pending.id != null || pending.song != null) {
            if (pending.id == null || pending.song == null) {
                throw new PlaylistFormatException("playlist.errors.corrupt");
            }
            entries.add(new PlaylistEntry(pending.id, pending.song));
        }
        pending.id = null;
        pending.song = null;
    }

    private static void parseSubKey(String body,
                                    java.util.function.Consumer<String> idSink,
                                    java.util.function.Consumer<String> songSink) {
        String trimmed = body.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        int colon = trimmed.indexOf(':');
        if (colon <= 0) {
            throw new PlaylistFormatException("playlist.errors.corrupt");
        }
        String key = trimmed.substring(0, colon).trim();
        String value = unquote(trimmed.substring(colon + 1).trim());
        switch (key) {
            case "id" -> idSink.accept(value);
            case "song" -> songSink.accept(value);
            default -> throw new PlaylistFormatException("playlist.errors.corrupt");
        }
    }

    private static final class PendingEntry {
        UUID id;
        String song;
    }

    private static String stripComment(String line) {
        boolean inQuotes = false;
        boolean escaped = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escaped) {
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == '#' && !inQuotes && (i == 0 || line.charAt(i - 1) == ' ' || line.charAt(i - 1) == '\t')) {
                return line.substring(0, i);
            }
        }
        return line;
    }

    private static PlaylistRepeat parseRepeat(String value) {
        try {
            return PlaylistRepeat.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new PlaylistFormatException("playlist.errors.corrupt");
        }
    }

    private static UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new PlaylistFormatException("playlist.errors.corrupt");
        }
    }

    private static boolean parseBoolean(String value) {
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(normalized)) {
            return true;
        }
        if ("false".equals(normalized)) {
            return false;
        }
        throw new PlaylistFormatException("playlist.errors.corrupt");
    }

    private static String quote(String value) {
        if (value.isEmpty() || needsQuoting(value)) {
            StringBuilder quoted = new StringBuilder("\"");
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (c == '\\' || c == '"') {
                    quoted.append('\\');
                }
                quoted.append(c);
            }
            return quoted.append('"').toString();
        }
        return value;
    }

    private static boolean needsQuoting(String value) {
        if (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false")) {
            return true;
        }
        try {
            Integer.parseInt(value);
            return true;
        } catch (NumberFormatException ignored) {
            // fall through
        }
        char first = value.charAt(0);
        if (first == ' ' || first == '#') {
            return true;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == ' ' || c == '#' || c == ':') {
                return true;
            }
        }
        return false;
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && value.charAt(0) == '"' && value.charAt(value.length() - 1) == '"') {
            StringBuilder out = new StringBuilder();
            String inner = value.substring(1, value.length() - 1);
            boolean escaped = false;
            for (int i = 0; i < inner.length(); i++) {
                char c = inner.charAt(i);
                if (escaped) {
                    out.append(c);
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else {
                    out.append(c);
                }
            }
            if (escaped) {
                out.append('\\');
            }
            return out.toString();
        }
        return value;
    }
}
