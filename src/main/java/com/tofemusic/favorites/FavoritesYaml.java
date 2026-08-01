package com.tofemusic.favorites;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Minimal, deterministic YAML subset for favorites, mirroring the playlist
 * codec. Each player file holds a flat {@code songs:} list of song ids. Output
 * is sorted case-insensitively so files diff cleanly; unknown top-level keys
 * and malformed entries are rejected with a friendly reason rather than
 * silently dropped. The codec is pure (no Bukkit config classes), matching the
 * strict layering rule.
 */
public final class FavoritesYaml {

    private FavoritesYaml() {
    }

    public static String serialize(Set<String> songIds) {
        List<String> sorted = new ArrayList<>(songIds == null ? Set.of() : songIds);
        sorted.sort(String.CASE_INSENSITIVE_ORDER);
        StringBuilder out = new StringBuilder();
        out.append("songs:").append('\n');
        for (String id : sorted) {
            out.append("  - ").append(quote(id)).append('\n');
        }
        return out.toString();
    }

    public static Set<String> deserialize(String content) {
        if (content == null || content.isBlank()) {
            throw new FavoritesFormatException("favorites.errors.corrupt");
        }
        Set<String> result = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        boolean inSongs = false;
        for (String rawLine : content.split("\\R")) {
            String line = stripComment(rawLine);
            if (line.isBlank()) {
                continue;
            }
            String trimmed = line.trim();
            if (inSongs && trimmed.startsWith("- ")) {
                result.add(unquote(trimmed.substring(2).trim()));
                continue;
            }
            int colon = indexOfColonOutsideQuotes(line);
            if (colon <= 0) {
                throw new FavoritesFormatException("favorites.errors.corrupt");
            }
            String key = line.substring(0, colon).trim();
            String value = unquote(line.substring(colon + 1).trim());
            if (!"songs".equals(key)) {
                throw new FavoritesFormatException("favorites.errors.corrupt");
            }
            if (!value.isEmpty()) {
                throw new FavoritesFormatException("favorites.errors.corrupt");
            }
            inSongs = true;
        }
        return result;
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

    private static int indexOfColonOutsideQuotes(String line) {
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
            } else if (c == ':' && !inQuotes) {
                return i;
            }
        }
        return -1;
    }

    private static String quote(String value) {
        if (value == null || value.isEmpty() || needsQuoting(value)) {
            StringBuilder quoted = new StringBuilder("\"");
            String source = value == null ? "" : value;
            for (int i = 0; i < source.length(); i++) {
                char c = source.charAt(i);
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
