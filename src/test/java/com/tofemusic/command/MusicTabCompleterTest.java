package com.tofemusic.command;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MusicTabCompleterTest {

    @Test
    void emptyArgsCompletesAllAllowedSubcommands() {
        List<String> result = MusicTabCompleter.complete(new String[0], perm -> true, List.of());
        assertEquals(12, result.size(), "Phase 7 adds /music admin");
        assertTrue(result.contains("admin"));
        assertTrue(result.contains("play"));
        assertTrue(result.contains("gui"));
        assertTrue(result.contains("help"));
        assertTrue(result.contains("playlist"));
        assertTrue(result.contains("toggle"));
    }

    @Test
    void subcommandsFilteredByPermission() {
        List<String> result = MusicTabCompleter.complete(new String[]{"p"},
                perm -> perm.equals(Permissions.PLAY), List.of());
        assertEquals(List.of("play"), result);
    }

    @Test
    void prefixFiltersSubcommands() {
        List<String> result = MusicTabCompleter.complete(new String[]{"st"}, perm -> true, List.of());
        assertEquals(List.of("stop"), result);
    }

    @Test
    void playCompletesSongsByPrefix() {
        List<String> songs = List.of("Alpha", "Alpine", "Beta");
        List<String> result = MusicTabCompleter.complete(new String[]{"play", "alp"}, perm -> true, songs);
        assertEquals(List.of("Alpha", "Alpine"), result);
    }

    @Test
    void playCompletionIsCaseInsensitive() {
        List<String> result = MusicTabCompleter.complete(new String[]{"play", "BETA"}, perm -> true, List.of("Beta"));
        assertEquals(List.of("Beta"), result);
    }

    @Test
    void playCompletesFullSongNameContainingSpaces() {
        List<String> result = MusicTabCompleter.complete(new String[]{"play", "bad"},
                perm -> true, List.of("Bad Apple", "beta"));
        assertEquals(List.of("Bad Apple"), result);
    }

    @Test
    void playCompletionHandlesQuotedPrefix() {
        List<String> result = MusicTabCompleter.complete(new String[]{"play", "\"Bad", "Apple\""},
                perm -> true, List.of("Bad Apple"));
        assertEquals(List.of(), result, "nothing completes mid-quoted-word with a third arg");

        List<String> typed = MusicTabCompleter.complete(new String[]{"play", "\"Ba"},
                perm -> true, List.of("Bad Apple"));
        assertEquals(List.of("Bad Apple"), typed);
    }

    @Test
    void playCompletionMatchesMultiWordPrefixCaseInsensitively() {
        List<String> result = MusicTabCompleter.complete(new String[]{"play", "BAD", "A"},
                perm -> true, List.of("Bad Apple"));
        assertEquals(List.of(), result, "client cannot merge suggestions across args");

        List<String> single = MusicTabCompleter.complete(new String[]{"play", "BAD A"},
                perm -> true, List.of("Bad Apple"));
        assertEquals(List.of("Bad Apple"), single);
    }

    @Test
    void infoCompletesSongs() {
        List<String> result = MusicTabCompleter.complete(new String[]{"info", "x"}, perm -> true, List.of("Xylophone"));
        assertEquals(List.of("Xylophone"), result);
    }

    @Test
    void nonSongSubcommandDoesNotCompleteSongs() {
        List<String> result = MusicTabCompleter.complete(new String[]{"stop", "x"}, perm -> true, List.of("Xylophone"));
        assertTrue(result.isEmpty());
    }

    @Test
    void thirdArgumentCompletesNothing() {
        List<String> result = MusicTabCompleter.complete(new String[]{"play", "a", "b"}, perm -> true, List.of("a b"));
        assertTrue(result.isEmpty());
    }

    @Test
    void songCompletionRespectsPlayPermission() {
        List<String> allowed = MusicTabCompleter.complete(new String[]{"play", "a"},
                perm -> perm.equals(Permissions.PLAY), List.of("Alpha"));
        assertEquals(List.of("Alpha"), allowed);

        List<String> denied = MusicTabCompleter.complete(new String[]{"play", "a"},
                perm -> perm.equals(Permissions.INFO), List.of("Alpha"));
        assertTrue(denied.isEmpty(), "song completion for play requires the play permission");
    }

    @Test
    void reloadCompletesScopes() {
        List<String> empty = MusicTabCompleter.complete(new String[]{"reload", ""}, perm -> true, List.of());
        assertEquals(List.of("songs", "all"), empty);

        List<String> s = MusicTabCompleter.complete(new String[]{"reload", "s"}, perm -> true, List.of());
        assertEquals(List.of("songs"), s);

        List<String> a = MusicTabCompleter.complete(new String[]{"reload", "A"}, perm -> true, List.of());
        assertEquals(List.of("all"), a, "scope completion is case-insensitive");
    }

    @Test
    void reloadScopeCompletionRespectsPermission() {
        List<String> allowed = MusicTabCompleter.complete(new String[]{"reload", "s"},
                perm -> perm.equals(Permissions.RELOAD), List.of());
        assertEquals(List.of("songs"), allowed);

        List<String> denied = MusicTabCompleter.complete(new String[]{"reload", "s"},
                perm -> perm.equals(Permissions.PLAY), List.of());
        assertTrue(denied.isEmpty(), "reload scope completion requires the reload permission");
    }

    @Test
    void playlistCompletesActions() {
        List<String> result = MusicTabCompleter.complete(new String[]{"playlist", "c"},
                perm -> true, List.of(), List.of("chill"));
        assertTrue(result.contains("create"));
        assertTrue(result.contains("clear"));
    }

    @Test
    void playlistCompletesPlaylistNamesForPlaybackActions() {
        List<String> playlists = List.of("Roadtrip", "Chill");
        for (String action : List.of("play", "show", "delete", "add", "remove", "shuffle", "repeat")) {
            List<String> result = MusicTabCompleter.complete(new String[]{"playlist", action, "r"},
                    perm -> true, List.of(), playlists);
            assertEquals(List.of("Roadtrip"), result, action + " completes playlist names");
        }
    }

    @Test
    void playlistCreateDoesNotCompleteExistingNames() {
        List<String> result = MusicTabCompleter.complete(new String[]{"playlist", "create", "R"},
                perm -> true, List.of(), List.of("Roadtrip"));
        assertTrue(result.isEmpty(), "create is free-form");
    }

    @Test
    void playlistCompletesRepeatAndShuffleValues() {
        assertEquals(List.of("all"),
                MusicTabCompleter.complete(new String[]{"playlist", "repeat", "p", "a"},
                        perm -> true, List.of(), List.of("p")));
        assertEquals(List.of("on", "off"),
                MusicTabCompleter.complete(new String[]{"playlist", "shuffle", "p", ""},
                        perm -> true, List.of(), List.of("p")));
    }

    @Test
    void playlistCompletesSongsForAdd() {
        List<String> result = MusicTabCompleter.complete(new String[]{"playlist", "add", "p", "alp"},
                perm -> true, List.of("Alpha", "Alpine", "Beta"), List.of("p"));
        assertEquals(List.of("Alpha", "Alpine"), result);
    }

    @Test
    void playlistCompletionRespectsPermission() {
        List<String> denied = MusicTabCompleter.complete(new String[]{"playlist", "pl"},
                perm -> perm.equals(Permissions.PLAY), List.of(), List.of("playlist"));
        assertTrue(denied.isEmpty(), "playlist completion requires the playlist permission");
    }
}
