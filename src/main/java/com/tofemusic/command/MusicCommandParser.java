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
            case "reload" -> ParsedCommand.reload();
            case "help" -> ParsedCommand.help(args.length >= 2 ? args[1] : null);
            default -> ParsedCommand.error("errors.unknown-subcommand", Map.of("sub", args[0]));
        };
    }

    private static ParsedCommand parsePlay(String[] args) {
        if (args.length < 2 || args[1].isBlank()) {
            return ParsedCommand.error("play.usage");
        }
        return ParsedCommand.play(args[1]);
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
        if (args.length < 2 || args[1].isBlank()) {
            return ParsedCommand.error("info.usage");
        }
        return ParsedCommand.info(args[1]);
    }
}
