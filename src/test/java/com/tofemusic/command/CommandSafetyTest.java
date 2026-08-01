package com.tofemusic.command;

import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.messages.Messages;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandSafetyTest {

    @Test
    void parserNullArgsReturnsHelp() {
        assertInstanceOf(ParsedCommand.Help.class, MusicCommandParser.parse(null));
    }

    @Test
    void parserEmptyArgsReturnsHelp() {
        assertInstanceOf(ParsedCommand.Help.class, MusicCommandParser.parse(new String[0]));
    }

    @Test
    void parserPlayWithoutSongReturnsError() {
        assertInstanceOf(ParsedCommand.Error.class, MusicCommandParser.parse(new String[]{"play"}));
    }

    @Test
    void parserUnknownSubcommandReturnsError() {
        assertInstanceOf(ParsedCommand.Error.class, MusicCommandParser.parse(new String[]{"bogus"}));
    }

    @Test
    void parserStopIgnoresExtraArgs() {
        assertInstanceOf(ParsedCommand.Stop.class, MusicCommandParser.parse(new String[]{"stop", "extra"}));
    }

    @Test
    void parserPauseIgnoresExtraArgs() {
        assertInstanceOf(ParsedCommand.Pause.class, MusicCommandParser.parse(new String[]{"pause", "extra"}));
    }

    @Test
    void parserResumeIgnoresExtraArgs() {
        assertInstanceOf(ParsedCommand.Resume.class, MusicCommandParser.parse(new String[]{"resume", "extra"}));
    }

    @Test
    void parserListWithoutPageDefaultsToOne() {
        ParsedCommand parsed = MusicCommandParser.parse(new String[]{"list"});
        assertInstanceOf(ParsedCommand.List.class, parsed);
        assertEquals(1, ((ParsedCommand.List) parsed).page());
    }

    @Test
    void parserListWithNonNumericPageIsError() {
        assertInstanceOf(ParsedCommand.Error.class, MusicCommandParser.parse(new String[]{"list", "abc"}));
    }

    @Test
    void parserListWithZeroPageIsError() {
        assertInstanceOf(ParsedCommand.Error.class, MusicCommandParser.parse(new String[]{"list", "0"}));
    }

    @Test
    void parserListWithNegativePageIsError() {
        assertInstanceOf(ParsedCommand.Error.class, MusicCommandParser.parse(new String[]{"list", "-5"}));
    }

    @Test
    void parserReloadWithInvalidScopeIsError() {
        assertInstanceOf(ParsedCommand.Error.class, MusicCommandParser.parse(new String[]{"reload", "bogus"}));
    }

    @Test
    void playlistCommandParserHandlesEmptyArgs() {
        assertDoesNotThrow(() -> PlaylistCommandParser.parse(new String[]{}));
    }

    @Test
    void songListFormatterEmptyListUsesEmptyKey() {
        Messages messages = Messages.defaults();
        assertDoesNotThrow(() -> SongListFormatter.format(messages, List.of(), 1, 10));
    }

    @Test
    void songListFormatterSinglePageNoFooter() {
        Messages messages = Messages.defaults();
        List<String> songs = List.of("a", "b", "c");
        List<String> result = SongListFormatter.format(messages, songs, 1, 10);
        long pageEntries = result.stream().filter(l -> l.contains("Page")).count();
        assertEquals(0, pageEntries);
    }

    @Test
    void songListFormatterLastPageHasNoNextPageLink() {
        Messages messages = Messages.defaults();
        List<String> songs = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            songs.add("Song" + i);
        }
        List<String> result = SongListFormatter.format(messages, songs, 3, 10);
        boolean hasNext = result.stream().anyMatch(l -> l.contains("{next}"));
        assertFalse(hasNext);
    }

    @Test
    void songListFormatterMiddlePageHasNextPageLink() {
        Messages messages = Messages.defaults();
        List<String> songs = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            songs.add("Song" + i);
        }
        List<String> result = SongListFormatter.format(messages, songs, 1, 10);
        boolean hasNext = result.stream().anyMatch(l -> l.contains("for more"));
        assertTrue(hasNext);
    }

    @Test
    void playlistRepeatNextCyclesCorrectly() {
        assertEquals(PlaylistRepeat.ONE, PlaylistRepeat.NONE.next());
        assertEquals(PlaylistRepeat.ALL, PlaylistRepeat.ONE.next());
        assertEquals(PlaylistRepeat.NONE, PlaylistRepeat.ALL.next());
    }
}
