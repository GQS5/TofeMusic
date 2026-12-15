package com.tofemusic.command;

import com.tofemusic.messages.Messages;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MusicHelpFormatterTest {

    private final Messages messages = Messages.defaults();

    @Test
    void helpListsAllSubcommandsWithPermissionsAndVersion() {
        List<String> lines = MusicHelpFormatter.help(messages, "0.3.0");
        assertTrue(lines.get(0).contains("0.3.0"), "header carries the plugin version");
        for (MusicSubcommand sub : MusicSubcommand.values()) {
            String joined = String.join("\n", lines);
            assertTrue(joined.contains("/music " + sub.syntax()), "help mentions " + sub.sub());
            if (sub.permission() != null) {
                assertTrue(joined.contains(sub.permission()), "help shows permission " + sub.permission());
            }
        }
    }

    @Test
    void helpForKnownCommandShowsDetails() {
        List<String> lines = MusicHelpFormatter.helpFor(messages, "0.3.0", "play");
        String joined = String.join("\n", lines);
        assertTrue(joined.contains("tofemusic.play"));
        assertTrue(joined.contains("/music play <song>"));
    }

    @Test
    void helpForUnknownCommandShowsFriendlyError() {
        List<String> lines = MusicHelpFormatter.helpFor(messages, "0.3.0", "bogus");
        assertFalse(String.join("\n", lines).contains("/music bogus"),
                "no fabricated command line for unknown topic");
    }

    @Test
    void emptyMessagesKeyFallsBackNotToBlank() {
        List<String> lines = MusicHelpFormatter.helpFor(messages, "0.3.0", "nope");
        assertEquals(1, lines.size());
        assertFalse(lines.get(0).isBlank());
    }
}
