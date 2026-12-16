package com.tofemusic.settings;

import com.tofemusic.model.RepeatMode;

import java.util.Locale;

/**
 * Minimal, deterministic YAML subset for per-player settings, mirroring the
 * playlist/favorites/stats codecs. The schema is a flat list of scalar keys, so
 * a hand-rolled codec keeps the settings package free of Bukkit config classes.
 * Output is ordered so files diff cleanly; unknown keys and malformed values
 * are rejected with a friendly reason rather than silently dropped, and
 * out-of-domain numbers are normalized by {@link PlayerSettings}.
 */
public final class SettingsYaml {

    private SettingsYaml() {
    }

    public static String serialize(PlayerSettings s) {
        StringBuilder out = new StringBuilder();
        out.append("volume: ").append(s.volume()).append('\n');
        out.append("speed: ").append(s.playbackSpeed()).append('\n');
        out.append("repeat: ").append(s.repeatMode().name().toLowerCase(Locale.ROOT)).append('\n');
        out.append("shuffle: ").append(s.shuffle()).append('\n');
        out.append("overlay-enabled: ").append(s.overlayEnabled()).append('\n');
        out.append("overlay-style: ").append(s.overlayStyle().name().toLowerCase(Locale.ROOT)).append('\n');
        out.append("auto-resume: ").append(s.autoResume()).append('\n');
        out.append("auto-play-next: ").append(s.autoPlayNext()).append('\n');
        out.append("page-size: ").append(s.pageSize()).append('\n');
        out.append("action-bar: ").append(s.actionBarEnabled()).append('\n');
        out.append("disco-enabled: ").append(s.discoEnabled()).append('\n');
        return out.toString();
    }

    public static PlayerSettings deserialize(String content) {
        if (content == null || content.isBlank()) {
            throw new SettingsFormatException("settings.errors.corrupt");
        }
        int volume = PlayerSettings.VOLUME_MAX;
        double speed = 1.0;
        RepeatMode repeat = RepeatMode.NONE;
        boolean shuffle = false;
        boolean overlayEnabled = true;
        OverlayStyle overlayStyle = OverlayStyle.BOSSBAR;
        boolean autoResume = false;
        boolean autoPlayNext = false;
        int pageSize = 36;
        boolean actionBarEnabled = true;
        boolean discoEnabled = true;

        for (String rawLine : content.split("\\R")) {
            String line = stripComment(rawLine);
            if (line.isBlank()) {
                continue;
            }
            String trimmed = line.trim();
            int colon = indexOfColonOutsideQuotes(trimmed);
            if (colon <= 0) {
                throw new SettingsFormatException("settings.errors.corrupt");
            }
            String key = trimmed.substring(0, colon).trim();
            String value = unquote(trimmed.substring(colon + 1).trim());
            switch (key) {
                case "volume" -> volume = parseInt(value);
                case "speed" -> speed = parseDouble(value);
                case "repeat" -> repeat = parseRepeat(value);
                case "shuffle" -> shuffle = parseBoolean(value);
                case "overlay-enabled" -> overlayEnabled = parseBoolean(value);
                case "overlay-style" -> overlayStyle = parseStyle(value);
                case "auto-resume" -> autoResume = parseBoolean(value);
                case "auto-play-next" -> autoPlayNext = parseBoolean(value);
                case "page-size" -> pageSize = parseInt(value);
                case "action-bar" -> actionBarEnabled = parseBoolean(value);
                case "disco-enabled" -> discoEnabled = parseBoolean(value);
                default -> throw new SettingsFormatException("settings.errors.corrupt");
            }
        }
        return new PlayerSettings(volume, speed, repeat, shuffle, overlayEnabled, overlayStyle,
                autoResume, autoPlayNext, pageSize, actionBarEnabled, discoEnabled);
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new SettingsFormatException("settings.errors.corrupt");
        }
    }

    private static double parseDouble(String value) {
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            throw new SettingsFormatException("settings.errors.corrupt");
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
        throw new SettingsFormatException("settings.errors.corrupt");
    }

    private static RepeatMode parseRepeat(String value) {
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "none" -> RepeatMode.NONE;
            case "one" -> RepeatMode.ONE;
            case "all" -> RepeatMode.ALL;
            default -> throw new SettingsFormatException("settings.errors.corrupt");
        };
    }

    private static OverlayStyle parseStyle(String value) {
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "actionbar" -> OverlayStyle.ACTIONBAR;
            case "bossbar" -> OverlayStyle.BOSSBAR;
            case "off" -> OverlayStyle.OFF;
            default -> throw new SettingsFormatException("settings.errors.corrupt");
        };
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

    /** The first {@code :} that is not inside a quoted string (values may contain colons). */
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
