package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.stats.PlayerStats;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure render tests for {@link StatsView}: all rows render, empty/error/loading
 * states, live progress/countdown rows, current state, playlist count, and the
 * standard nav band (Back=27, Close=31, parent=main).
 */
class StatsViewTest {

    private final StatsView view = new StatsView();
    private final Messages messages = Messages.defaults();

    private static ViewRequest request(StatsData stats) {
        return new ViewRequest("stats", 1, null, 0L, 0xFFAA00FF, 24, Set.of(),
                SongsData.empty(), PlaylistData.empty(), null, stats, SettingsData.empty());
    }

    private static PlayerStats stats() {
        return new PlayerStats(3_600_000L, 12, "bad-apple", 5, "Zun",
                List.of("bad-apple", "summer-breeze"), Map.of("bad-apple", 1000L),
                PlayerStats.CurrentPlayback.none());
    }

    @Test
    void allRowsRenderInContentGrid() {
        StatsData data = StatsData.of(stats(), "bad-apple", "Zun", PlaybackState.PLAYING,
                0, 60, 120, 3);
        MenuPage page = view.render(messages, request(data));

        List<MenuSlot> slots = page.slots();
        assertTrue(slots.get(Slots.cardSlot(0)).item().name().contains("Listening time"));
        assertTrue(slots.get(Slots.cardSlot(1)).item().name().contains("Songs played"));
        assertTrue(slots.get(Slots.cardSlot(2)).item().name().contains("Most played song"));
        assertTrue(slots.get(Slots.cardSlot(3)).item().name().contains("Most played artist"));
        assertTrue(slots.get(Slots.cardSlot(4)).item().name().contains("Recent plays"));
        assertTrue(slots.get(Slots.cardSlot(5)).item().name().contains("Current state"));
        assertTrue(slots.get(Slots.cardSlot(6)).item().name().contains("Playlists"));
        assertTrue(slots.get(Slots.cardSlot(7)).item().name().contains("Now playing"));
        assertTrue(slots.get(Slots.cardSlot(8)).item().name().contains("Time remaining"));
    }

    @Test
    void valuesRenderFromTheSnapshot() {
        StatsData data = StatsData.of(stats(), "bad-apple", "Zun", PlaybackState.PLAYING,
                0, 60, 120, 3);
        MenuPage page = view.render(messages, request(data));

        MenuSlot listening = page.slots().get(Slots.cardSlot(0));
        assertTrue(listening.item().lore().get(0).contains("1h 0m"),
                "listening time formats long duration as Xh Ym");

        MenuSlot played = page.slots().get(Slots.cardSlot(1));
        assertTrue(played.item().lore().get(0).contains("12"), "songs played count");

        MenuSlot song = page.slots().get(Slots.cardSlot(2));
        assertTrue(song.item().lore().get(0).contains("bad-apple"));
        assertTrue(song.item().lore().get(1).contains("5 plays"));

        MenuSlot artist = page.slots().get(Slots.cardSlot(3));
        assertTrue(artist.item().lore().get(0).contains("Zun"));

        MenuSlot recent = page.slots().get(Slots.cardSlot(4));
        assertTrue(recent.item().lore().stream().anyMatch(l -> l.contains("bad-apple")));

        MenuSlot playlists = page.slots().get(Slots.cardSlot(6));
        assertTrue(playlists.item().lore().get(0).contains("3"), "playlist count");
    }

    @Test
    void emptyStateShowsNeverPlayedAndUnknownArtist() {
        MenuPage page = view.render(messages, request(StatsData.empty()));

        assertTrue(page.slots().get(Slots.cardSlot(2)).item().lore().get(0).contains("Never played"));
        assertTrue(page.slots().get(Slots.cardSlot(3)).item().lore().get(0).contains("Unknown"));
        assertTrue(page.slots().get(Slots.cardSlot(5)).item().lore().get(0).contains("Not playing"),
                "stopped state when nothing plays");
    }

