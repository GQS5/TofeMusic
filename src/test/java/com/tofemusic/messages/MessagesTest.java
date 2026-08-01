package com.tofemusic.messages;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagesTest {

    @Test
    void defaultsContainEveryCoreKey() {
        Messages messages = Messages.defaults();
        assertTrue(messages.get("play.started").contains("Now playing"));
        assertTrue(messages.get("errors.player-only").contains("players"));
        assertTrue(messages.get("help.header").contains("TofeMusic"));
    }

    @Test
    void reloadMessagesResolve() {
        Messages messages = Messages.defaults();
        assertTrue(messages.get("reload.complete").contains("Reload complete"));
        assertTrue(messages.get("reload.usage").contains("Usage"));
        assertTrue(messages.get("reload.unknown-scope").contains("Unknown reload scope"));
        assertTrue(messages.get("reload.songs").contains("{before}"), "diff line is template-driven");
    }

    @Test
    void formatSubstitutesPlaceholders() {
        Messages messages = Messages.defaults();
        String line = messages.format("play.started", "song", "my_song");
        assertTrue(line.contains("my_song"));
        assertFalse(line.contains("{song}"), "placeholder replaced");
    }

    @Test
    void unknownPlaceholdersRemainUnsubstituted() {
        Messages messages = Messages.defaults();
        String line = messages.format("play.started", Map.of("not_a_key", "x"));
        assertTrue(line.contains("{song}"));
    }

    @Test
    void missingKeyFallsBackToKeyName() {
        Messages messages = Messages.defaults();
        assertEquals("nope.missing", messages.get("nope.missing"));
    }

    @Test
    void customTemplatesOverlayDefaults() {
        // Simulate a messages.yml that overrides one key and adds another.
        org.bukkit.configuration.file.YamlConfiguration config =
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.StringReader("play:\n  started: 'Now: {song}'\n"));
        Messages messages = Messages.load(config);
        assertTrue(messages.get("play.started").contains("Now:"), "overridden key wins");
        assertTrue(messages.get("stop.stopped").contains("stopped"), "unoverridden key keeps fallback");
    }

    @Test
    void colorCodesAreTranslated() {
        Messages messages = Messages.defaults();
        String line = messages.format("play.started", "song", "x");
        assertTrue(line.contains("\u00A7a"), "color code translated to section sign");
        assertFalse(line.contains("&a"), "raw color code gone");
    }

    @Test
    void prefixedPrependsPrefix() {
        Messages messages = Messages.defaults();
        String line = messages.prefixed("stop.stopped");
        assertTrue(line.startsWith("\u00A78"), "prefix rendered first");
        assertTrue(line.contains("stopped"));
    }
}
