package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.stats.PlayerStats;
import com.tofemusic.test.TestText;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatsViewTest {

    private final Messages messages = Messages.defaults();
    private final StatsView view = new StatsView();

    private MenuPage render(StatsData data) {
        return view.render(messages, new ViewRequest("stats", 1, 36, Set.of(), data));
    }

    private static PlayerStats stats() {
        return new PlayerStats(3_600_000, 12, "bad-apple", 4, "Zun",
                List.of("a", "b"), Map.of(), PlayerStats.CurrentPlayback.none());
    }

    @Test
    void contentShowsAccumulatedAndLiveCards() {
        MenuPage page = render(StatsData.of(stats(), "bad-apple", "Zun", PlaybackState.PLAYING, 42, 100));
        assertEquals(PageState.CONTENT, page.state());
        assertEquals("stats", page.id());
        assertEquals("main", page.parentId());
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));

        long cards = page.slots().stream()
                .filter(slot -> slot.slot() >= Slots.CONTENT_FIRST && slot.slot() <= Slots.CONTENT_LAST)
                .filter(slot -> slot.action() == null)
                .filter(slot -> !slot.item().name().isBlank())
                .count();
        assertEquals(6, cards, "six read-only summary cards");

        String all = TestText.plain(String.join(" ", page.slots().stream()
                .map(slot -> slot.item().name() + " " + String.join(" ", slot.item().lore()))
                .toList()));
        assertTrue(all.contains("1h 0m"), "listening time: " + all);
        assertTrue(all.contains("12"), "songs played: " + all);
        assertTrue(all.contains("bad-apple"), "most played song: " + all);
        assertTrue(all.contains("Zun"), "most played artist: " + all);
        assertTrue(all.contains("0:42"), "live position: " + all);
        assertTrue(all.contains("1:40"), "live length: " + all);
        assertTrue(all.contains("0:58"), "remaining time: " + all);
    }

    @Test
    void emptyHistoryFallsBackToFriendlyValues() {
        MenuPage page = render(StatsData.empty());
        String all = TestText.plain(String.join(" ", page.slots().stream()
                .map(slot -> slot.item().name() + " " + String.join(" ", slot.item().lore()))
                .toList()));
        assertTrue(all.contains("Never played"), all);
        assertTrue(all.contains("Unknown artist"), all);
        assertTrue(all.contains("Nothing playing"), all);
    }

    @Test
    void loadingAndErrorStates() {
        assertEquals(PageState.LOADING, render(StatsData.loadingState()).state());
        MenuPage error = render(StatsData.error("boom"));
        assertEquals(PageState.ERROR, error.state());
        assertInstanceOf(MenuAction.Refresh.class, error.actionAt(Slots.PRIMARY));
    }

    @Test
    void progressBarIsAFixedTenBlockMiniMessageLine() {
        String half = StatsView.progressBar(0.5);
        String plain = half.replaceAll("<[^<>]*>", "");
        assertEquals(10, plain.length());
        assertTrue(plain.startsWith("\u2588\u2588\u2588\u2588\u2588"), plain);
        assertTrue(plain.endsWith("\u2591\u2591\u2591\u2591\u2591"), plain);
        assertFalse(half.contains("&"), "no legacy codes in the bar");
        assertEquals(10, StatsView.progressBar(5.0).replaceAll("<[^<>]*>", "").length(),
                "progress is clamped");
    }

    @Test
    void progressBarHasNoFilledSegmentsAtZero() {
        String plain = StatsView.progressBar(0).replaceAll("<[^<>]*>", "");
        assertEquals("\u2591".repeat(10), plain);
    }

    @Test
    void formatTimeSwitchesBetweenHoursAndSeconds() {
        assertEquals("1h 0m", StatsView.formatTime(3_600_000, messages));
        assertEquals("2m 5s", StatsView.formatTime(125_000, messages));
    }

    @Test
    void renderedTextHasNoLegacyCodes() {
        MenuPage page = render(StatsData.of(stats(), "bad-apple", "Zun", PlaybackState.PLAYING, 42, 100));
        for (MenuSlot slot : page.slots()) {
            assertFalse(slot.item().name().contains("&"), slot.item().name());
            for (String line : slot.item().lore()) {
                assertFalse(line.contains("&"), line);
                if (line.contains("<")) {
                    assertTrue(line.matches("(<[^<>]*>|[^<>])*"),
                            "only well-formed MiniMessage tags are allowed inline: " + line);
                }
            }
        }
    }
}
