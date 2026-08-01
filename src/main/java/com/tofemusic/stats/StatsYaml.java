package com.tofemusic.stats;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal, deterministic YAML subset for per-player statistics, mirroring the
 * playlist/favorites codecs. The schema is flat (a few scalar keys plus the
 * {@code plays}, {@code artists}, {@code recently-played} and {@code first-seen}
 * sections) so a hand-rolled codec keeps the stats package free of Bukkit
 * config classes. Output is sorted so files diff cleanly; unknown keys and
 * malformed values are rejected with a friendly reason rather than silently
 * dropped.
 */
public final class StatsYaml {

    private StatsYaml() {
    }

    public static String serialize(PlayerStatsData data) {
        StringBuilder out = new StringBuilder();
        out.append("listening-ms: ").append(data.listeningMillis()).append('\n');
        out.append("songs-played: ").append(data.songsPlayed()).append('\n');
        out.append("plays:").append('\n');
        for (Map.Entry<String, Integer> entry : sortedByKey(data.songPlays())) {
            out.append("  ").append(quote(entry.getKey())).append(": ").append(entry.getValue()).append('\n');
        }
        out.append("artists:").append('\n');
        for (Map.Entry<String, Integer> entry : sortedByKey(data.artistPlays())) {
            out.append("  ").append(quote(entry.getKey())).append(": ").append(entry.getValue()).append('\n');
        }
        out.append("recently-played:").append('\n');
        for (String songId : data.recentlyPlayed()) {
            out.append("  - ").append(quote(songId)).append('\n');
        }
        out.append("first-seen:").append('\n');
        for (Map.Entry<String, Long> entry : sortedByKey(data.firstSeen())) {
            out.append("  ").append(quote(entry.getKey())).append(": ").append(entry.getValue()).append('\n');
        }
        return out.toString();
    }

    public static PlayerStatsData deserialize(String content) {
        if (content == null || content.isBlank()) {
            throw new StatsFormatException("stats.errors.corrupt");
        }
        long listeningMs = 0;
        int songsPlayed = 0;
        Map<String, Integer> plays = new HashMap<>();
        Map<String, Integer> artists = new HashMap<>();
        List<String> recent = new ArrayList<>();
        Map<String, Long> firstSeen = new HashMap<>();
        String section = null;

        for (String rawLine : content.split("\\R")) {
            String line = stripComment(rawLine);
            if (line.isBlank()) {
                continue;
            }
            String trimmed = line.trim();
            boolean indented = line.startsWith(" ") || line.startsWith("\t");
            if (!indented) {
                int colon = indexOfColonOutsideQuotes(line);
                if (colon <= 0) {
                    throw new StatsFormatException("stats.errors.corrupt");
                }
                String key = line.substring(0, colon).trim();
                String value = unquote(line.substring(colon + 1).trim());
                switch (key) {
                    case "listening-ms" -> listeningMs = parseLong(value);
                    case "songs-played" -> songsPlayed = parseInt(value);
                    case "plays", "artists", "recently-played", "first-seen" -> section = key;
                    default -> throw new StatsFormatException("stats.errors.corrupt");
                }
                continue;
            }
            if (section == null) {
                throw new StatsFormatException("stats.errors.corrupt");
            }
            if ("recently-played".equals(section)) {
                if (!trimmed.startsWith("- ")) {
                    throw new StatsFormatException("stats.errors.corrupt");
                }
                recent.add(unquote(trimmed.substring(2).trim()));
                continue;
            }
            int colon = indexOfColonOutsideQuotes(trimmed);
            if (colon <= 0) {
                throw new StatsFormatException("stats.errors.corrupt");
            }
            String key = unquote(trimmed.substring(0, colon).trim());
            String value = unquote(trimmed.substring(colon + 1).trim());
            switch (section) {
                case "plays" -> plays.put(key, parseInt(value));
                case "artists" -> artists.put(key, parseInt(value));
                case "first-seen" -> firstSeen.put(key, parseLong(value));
                default -> throw new StatsFormatException("stats.errors.corrupt");
            }
        }

        PlayerStatsData data = new PlayerStatsData();
        data.restore(listeningMs, songsPlayed, plays, artists, recent, firstSeen);
        return data;
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new StatsFormatException("stats.errors.corrupt");
        }
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new StatsFormatException("stats.errors.corrupt");
        }
    }

    private static <V> List<Map.Entry<String, V>> sortedByKey(Map<String, V> map) {
        if (map == null || map.isEmpty()) {
            return List.of();
        }
        return map.entrySet().stream()
                .sorted(Comparator.comparing(e -> e.getKey(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** The first {@code :} that is not inside a quoted string (keys may contain colons). */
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
