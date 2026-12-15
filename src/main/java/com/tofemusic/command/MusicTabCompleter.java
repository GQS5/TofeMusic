package com.tofemusic.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Pure tab-completion logic for {@code /music}. Filters subcommands by the
 * sender's permissions, completes song names for the play/info subcommands,
 * and completes playlist actions, playlist names and option values for the
 * playlist subcommand.
 */
public final class MusicTabCompleter {

    private static final List<String> RELOAD_SCOPES = List.of("songs", "all");
    private static final List<String> REPEAT_VALUES = List.of("none", "all", "one");
    private static final List<String> SHUFFLE_VALUES = List.of("on", "off");

    private MusicTabCompleter() {
    }

    public static List<String> complete(String[] args, Predicate<String> hasPermission, List<String> songs) {
        return complete(args, hasPermission, songs, List.of());
    }

    public static List<String> complete(String[] args, Predicate<String> hasPermission, List<String> songs,
                                        List<String> playlists) {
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
            if (sub.equals("playlist") && hasPermission.test(Permissions.PLAYLIST)) {
                return filter(playlistActionNames(), prefix);
            }
        }
        if (args.length >= 3) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("playlist") && hasPermission.test(Permissions.PLAYLIST)) {
                return completePlaylistAction(args, songs, playlists);
            }
        }
        return List.of();
    }

    private static List<String> completePlaylistAction(String[] args, List<String> songs, List<String> playlists) {
        PlaylistAction action = PlaylistAction.from(args[1]);
        if (action == null) {
            return List.of();
        }
        String prefix = stripLeadingQuote(args[args.length - 1]);
        if (args.length == 3) {
            switch (action) {
                case DELETE, SHOW, CLEAR, PLAY, ADD, REMOVE, SHUFFLE, REPEAT, RENAME -> {
                    return filter(playlists, prefix);
                }
                default -> {
                }
            }
        }
        if (action == PlaylistAction.ADD && args.length == 4) {
            return filter(songs, prefix);
        }
        if (action == PlaylistAction.SHUFFLE && args.length == 4) {
            return filter(SHUFFLE_VALUES, prefix);
        }
        if (action == PlaylistAction.REPEAT && args.length == 4) {
            return filter(REPEAT_VALUES, prefix);
        }
        return List.of();
    }

    private static List<String> playlistActionNames() {
        List<String> result = new ArrayList<>();
        for (PlaylistAction action : PlaylistAction.values()) {
            result.add(action.action());
        }
        return result;
    }

    private static List<String> allowedSubcommands(Predicate<String> hasPermission, String prefix) {
        List<String> result = new ArrayList<>();
        for (MusicSubcommand sub : MusicSubcommand.values()) {
            if ((sub.permission() == null || hasPermission.test(sub.permission()))
                    && startsWithIgnoreCase(sub.sub(), prefix)) {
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
