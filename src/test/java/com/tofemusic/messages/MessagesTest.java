package com.tofemusic.messages;

import com.tofemusic.test.TestText;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagesTest {

    private static Messages loaded(String yaml) {
        return Messages.load(YamlConfiguration.loadConfiguration(new StringReader(yaml)));
    }

    @Test
    void defaultsContainEveryCoreKey() {
        Messages messages = Messages.defaults();
        assertTrue(messages.get("play.started").contains("Now playing"));
        assertTrue(messages.get("errors.player-only").contains("players"));
        assertTrue(messages.get("help.header").contains("TofeMusic"));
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
        Messages messages = loaded("play:\n  started: 'Now: {song}'\n");
        assertTrue(messages.get("play.started").contains("Now:"), "overridden key wins");
        assertTrue(messages.get("stop.stopped").contains("stopped"), "unoverridden key keeps fallback");
    }

    @Test
    void legacyCodesAreTranslated() {
        Messages messages = Messages.defaults();
        String line = messages.format("play.started", "song", "x");
        assertTrue(line.contains("\u00A7a"), "legacy code translated to section sign");
        assertFalse(line.contains("&a"), "raw legacy code gone");
    }

    @Test
    void miniMessageGradientsAreTranslated() {
        Messages messages = loaded("gradient: '<gradient:#FFD54F:#FF8F00><bold>Music</bold></gradient>'\n");
        String line = messages.format("gradient");
        assertTrue(TestText.plain(line).contains("Music"), line);
        assertFalse(line.contains("<gradient"), "MiniMessage tags are parsed, not shown raw: " + line);
        assertFalse(line.contains("<bold"), line);
        assertTrue(line.contains("\u00A7x"), "gradient serializes to per-character hex codes: " + line);
    }

    @Test
    void malformedTagFallsBackToPlainText() {
        Messages messages = loaded("broken: '<notatag>Hello'\n");
        String line = messages.format("broken");
        assertTrue(line.contains("Hello"), "the readable text survives: " + line);
        assertFalse(line.contains("notatag"), "the broken tag is stripped: " + line);
    }

    @Test
    void placeholderValuesCannotInjectMiniMessageTags() {
        Messages messages = loaded("greet: '<gray>Hi {name}</gray>'\n");
        String line = messages.format("greet", "name", "<red>x");
        assertTrue(line.contains("<red>x"), "the value is shown literally: " + line);
        assertFalse(line.contains("\u00A7cx"), "the value cannot start a red style: " + line);
    }

    @Test
    void prefixedPrependsThePrefix() {
        Messages messages = Messages.defaults();
        String line = messages.prefixed("stop.stopped");
        assertTrue(TestText.plain(line).contains("TofeMusic"), "prefix rendered first: " + line);
        assertTrue(line.contains("stopped"));
        assertFalse(line.contains("<gradient"), "the prefix is parsed");
    }

    @Test
    void plainFormatSubstitutesWithoutTranslating() {
        Messages messages = Messages.defaults();
        String line = messages.plainFormat("gui.now-playing.title", "song", "bad_apple");
        assertTrue(line.contains("bad_apple"));
        assertFalse(line.contains("{song}"), "placeholder replaced");
        assertFalse(line.contains("\u00A7"), "plain format leaves styling to the overlay");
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
    void everyGuiKeyUsedByTheViewsResolves() {
        Messages messages = Messages.defaults();
        List<String> keys = List.of(
                "gui.title", "gui.loading", "gui.error.lore", "gui.error.retry",
                "gui.nav.back", "gui.nav.back-lore", "gui.nav.page", "gui.nav.next-page",
                "gui.nav.prev-page",
                "gui.bar.repeat-on", "gui.bar.repeat-off", "gui.bar.repeat-on-lore",
                "gui.bar.repeat-off-lore", "gui.bar.prev", "gui.bar.prev-lore",
                "gui.bar.prev-disabled", "gui.bar.next", "gui.bar.next-lore",
                "gui.bar.next-disabled", "gui.bar.disabled-lore",
                "gui.bar.now-playing.idle", "gui.bar.now-playing.idle-lore",
                "gui.bar.now-playing.active", "gui.bar.now-playing.artist",
                "gui.bar.now-playing.progress", "gui.bar.now-playing.hint",
                "gui.bar.now-playing.playing-marker", "gui.bar.now-playing.paused-marker",
                "gui.main.breadcrumb", "gui.main.songs", "gui.main.songs-lore", "gui.main.songs-hint",
                "gui.main.favorites", "gui.main.favorites-lore", "gui.main.favorites-hint",
                "gui.main.statistics", "gui.main.statistics-lore", "gui.main.statistics-hint",
                "gui.main.settings", "gui.main.settings-lore", "gui.main.settings-hint",
                "gui.songs.breadcrumb", "gui.songs.favorites-breadcrumb", "gui.songs.empty",
                "gui.songs.empty-lore", "gui.songs.favorites-empty", "gui.songs.favorites-empty-lore",
                "gui.songs.error", "gui.songs.error-lore", "gui.songs.loading-lore",
                "gui.songs.row.playing-marker", "gui.songs.row.favorite-marker",
                "gui.songs.row.artist", "gui.songs.row.meta", "gui.songs.row.details",
                "gui.songs.row.no-metadata", "gui.songs.row.play-hint",
                "gui.now-playing.title", "gui.now-playing.volume", "gui.now-playing.speed",
                "gui.now-playing.breadcrumb", "gui.now-playing.idle.song",
                "gui.now-playing.idle.artist", "gui.now-playing.hero",
                "gui.now-playing.hero-artist", "gui.now-playing.hero-state",
                "gui.now-playing.progress", "gui.now-playing.progress-line",
                "gui.now-playing.queue", "gui.now-playing.queue-playlist",
                "gui.now-playing.queue-empty", "gui.now-playing.queue-count",
                "gui.now-playing.queue-current", "gui.now-playing.queue-upcoming",
                "gui.now-playing.queue-entry", "gui.now-playing.queue-entry-current",
                "gui.now-playing.error",
                "gui.now-playing.state.playing", "gui.now-playing.state.paused",
                "gui.now-playing.state.finished", "gui.now-playing.state.stopped",
                "gui.stats.breadcrumb", "gui.stats.loading-lore", "gui.stats.error",
                "gui.stats.listening", "gui.stats.listening-value", "gui.stats.played",
                "gui.stats.played-value", "gui.stats.most-played-song", "gui.stats.song-value",
                "gui.stats.most-played-artist", "gui.stats.artist-value", "gui.stats.recent",
                "gui.stats.recent-lore", "gui.stats.recent-entry", "gui.stats.now-playing",
                "gui.stats.state.playing", "gui.stats.state.paused", "gui.stats.state.stopped",
                "gui.stats.state.finished", "gui.stats.state.artist", "gui.stats.progress-line",
                "gui.stats.remaining", "gui.stats.value.plays", "gui.stats.value.single-play",
                "gui.stats.value.never", "gui.stats.value.unknown-artist", "gui.stats.value.none",
                "gui.stats.time.long", "gui.stats.time.short",
                "gui.settings.breadcrumb", "gui.settings.loading-lore", "gui.settings.error",
                "gui.settings.volume", "gui.settings.volume-lore", "gui.settings.speed",
                "gui.settings.speed-lore", "gui.settings.repeat", "gui.settings.repeat-lore",
                "gui.settings.shuffle", "gui.settings.shuffle-lore", "gui.settings.overlay-enabled",
                "gui.settings.overlay-enabled-lore", "gui.settings.overlay-style",
                "gui.settings.overlay-style-lore", "gui.settings.auto-resume",
                "gui.settings.auto-resume-lore", "gui.settings.auto-play-next",
                "gui.settings.auto-play-next-lore", "gui.settings.disco", "gui.settings.disco-lore",
                "gui.settings.page-size", "gui.settings.page-size-lore", "gui.settings.action-bar",
                "gui.settings.action-bar-lore", "gui.settings.row.name", "gui.settings.row.hint",
                "gui.settings.category.breadcrumb", "gui.settings.category.value",
                "gui.settings.category.open", "gui.settings.category.audio",
                "gui.settings.category.audio-lore", "gui.settings.category.playback",
                "gui.settings.category.playback-lore", "gui.settings.category.appearance",
                "gui.settings.category.appearance-lore", "gui.settings.category.advanced",
                "gui.settings.category.advanced-lore",
                "gui.value.actionbar", "gui.value.bossbar", "gui.value.off", "gui.value.on",
                "gui.value.seconds", "gui.value.percent", "gui.value.speed", "gui.value.enabled",
                "gui.value.disabled", "gui.value.highlight");
        for (String key : keys) {
            assertFalse(messages.get(key).equals(key), "missing messages.yml key: " + key);
        }
    }
}