    @Test
    void currentStateReflectsLivePlayback() {
        StatsData playing = StatsData.of(stats(), "bad-apple", "Zun", PlaybackState.PLAYING, 0, 0, 120, 0);
        MenuPage playingPage = view.render(messages, request(playing));
        assertTrue(playingPage.slots().get(Slots.cardSlot(5)).item().lore().get(0).contains("bad-apple"),
                "playing state names the current song");

        StatsData paused = StatsData.of(stats(), "bad-apple", "Zun", PlaybackState.PAUSED, 0, 0, 120, 0);
        MenuPage pausedPage = view.render(messages, request(paused));
        assertTrue(pausedPage.slots().get(Slots.cardSlot(5)).item().lore().get(0).contains("Paused"));

        StatsData finished = StatsData.of(stats(), "bad-apple", "Zun", PlaybackState.FINISHED, 0, 120, 120, 0);
        MenuPage finishedPage = view.render(messages, request(finished));
        assertTrue(finishedPage.slots().get(Slots.cardSlot(5)).item().lore().get(0).contains("Finished"));
    }

    @Test
    void liveProgressBarAndCountdownRender() {
        StatsData data = StatsData.of(stats(), "bad-apple", "Zun", PlaybackState.PLAYING,
                0, 30, 120, 0);
        MenuPage page = view.render(messages, request(data));

        List<String> progressLore = page.slots().get(Slots.cardSlot(7)).item().lore();
        assertTrue(progressLore.get(0).contains("\u2588"), "progress bar has filled segments");
        assertTrue(progressLore.get(0).contains("\u2591"), "progress bar has empty segments");
        assertTrue(progressLore.get(1).contains("0:30"), "progress shows position");
        assertTrue(progressLore.get(1).contains("2:00"), "progress shows duration");

        String countdown = page.slots().get(Slots.cardSlot(8)).item().lore().get(0);
        assertTrue(countdown.contains("1:30"), "countdown shows remaining time");
    }

    @Test
    void idleStateHasEmptyBarAndNoCountdown() {
        MenuPage page = view.render(messages, request(StatsData.empty()));
        assertTrue(page.slots().get(Slots.cardSlot(7)).item().lore().get(0).contains("\u2591"), "empty bar when idle");
        assertTrue(page.slots().get(Slots.cardSlot(8)).item().lore().get(0).contains("\u2014"), "no countdown when idle");
    }

    @Test
    void progressBarRoundsToTenSegments() {
        assertEquals("&a\u2588\u2588\u2588\u2588\u2588\u2591\u2591\u2591\u2591\u2591&7",
                StatsView.progressBar(0.45));
        assertEquals("&a\u2591\u2591\u2591\u2591\u2591\u2591\u2591\u2591\u2591\u2591&7",
                StatsView.progressBar(0.0));
        assertEquals("&a\u2588\u2588\u2588\u2588\u2588\u2588\u2588\u2588\u2588\u2588&7",
                StatsView.progressBar(1.5));
    }

    @Test
    void formatTimeUsesLongAndShortForms() {
        assertEquals("1h 0m", StatsView.formatTime(3_600_000L, messages));
        assertEquals("2m 5s", StatsView.formatTime(125_000L, messages));
        assertEquals("0m 0s", StatsView.formatTime(0, messages));
    }

    @Test
    void navBandIsBackAndHeader() {
        MenuPage page = view.render(messages, request(StatsData.empty()));
        assertEquals("main", page.parentId());
        assertTrue(page.hasBack());

        MenuSlot back = page.slots().get(Slots.BACK);
        assertNotNull(back.action());
        assertInstanceOf(MenuAction.Back.class, back.action());

        MenuSlot header = page.slots().get(Slots.HEADER);
        assertNotNull(header.item());
        assertTrue(header.item().name().contains("Statistics"));
        assertNull(header.action());

        assertNull(page.actionAt(Slots.PRIMARY),
                "statistics is display-only, so the header primary stays empty");
        assertInstanceOf(MenuAction.Close.class, page.actionAt(Slots.BAR_CLOSE),
                "Close lives in the player bar, not the header");
    }

    @Test
    void loadingAndErrorStatesRender() {
        MenuPage loading = view.render(messages, request(StatsData.loadingState()));
        assertEquals(PageState.LOADING, loading.state());

        MenuPage error = view.render(messages, request(StatsData.error("boom")));
        assertEquals(PageState.ERROR, error.state());
        MenuSlot primary = error.slots().get(Slots.PRIMARY);
        assertInstanceOf(MenuAction.Refresh.class, primary.action(), "error page offers retry");
    }
}
