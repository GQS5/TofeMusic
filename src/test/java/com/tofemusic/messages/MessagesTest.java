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

    @Test
    void plainFormatSubstitutesWithoutTranslating() {
        Messages messages = Messages.defaults();
        String line = messages.plainFormat("gui.now-playing.title", "song", "bad_apple");
        assertTrue(line.contains("bad_apple"));
        assertFalse(line.contains("{song}"), "placeholder replaced");
        assertFalse(line.contains("\u00A7"), "plain format leaves & codes for the overlay to colorize");
    }

    @Test
    void nowPlayingTitleFallbackExists() {
        Messages messages = Messages.defaults();
        String title = messages.get("gui.now-playing.title");
        assertTrue(title.contains("{song}"), "now-playing title is template-driven");
    }

    @Test
    void limitReachedFallbackExists() {
        Messages messages = Messages.defaults();
        String line = messages.format("playlist.errors.limit-reached", "max", "5");
        assertTrue(line.contains("maximum"), "limit-reached message exists");
        assertTrue(line.contains("5"), "limit-reached message carries the cap");
    }

    @Test
    void playlistGuiKeysResolve() {
        Messages messages = Messages.defaults();
        assertTrue(messages.get("gui.playlists.breadcrumb").contains("Playlists"));
        assertTrue(messages.get("gui.playlist.breadcrumb").contains("{playlist}"),
                "playlist breadcrumb is template-driven");
        assertTrue(messages.get("gui.confirm.delete.title").contains("{playlist}"),
                "delete confirm title is template-driven");
        assertTrue(messages.get("gui.editor.selected").contains("{count}"),
                "editor selection counter is template-driven");
    }

    @Test
    void statsGuiKeysResolve() {
        Messages messages = Messages.defaults();
        assertTrue(messages.get("gui.stats.breadcrumb").contains("Statistics"));
        assertTrue(messages.get("gui.stats.most-played-song").contains("Most played"),
                "statistic rows have labels");
        assertTrue(messages.get("gui.stats.value.plays").contains("{count}"),
                "plays value is template-driven");
        assertTrue(messages.get("gui.stats.state.playing").contains("{song}"),
                "playing state names the current song");
        assertTrue(messages.get("gui.stats.time.long").contains("{h}"),
                "listening time formats with placeholders");
    }

    @Test
    void settingsGuiKeysResolve() {
        Messages messages = Messages.defaults();
        assertTrue(messages.get("gui.settings.breadcrumb").contains("Settings"));
        assertTrue(messages.get("gui.settings.section.playback").contains("Playback"),
                "settings are grouped into sections");
        assertTrue(messages.get("gui.settings.volume").contains("Volume"),
                "setting rows have labels");
        assertTrue(messages.get("gui.settings.auto-play-next").contains("Auto play"),
                "player rows are present");
        assertTrue(messages.get("gui.value.percent").contains("{value}"),
                "percentage value is template-driven");
        assertTrue(messages.get("gui.settings.hint.lore").contains("Left-click"),
                "rows explain the click directions");
    }
}
