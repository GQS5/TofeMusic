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
            case RENAME -> parseRename(action, rest);
            case ADD -> parseAdd(action, rest);
            case REMOVE -> parseRemove(action, rest);
            case SHUFFLE -> parseOption(action, rest, java.util.Set.of("on", "off"),
                    "playlist.errors.shuffle-value");
            case REPEAT -> parseOption(action, rest, java.util.Set.of("none", "all", "one"),
                    "playlist.errors.repeat-value");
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

    /**
     * Rename: the first quoted-or-single token is the old name, everything
     * after it is the new name. {@code rename "My Mix" New Name} works.
     */
    private static ParsedCommand parseRename(PlaylistAction action, String[] rest) {
        List<String> tokens = tokenize(rest);
        if (tokens.size() < 2) {
            return usage(action);
        }
        String from = tokens.get(0);
        String to = String.join(" ", tokens.subList(1, tokens.size()));
        return ParsedCommand.playlist(action, List.of(from, to));
    }

    /** Add: the first quoted-or-single token is the playlist, the rest is the song. */
    private static ParsedCommand parseAdd(PlaylistAction action, String[] rest) {
        List<String> tokens = tokenize(rest);
        if (tokens.size() < 2) {
            return usage(action);
        }
        String name = tokens.get(0);
        String song = String.join(" ", tokens.subList(1, tokens.size()));
        return ParsedCommand.playlist(action, List.of(name, song));
    }

    /**
     * Shuffle/repeat: when the last token is a known value it is the option and
     * everything before it is the playlist name; otherwise the whole input is
     * the playlist name and the option is toggled.
     */
    private static ParsedCommand parseOption(PlaylistAction action, String[] rest,
                                             java.util.Set<String> values, String errorKey) {
        if (rest.length < 1) {
            return usage(action);
        }
        String last = rest[rest.length - 1].toLowerCase(Locale.ROOT);
        if (values.contains(last)) {
            String name = String.join(" ", java.util.Arrays.copyOf(rest, rest.length - 1)).trim();
            if (name.isEmpty()) {
                return usage(action);
            }
            return ParsedCommand.playlist(action, List.of(name, last));
        }
        return ParsedCommand.playlist(action, List.of(String.join(" ", rest)));
    }

    /**
     * Splits already space-split Bukkit args into logical tokens, honoring
     * double quotes so a playlist name with spaces stays one token.
     */
    static List<String> tokenize(String[] tokens) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (String token : tokens) {
            for (int i = 0; i < token.length(); i++) {
                char c = token.charAt(i);
                if (c == '"') {
                    inQuotes = !inQuotes;
                } else {
                    current.append(c);
                }
            }
            if (inQuotes) {
                current.append(' ');
            } else if (current.length() > 0) {
                result.add(current.toString());
                current.setLength(0);
            }
        }
        if (current.length() > 0) {
            result.add(current.toString().trim());
        }
        return result;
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
