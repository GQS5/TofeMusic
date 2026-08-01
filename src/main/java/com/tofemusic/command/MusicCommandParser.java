package com.tofemusic.command;

import java.util.Locale;
import java.util.Map;

/**
 * Parses the raw argument array of {@code /music} into a typed, sealed command.
 * Pure and side-effect free so it can be unit-tested without a server.
 */
public final class MusicCommandParser {

    private MusicCommandParser() {
    }

    public static ParsedCommand parse(String[] args) {
        if (args == null || args.length == 0) {
            return ParsedCommand.help();
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        return switch (sub) {
            case "play" -> parsePlay(args);
            case "stop" -> ParsedCommand.stop();
            case "pause" -> ParsedCommand.pause();
            case "resume" -> ParsedCommand.resume();
            case "list" -> parseList(args);
            case "info" -> parseInfo(args);
            case "reload" -> parseReload(args);
            case "gui" -> ParsedCommand.gui();
            case "playlist" -> PlaylistCommandParser.parse(args);
            case "help" -> ParsedCommand.help(args.length >= 2 ? args[1] : null);
            default -> ParsedCommand.error("errors.unknown-subcommand", Map.of("sub", args[0]));
        };
    }

    private static ParsedCommand parsePlay(String[] args) {
        String song = joinSongName(args);
        if (song == null) {
            return ParsedCommand.error("play.usage");
        }
        return ParsedCommand.play(song);
    }

    private static ParsedCommand parseList(String[] args) {
        if (args.length < 2) {
            return ParsedCommand.list(1);
        }
        try {
            int page = Integer.parseInt(args[1]);
            return page >= 1 ? ParsedCommand.list(page) : ParsedCommand.error("errors.invalid-page", Map.of("value", args[1]));
        } catch (NumberFormatException e) {
            return ParsedCommand.error("errors.invalid-page", Map.of("value", args[1]));
        }
    }

    private static ParsedCommand parseInfo(String[] args) {
        String song = joinSongName(args);
        if (song == null) {
            return ParsedCommand.error("info.usage");
        }
        return ParsedCommand.info(song);
    }

    /**
     * Parses the optional reload scope. Every scope currently reloads the song
     * library (the only runtime-reloadable resource): no scope and {@code songs}
     * are the default; {@code all} means "every reloadable scope". Anything else
     * is rejected with a friendly usage error.
     */
    private static ParsedCommand parseReload(String[] args) {
        if (args.length < 2) {
            return ParsedCommand.reload("songs");
        }
        String scope = args[1].toLowerCase(Locale.ROOT);
        if (scope.equals("songs") || scope.equals("all")) {
            return ParsedCommand.reload(scope);
        }
        return ParsedCommand.error("reload.unknown-scope", Map.of("value", args[1]));
    }

    /**
     * Joins every argument after the subcommand into a single song name so
     * names with spaces survive Bukkit's space-delimited argument splitting.
     * One pair of surrounding double quotes is stripped when present; quotes
     * are optional. Returns {@code null} when nothing usable follows the
     * subcommand.
     */
    private static String joinSongName(String[] args) {
        if (args == null || args.length < 2) {
            return null;
        }
        StringBuilder joined = new StringBuilder(args[1]);
        for (int i = 2; i < args.length; i++) {
            joined.append(' ').append(args[i]);
        }
        String song = joined.toString();
        if (song.length() >= 2 && song.charAt(0) == '"' && song.charAt(song.length() - 1) == '"') {
            song = song.substring(1, song.length() - 1);
        }
        return song.isBlank() ? null : song;
    }
}
