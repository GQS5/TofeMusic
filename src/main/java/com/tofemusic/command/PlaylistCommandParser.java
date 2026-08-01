package com.tofemusic.command;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Parses the {@code /music playlist} sub-command into a typed
 * {@link ParsedCommand.Playlist}. Pure and side-effect free so it can be
 * unit-tested without a server. Validation here is structural (argument count,
 * numeric position, on/off and repeat values); song/playlist name semantics are
 * the coordinator's job.
 */
public final class PlaylistCommandParser {

    private PlaylistCommandParser() {
    }

    public static ParsedCommand parse(String[] args) {
        if (args == null || args.length < 2) {
            return ParsedCommand.playlist(PlaylistAction.HELP, List.of());
        }
        PlaylistAction action = PlaylistAction.from(args[1]);
        if (action == null) {
            return ParsedCommand.error("errors.unknown-subcommand", Map.of("sub", args[1]));
        }
        String[] rest = Arrays.copyOfRange(args, 2, args.length);
        return switch (action) {
            case STATUS, LIST, STOP, PAUSE, RESUME, NEXT, PREVIOUS -> ParsedCommand.playlist(action, List.of());
            case CREATE, DELETE, SHOW, CLEAR, PLAY -> requireTokens(action, rest, 1);
            case RENAME -> requireTokens(action, rest, 2);
            case ADD -> requireTokens(action, rest, 2);
            case REMOVE -> parseRemove(action, rest);
            case SHUFFLE -> parseShuffle(action, rest);
            case REPEAT -> parseRepeat(action, rest);
            case HELP -> ParsedCommand.playlist(action, topic(rest));
        };
    }

    private static ParsedCommand requireTokens(PlaylistAction action, String[] rest, int minimum) {
        if (rest.length < minimum) {
            return usage(action);
        }
        return ParsedCommand.playlist(action, tokens(rest));
    }

    private static ParsedCommand parseRemove(PlaylistAction action, String[] rest) {
        if (rest.length < 2) {
            return usage(action);
        }
        String positionToken = rest[rest.length - 1];
        try {
            int position = Integer.parseInt(positionToken);
            if (position < 1) {
                return usage(action);
            }
        } catch (NumberFormatException e) {
            return ParsedCommand.error("playlist.errors.invalid-position", Map.of("value", positionToken));
        }
        return ParsedCommand.playlist(action, List.of(joinName(rest, rest.length - 1), positionToken));
    }

    /**
     * Joins the tokens before {@code exclusiveEnd} into a single playlist name,
     * so names containing spaces survive Bukkit's space-delimited argument
     * splitting. One pair of surrounding double quotes is stripped, mirroring
     * the name handling of the other playlist actions.
     */
    private static String joinName(String[] rest, int exclusiveEnd) {
        StringBuilder joined = new StringBuilder(rest[0]);
        for (int i = 1; i < exclusiveEnd; i++) {
            joined.append(' ').append(rest[i]);
        }
        String name = joined.toString();
        if (name.length() >= 2 && name.charAt(0) == '"' && name.charAt(name.length() - 1) == '"') {
            return name.substring(1, name.length() - 1);
        }
        return name;
    }

    private static ParsedCommand parseShuffle(PlaylistAction action, String[] rest) {
        if (rest.length < 1) {
            return usage(action);
        }
        if (rest.length >= 2) {
            String value = rest[1].toLowerCase(Locale.ROOT);
            if (!value.equals("on") && !value.equals("off")) {
                return ParsedCommand.error("playlist.errors.shuffle-value", Map.of("value", rest[1]));
            }
            return ParsedCommand.playlist(action, lowercased(rest));
        }
        return ParsedCommand.playlist(action, tokens(rest));
    }

    private static ParsedCommand parseRepeat(PlaylistAction action, String[] rest) {
        if (rest.length < 1) {
            return usage(action);
        }
        if (rest.length >= 2) {
            String value = rest[1].toLowerCase(Locale.ROOT);
            if (!value.equals("none") && !value.equals("all") && !value.equals("one")) {
                return ParsedCommand.error("playlist.errors.repeat-value", Map.of("value", rest[1]));
            }
            return ParsedCommand.playlist(action, lowercased(rest));
        }
        return ParsedCommand.playlist(action, tokens(rest));
    }

    private static List<String> lowercased(String[] rest) {
        List<String> normalized = new ArrayList<>(List.of(rest));
        if (!normalized.isEmpty()) {
            normalized.set(normalized.size() - 1, normalized.get(normalized.size() - 1).toLowerCase(Locale.ROOT));
        }
        return List.copyOf(normalized);
    }

    private static List<String> topic(String[] rest) {
        if (rest.length == 0) {
            return List.of();
        }
        List<String> topic = new ArrayList<>();
        for (String token : rest) {
            topic.add(token.toLowerCase(Locale.ROOT));
        }
        return List.copyOf(topic);
    }

    private static List<String> tokens(String[] rest) {
        return List.of(rest);
    }

    private static ParsedCommand usage(PlaylistAction action) {
        return ParsedCommand.error("playlist.errors.usage", Map.of("action", action.action()));
    }
}
