package com.tofemusic.command;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaylistCommandParserTest {

    private static ParsedCommand.Playlist parse(String... args) {
        ParsedCommand parsed = PlaylistCommandParser.parse(args);
        return assertInstanceOf(ParsedCommand.Playlist.class, parsed);
    }

    private static ParsedCommand.Error error(String... args) {
        ParsedCommand parsed = PlaylistCommandParser.parse(args);
        return assertInstanceOf(ParsedCommand.Error.class, parsed);
    }

    @Test
    void barePlaylistShowsHelp() {
        assertEquals(PlaylistAction.HELP, parse("playlist").action());
        assertEquals(PlaylistAction.HELP, parse("playlist").action(), "no args defaults to help");
    }

    @Test
    void unknownActionIsAnError() {
        ParsedCommand.Error error = error("playlist", "frobnicate");
        assertEquals("errors.unknown-subcommand", error.messageKey());
    }

    @Test
    void noArgActionsParse() {
        for (PlaylistAction action : List.of(PlaylistAction.STATUS, PlaylistAction.LIST, PlaylistAction.STOP,
                PlaylistAction.PAUSE, PlaylistAction.RESUME, PlaylistAction.NEXT, PlaylistAction.PREVIOUS)) {
            ParsedCommand.Playlist playlist = parse("playlist", action.action());
            assertEquals(action, playlist.action());
            assertTrue(playlist.args().isEmpty());
        }
    }

    @Test
    void createKeepsMultiWordName() {
        ParsedCommand.Playlist playlist = parse("playlist", "create", "My", "Roadtrip", "2024");
        assertEquals(PlaylistAction.CREATE, playlist.action());
        assertEquals(List.of("My", "Roadtrip", "2024"), playlist.args());
    }

    @Test
    void createWithoutNameIsUsageError() {
        ParsedCommand.Error error = error("playlist", "create");
        assertEquals("playlist.errors.usage", error.messageKey());
    }

    @Test
    void renameRequiresFromAndTo() {
        ParsedCommand.Playlist playlist = parse("playlist", "rename", "old", "new");
        assertEquals(List.of("old", "new"), playlist.args());
        assertEquals("playlist.errors.usage", error("playlist", "rename", "old").messageKey());
    }

    @Test
    void removeValidatesPosition() {
        ParsedCommand.Playlist playlist = parse("playlist", "remove", "p", "3");
        assertEquals(List.of("p", "3"), playlist.args());
        assertEquals("playlist.errors.invalid-position",
                error("playlist", "remove", "p", "abc").messageKey());
        assertEquals("playlist.errors.usage", error("playlist", "remove", "p", "0").messageKey());
        assertEquals("playlist.errors.usage", error("playlist", "remove", "p").messageKey());
    }

    @Test
    void removeKeepsMultiWordPlaylistName() {
        ParsedCommand.Playlist playlist = parse("playlist", "remove", "my", "roadtrip", "3");
        assertEquals(List.of("my roadtrip", "3"), playlist.args(), "name is the whole rest of the line before the position");
    }

    @Test
    void removeStripsQuotedPlaylistName() {
        ParsedCommand.Playlist playlist = parse("playlist", "remove", "\"my", "roadtrip\"", "2");
        assertEquals(List.of("my roadtrip", "2"), playlist.args(), "surrounding quotes stripped from the name");
    }

    @Test
    void removeValidatesLastTokenAsPosition() {
        assertEquals("playlist.errors.invalid-position",
                error("playlist", "remove", "my", "roadtrip", "abc").messageKey(),
                "a non-numeric trailing token is rejected");
        assertEquals("playlist.errors.usage",
                error("playlist", "remove", "my", "roadtrip", "0").messageKey(),
                "a zero trailing token is rejected");
    }

    @Test
    void shuffleValidatesValue() {
        assertEquals(List.of("p", "on"), parse("playlist", "shuffle", "p", "on").args());
        assertEquals(List.of("p", "off"), parse("playlist", "shuffle", "p", "OFF").args());
        assertEquals(List.of("p"), parse("playlist", "shuffle", "p").args(), "value optional");
        assertEquals(List.of("My Cool Playlist", "on"),
                parse("playlist", "shuffle", "My", "Cool", "Playlist", "on").args(),
                "multi-word names work when a value is present");
        assertEquals(List.of("p sometimes"), parse("playlist", "shuffle", "p", "sometimes").args(),
                "an unknown trailing token is part of the name");
    }

    @Test
    void repeatValidatesValue() {
        assertEquals(List.of("p", "all"), parse("playlist", "repeat", "p", "all").args());
        assertEquals(List.of("My Playlist", "one"),
                parse("playlist", "repeat", "My", "Playlist", "one").args());
        assertEquals(List.of("p twice"), parse("playlist", "repeat", "p", "twice").args(),
                "an unknown trailing token is part of the name");
    }

    @Test
    void addParsesPlaylistAndSong() {
        ParsedCommand.Playlist playlist = parse("playlist", "add", "p", "My", "Song");
        assertEquals(List.of("p", "My Song"), playlist.args());
        assertEquals("playlist.errors.usage", error("playlist", "add", "p").messageKey());
    }

    @Test
    void renameSupportsQuotedMultiWordNames() {
        assertEquals(List.of("Old Name", "New Name"),
                parse("playlist", "rename", "\"Old", "Name\"", "New", "Name").args());
    }

    @Test
    void deleteAndPlayRequireName() {
        assertEquals(List.of("my"), parse("playlist", "delete", "my").args());
        assertEquals(List.of("my"), parse("playlist", "play", "my").args());
        assertEquals("playlist.errors.usage", error("playlist", "play").messageKey());
    }
}
