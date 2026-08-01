package com.tofemusic.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Pure tab-completion logic for {@code /music}. Filters subcommands by the
 * sender's permissions and completes song names for the play/info subcommands.
 */
public final class MusicTabCompleter {

    private static final List<String> RELOAD_SCOPES = List.of("songs", "all");

    private MusicTabCompleter() {
    }

    public static List<String> complete(String[] args, Predicate<String> hasPermission, List<String> songs) {
        if (args == null || args.length == 0) {
            return allowedSubcommands(hasPermission, "");
        }
        if (args.length == 1) {
            return allowedSubcommands(hasPermission, args[0]);
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            String prefix = stripLeadingQuote(args[1]);
            if (sub.equals("reload") && hasPermission.test(Permissions.RELOAD)) {
                return filter(RELOAD_SCOPES, prefix);
            }
            if (sub.equals("play") && hasPermission.test(Permissions.PLAY)) {
                return filter(songs, prefix);
            }
            if (sub.equals("info") && hasPermission.test(Permissions.INFO)) {
                return filter(songs, prefix);
            }
        }
        return List.of();
    }

    private static List<String> allowedSubcommands(Predicate<String> hasPermission, String prefix) {
        List<String> result = new ArrayList<>();
        for (MusicSubcommand sub : MusicSubcommand.values()) {
            if (hasPermission.test(sub.permission()) && startsWithIgnoreCase(sub.sub(), prefix)) {
                result.add(sub.sub());
            }
        }
        return result;
    }

    private static List<String> filter(List<String> candidates, String prefix) {
        List<String> result = new ArrayList<>();
        for (String candidate : candidates) {
            if (startsWithIgnoreCase(candidate, prefix)) {
                result.add(candidate);
            }
        }
        return result;
    }

    private static boolean startsWithIgnoreCase(String value, String prefix) {
        return value.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    private static String stripLeadingQuote(String prefix) {
        return prefix.length() > 0 && prefix.charAt(0) == '"' ? prefix.substring(1) : prefix;
    }
}
