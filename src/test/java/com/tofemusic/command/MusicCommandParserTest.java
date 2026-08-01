package com.tofemusic.command;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MusicCommandParserTest {

    @Test
    void emptyArgsIsHelp() {
        assertInstanceOf(ParsedCommand.Help.class, MusicCommandParser.parse(new String[0]));
        assertInstanceOf(ParsedCommand.Help.class, MusicCommandParser.parse(null));
    }

    @Test
    void playParsesSongName() {
        ParsedCommand parsed = MusicCommandParser.parse(new String[]{"play", "my_song"});
        assertInstanceOf(ParsedCommand.Play.class, parsed);
        assertEquals("my_song", ((ParsedCommand.Play) parsed).song());
    }

    @Test
    void playIsCaseInsensitive() {
        ParsedCommand parsed = MusicCommandParser.parse(new String[]{"PLAY", "Song"});
        assertInstanceOf(ParsedCommand.Play.class, parsed);
        assertEquals("Song", ((ParsedCommand.Play) parsed).song());
    }

    @Test
    void playWithoutSongIsUsageError() {
        ParsedCommand.Error error = assertInstanceOf(ParsedCommand.Error.class,
                MusicCommandParser.parse(new String[]{"play"}));
        assertEquals("play.usage", error.messageKey());
    }

    @Test
    void stopPauseResumeReloadParse() {
        assertInstanceOf(ParsedCommand.Stop.class, MusicCommandParser.parse(new String[]{"stop"}));
        assertInstanceOf(ParsedCommand.Pause.class, MusicCommandParser.parse(new String[]{"pause"}));
        assertInstanceOf(ParsedCommand.Resume.class, MusicCommandParser.parse(new String[]{"resume"}));
        assertInstanceOf(ParsedCommand.Reload.class, MusicCommandParser.parse(new String[]{"reload"}));
    }

    @Test
    void listDefaultsToPageOne() {
        ParsedCommand.List list = assertInstanceOf(ParsedCommand.List.class,
                MusicCommandParser.parse(new String[]{"list"}));
        assertEquals(1, list.page());
    }

    @Test
    void listParsesPage() {
        ParsedCommand.List list = assertInstanceOf(ParsedCommand.List.class,
                MusicCommandParser.parse(new String[]{"list", "3"}));
        assertEquals(3, list.page());
    }

    @Test
    void listRejectsInvalidOrNonPositivePages() {
        assertTrue(MusicCommandParser.parse(new String[]{"list", "abc"}) instanceof ParsedCommand.Error);
        assertTrue(MusicCommandParser.parse(new String[]{"list", "0"}) instanceof ParsedCommand.Error);
        assertTrue(MusicCommandParser.parse(new String[]{"list", "-2"}) instanceof ParsedCommand.Error);
    }

    @Test
    void infoParsesSongName() {
        ParsedCommand.Info info = assertInstanceOf(ParsedCommand.Info.class,
                MusicCommandParser.parse(new String[]{"info", "song"}));
        assertEquals("song", info.song());
    }

    @Test
    void infoWithoutSongIsUsageError() {
        ParsedCommand.Error error = assertInstanceOf(ParsedCommand.Error.class,
                MusicCommandParser.parse(new String[]{"info"}));
        assertEquals("info.usage", error.messageKey());
    }

    @Test
    void helpParsesWithOptionalTopic() {
        ParsedCommand.Help help = assertInstanceOf(ParsedCommand.Help.class,
                MusicCommandParser.parse(new String[]{"help"}));
        assertEquals(null, help.topic());

        ParsedCommand.Help topic = assertInstanceOf(ParsedCommand.Help.class,
                MusicCommandParser.parse(new String[]{"help", "play"}));
        assertEquals("play", topic.topic());
    }

    @Test
    void unknownSubcommandIsError() {
        ParsedCommand.Error error = assertInstanceOf(ParsedCommand.Error.class,
                MusicCommandParser.parse(new String[]{"nonsense"}));
        assertEquals("errors.unknown-subcommand", error.messageKey());
        assertEquals("nonsense", error.placeholders().get("sub"));
    }
}
