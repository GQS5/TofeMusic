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
    void playJoinsMultipleWordsAsOneSongName() {
        ParsedCommand parsed = MusicCommandParser.parse(new String[]{"play", "Bad", "Apple"});
        assertInstanceOf(ParsedCommand.Play.class, parsed);
        assertEquals("Bad Apple", ((ParsedCommand.Play) parsed).song());
    }

    @Test
    void playSupportsQuotedSongName() {
        ParsedCommand parsed = MusicCommandParser.parse(new String[]{"play", "\"Never", "Gonna", "Give", "You", "Up\""});
        assertInstanceOf(ParsedCommand.Play.class, parsed);
        assertEquals("Never Gonna Give You Up", ((ParsedCommand.Play) parsed).song());
    }

    @Test
    void playWithQuotedSingleWordStripsQuotes() {
        ParsedCommand parsed = MusicCommandParser.parse(new String[]{"play", "\"Song\""});
        assertInstanceOf(ParsedCommand.Play.class, parsed);
        assertEquals("Song", ((ParsedCommand.Play) parsed).song());
    }

    @Test
    void playWithBlankOrQuotedBlankNameIsUsageError() {
        ParsedCommand.Error blank = assertInstanceOf(ParsedCommand.Error.class,
                MusicCommandParser.parse(new String[]{"play", "  "}));
        assertEquals("play.usage", blank.messageKey());

        ParsedCommand.Error quoted = assertInstanceOf(ParsedCommand.Error.class,
                MusicCommandParser.parse(new String[]{"play", "\"\""}));
        assertEquals("play.usage", quoted.messageKey());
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
    void reloadDefaultsToSongsScope() {
        ParsedCommand.Reload reload = assertInstanceOf(ParsedCommand.Reload.class,
                MusicCommandParser.parse(new String[]{"reload"}));
        assertEquals("songs", reload.scope());
    }

    @Test
    void reloadParsesExplicitScopes() {
        ParsedCommand.Reload songs = assertInstanceOf(ParsedCommand.Reload.class,
                MusicCommandParser.parse(new String[]{"reload", "songs"}));
        assertEquals("songs", songs.scope());

        ParsedCommand.Reload all = assertInstanceOf(ParsedCommand.Reload.class,
                MusicCommandParser.parse(new String[]{"reload", "ALL"}));
        assertEquals("all", all.scope(), "scope is case-insensitive");
    }

    @Test
    void reloadRejectsUnknownScope() {
        ParsedCommand.Error error = assertInstanceOf(ParsedCommand.Error.class,
                MusicCommandParser.parse(new String[]{"reload", "config"}));
        assertEquals("reload.unknown-scope", error.messageKey());
        assertEquals("config", error.placeholders().get("value"));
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
    void infoJoinsMultipleWordsAsOneSongName() {
        ParsedCommand.Info info = assertInstanceOf(ParsedCommand.Info.class,
                MusicCommandParser.parse(new String[]{"info", "My", "Lobby", "Theme"}));
        assertEquals("My Lobby Theme", info.song());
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
    void guiParses() {
        ParsedCommand parsed = MusicCommandParser.parse(new String[]{"gui"});
        assertInstanceOf(ParsedCommand.Gui.class, parsed);
    }

    @Test
    void guiIsCaseInsensitive() {
        ParsedCommand parsed = MusicCommandParser.parse(new String[]{"GUI"});
        assertInstanceOf(ParsedCommand.Gui.class, parsed);
    }

    @Test
    void unknownSubcommandIsError() {
        ParsedCommand.Error error = assertInstanceOf(ParsedCommand.Error.class,
                MusicCommandParser.parse(new String[]{"nonsense"}));
        assertEquals("errors.unknown-subcommand", error.messageKey());
        assertEquals("nonsense", error.placeholders().get("sub"));
    }
}
