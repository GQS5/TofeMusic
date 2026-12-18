package com.tofemusic.gui;

import com.tofemusic.gui.menu.BarLayout;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportBar;
import com.tofemusic.gui.menu.TransportContext;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.test.FakePlayer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Live transport refresh: the controller rebuilds the bar state from the
 * Individual service (status, repeat, progress) and never touches the open screen, its page or its
 * render token. The bar itself is a pure function of that context, so the
 * exact slot contents are asserted through {@link TransportBar}.
 */
class LiveTransportRefreshTest {

    private final FakePlayer fakePlayer = FakePlayer.of();
    private final GuiTestSupport.FakeMusicAPI musicAPI = new GuiTestSupport.FakeMusicAPI();
    private final GuiTestSupport.FakeFavoritesAPI favoritesAPI = new GuiTestSupport.FakeFavoritesAPI();
    private final GuiTestSupport.FakeStatsAPI statsAPI = new GuiTestSupport.FakeStatsAPI();
    private final GuiTestSupport.FakeSettingsAPI settingsAPI = new GuiTestSupport.FakeSettingsAPI();
    private final PlayerGui gui = new PlayerGui(fakePlayer.player());
    private final Phase7Fakes.FakeIndividual individual = new Phase7Fakes.FakeIndividual();
    private final PlayerGuiController controller = Phase7Fakes.playerController(
            Phase7Fakes.services(individual, null, null, null), musicAPI, favoritesAPI, statsAPI, settingsAPI,
            GuiTestSupport.DIRECT);

    private MenuPage seed(String viewId) {
        MenuPage page = GuiTestSupport.pageFor(viewId);
        gui.setView(viewId);
        gui.setPage(page.page());
        gui.stack().push(viewId);
        gui.setCurrentPage(page);
        return page;
    }

    @Test
    void aPlayingSessionFillsTheTransport() {
        seed("main");
        individual.playing("bad-apple", PlaybackState.PLAYING, 5, 100, List.of(), 0);

        controller.refreshBar(fakePlayer.player(), gui);

        TransportContext ctx = gui.transport();
        assertEquals(PlaybackState.PLAYING, ctx.state());
        assertEquals("bad-apple", ctx.currentSongId());
        assertEquals("Zun", ctx.currentArtist());
        assertEquals(5.0, ctx.positionSeconds());
        assertEquals(100.0, ctx.lengthSeconds());
        assertFalse(ctx.playlistActive(), "Phase 7: track controls follow history/queue, not a playlist flag");
        assertTrue(ctx.controllable(), "Individual playback is player-controlled");
        assertTrue(ctx.hasActiveSession());
    }

    @Test
    void aPausedSessionStaysOnScreen() {
        seed("main");
        individual.playing("bad-apple", PlaybackState.PAUSED, 5, 100, List.of(), 0);

        controller.refreshBar(fakePlayer.player(), gui);

        assertEquals(PlaybackState.PAUSED, gui.transport().state());
        assertTrue(gui.transport().isPaused());
    }

    @Test
    void aStoppedSessionClearsTheTransport() {
        seed("main");
        individual.playing("bad-apple", PlaybackState.PLAYING, 5, 100, List.of(), 0);
        controller.refreshBar(fakePlayer.player(), gui);
        assertEquals("bad-apple", gui.transport().currentSongId());

        individual.status = null;
        individual.progress = null;
        controller.refreshBar(fakePlayer.player(), gui);

        assertEquals(PlaybackState.STOPPED, gui.transport().state());
        assertNull(gui.transport().currentSongId());
    }

    @Test
    void historyAndQueueEnableTrackControls() {
        seed("main");
        individual.playing("bad-apple", PlaybackState.PLAYING, 5, 100, List.of("next-song"), 1);

        controller.refreshBar(fakePlayer.player(), gui);

        assertTrue(gui.transport().canPrevious());
        assertTrue(gui.transport().canNext());
        BarLayout bar = TransportBar.build(GuiTestSupport.MESSAGES, gui.transport());
        assertInstanceOf(MenuAction.PreviousTrack.class, action(bar, Slots.BAR_PREV));
        assertInstanceOf(MenuAction.NextTrack.class, action(bar, Slots.BAR_NEXT));
    }

    @Test
    void repeatIsOnOffAndTreatsTheLegacyAllModeAsOn() {
        seed("main");
        individual.repeat = RepeatMode.ALL;
        controller.refreshBar(fakePlayer.player(), gui);
        assertTrue(gui.transport().repeatOn());

        individual.repeat = RepeatMode.NONE;
        controller.refreshBar(fakePlayer.player(), gui);
        assertFalse(gui.transport().repeatOn());

        individual.repeat = RepeatMode.ONE;
        controller.refreshBar(fakePlayer.player(), gui);
        assertTrue(gui.transport().repeatOn());
    }

    @Test
    void refreshPreservesTheViewPageFiltersAndToken() {
        seed("songs");
        gui.setFavoritesOnly(true);
        gui.setPage(2);
        long token = gui.renderToken();

        individual.playing("bad-apple", PlaybackState.PLAYING, 5, 100, List.of(), 0);
        controller.refreshBar(fakePlayer.player(), gui);
        individual.playing("bad-apple", PlaybackState.PAUSED, 5, 100, List.of(), 0);
        controller.refreshBar(fakePlayer.player(), gui);
        individual.status = null;
        individual.progress = null;
        controller.refreshBar(fakePlayer.player(), gui);

        assertEquals("songs", gui.view(), "the open screen never changes");
        assertEquals(2, gui.page(), "scroll position is preserved");
        assertTrue(gui.favoritesOnly(), "the favorites filter is preserved");
        assertEquals(token, gui.renderToken(), "live refreshes never invalidate the render token");
    }

    @Test
    void refreshNeverReopensTheInventory() {
        java.util.UUID id = fakePlayer.id();
        PlayerGui strictGui = new PlayerGui(GuiTestSupport.strictPlayer(id));
        MenuPage page = GuiTestSupport.pageFor("main");
        strictGui.setView("main");
        strictGui.setPage(page.page());
        strictGui.stack().push("main");
        strictGui.setCurrentPage(page);

        individual.playing("bad-apple", PlaybackState.PLAYING, 5, 100, List.of(), 0);
        controller.refreshBar(GuiTestSupport.strictPlayer(id), strictGui);

        assertEquals(PlaybackState.PLAYING, strictGui.transport().state());
        assertEquals("main", strictGui.view());
    }

    @Test
    void everyScreenKeepsTheSameFourBarSlots() {
        for (String viewId : List.of("main", "songs", "settings", "settings-category", "stats", "now-playing")) {
            seed(viewId);
            controller.refreshBar(fakePlayer.player(), gui);
            BarLayout bar = TransportBar.build(GuiTestSupport.MESSAGES, gui.transport());
            assertEquals(List.of(Slots.BAR_REPEAT, Slots.BAR_PREV, Slots.BAR_NOW_PLAYING, Slots.BAR_NEXT),
                    bar.slots().stream().map(slot -> slot.slot()).toList(), viewId);
            assertInstanceOf(MenuAction.Repeat.class, action(bar, Slots.BAR_REPEAT), viewId);
            assertInstanceOf(MenuAction.Open.class, action(bar, Slots.BAR_NOW_PLAYING), viewId);
        }
    }

    private static MenuAction action(BarLayout bar, int slot) {
        return bar.slots().stream()
                .filter(entry -> entry.slot() == slot)
                .map(entry -> entry.action())
                .findFirst()
                .orElseThrow();
    }
}
