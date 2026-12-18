package com.tofemusic.gui;

import com.tofemusic.gui.menu.GuiClick;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.test.FakePlayer;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Session identity and lifecycle (spec 13): one current session per player,
 * replacement disposes the old one exactly once, stale sessions never act,
 * duplicate clicks run once, and quit/shutdown end everything.
 */
class GuiSessionLifecycleTest {

    private final FakePlayer fakePlayer = FakePlayer.of();
    private final Map<UUID, org.bukkit.entity.Player> online = new HashMap<>();
    private final GuiTestSupport.FakeMusicAPI musicAPI = new GuiTestSupport.FakeMusicAPI();
    private final Phase7Fakes.FakeIndividual individual = new Phase7Fakes.FakeIndividual();
    private final Phase7Fakes.CountingScheduler scheduler = new Phase7Fakes.CountingScheduler();
    private final GuiManager manager = new GuiManager(musicAPI, new GuiTestSupport.FakePlaylistAPI(), scheduler,
            GuiTestSupport.MESSAGES, GuiTestSupport.SETTINGS, Logger.getLogger("test"),
            new GuiTestSupport.FakeFavoritesAPI(), new GuiTestSupport.FakeStatsAPI(),
            new GuiTestSupport.FakeSettingsAPI(), Phase7Fakes.services(individual, null, null, null),
            "BLAZE_ROD", online::get);

    GuiSessionLifecycleTest() {
        online.put(fakePlayer.id(), fakePlayer.player());
    }

    private PlayerGui seeded(String viewId) {
        PlayerGui gui = new PlayerGui(fakePlayer.player());
        MenuPage page = GuiTestSupport.pageFor(viewId);
        gui.setView(viewId);
        gui.setPage(page.page());
        gui.stack().push(viewId);
        gui.setCurrentPage(page);
        manager.registerGui(fakePlayer.player(), gui);
        return gui;
    }

    @Test
    void sessionsHaveStableDistinctIdentities() {
        PlayerGui a = new PlayerGui(fakePlayer.player());
        PlayerGui b = new PlayerGui(fakePlayer.player());
        assertTrue(a.sessionId() != b.sessionId());
        assertSame(a, a.holder().session(), "the inventory holder names its session");
        assertEquals(GuiKind.PLAYER, a.kind());
        assertEquals(GuiKind.ADMIN, new PlayerGui(fakePlayer.player(), GuiKind.ADMIN).kind());
    }

    @Test
    void installingASessionDisposesTheOneItReplaces() {
        GuiSessionRegistry registry = new GuiSessionRegistry();
        PlayerGui first = new PlayerGui(fakePlayer.player());
        PlayerGui second = new PlayerGui(fakePlayer.player());

        registry.install(first);
        registry.install(second);

        assertTrue(first.isDisposed());
        assertFalse(registry.isCurrent(first));
        assertTrue(registry.isCurrent(second));
        assertEquals(1, registry.size());
    }

    @Test
    void disposalHappensExactlyOnce() {
        PlayerGui gui = new PlayerGui(fakePlayer.player());
        assertTrue(gui.dispose());
        assertFalse(gui.dispose(), "a second close/quit/shutdown is a no-op");
        assertTrue(gui.isDisposed());
    }

    @Test
    void endingAStaleSessionNeverRemovesItsReplacement() {
        GuiSessionRegistry registry = new GuiSessionRegistry();
        PlayerGui first = new PlayerGui(fakePlayer.player());
        PlayerGui second = new PlayerGui(fakePlayer.player());
        registry.install(first);
        registry.install(second);

        // The old inventory's close event arrives after the new one opened.
        assertFalse(registry.end(first));
        assertTrue(registry.isCurrent(second), "a late close of the replaced inventory keeps the new session");
    }

    @Test
    void disposedSessionsRejectRenderTokens() {
        PlayerGui gui = new PlayerGui(fakePlayer.player());
        long token = gui.renderToken();
        gui.dispose();
        assertFalse(gui.matchesToken(token), "async results for a closed GUI are ignored");
    }

    @Test
    void theCurrentSessionDispatchesTheSlotAction() {
        PlayerGui gui = seeded("main");
        manager.dispatch(fakePlayer.player(), gui, Slots.BAR_REPEAT, GuiClick.LEFT);
        assertEquals(List.of("repeat:ONE"), individual.calls);
    }

    @Test
    void aStaleSessionCannotDispatchActions() {
        PlayerGui stale = seeded("main");
        seeded("main");

        manager.dispatch(fakePlayer.player(), stale, Slots.BAR_REPEAT, GuiClick.LEFT);

        assertTrue(individual.calls.isEmpty(), "the replaced session never acts: " + individual.calls);
    }

    @Test
    void aSessionCannotBeDrivenByAnotherPlayer() {
        PlayerGui gui = seeded("main");
        FakePlayer intruder = FakePlayer.of();
        manager.dispatch(intruder.player(), gui, Slots.BAR_REPEAT, GuiClick.LEFT);
        assertTrue(individual.calls.isEmpty(), "only the owner can act: " + individual.calls);
    }

    @Test
    void aDoubleClickThroughTheManagerRunsOnce() {
        PlayerGui gui = seeded("main");
        manager.dispatch(fakePlayer.player(), gui, Slots.BAR_REPEAT, GuiClick.LEFT);
        manager.dispatch(fakePlayer.player(), gui, Slots.BAR_REPEAT, GuiClick.LEFT);
        assertEquals(List.of("repeat:ONE"), individual.calls, "the second click falls in the cooldown");
    }

    @Test
    void anEmptySlotDoesNothing() {
        PlayerGui gui = seeded("main");
        manager.dispatch(fakePlayer.player(), gui, -1, GuiClick.LEFT);
        manager.dispatch(fakePlayer.player(), gui, 999, GuiClick.LEFT);
        assertTrue(individual.calls.isEmpty());
    }

    @Test
    void rapidDuplicateClicksRunTheActionOnce() {
        PlayerGui gui = new PlayerGui(fakePlayer.player());
        long now = 10_000;
        assertTrue(gui.acceptClick(now, GuiManager.CLICK_COOLDOWN_MS));
        assertFalse(gui.acceptClick(now + 20, GuiManager.CLICK_COOLDOWN_MS), "double-click within the cooldown");
        assertTrue(gui.acceptClick(now + GuiManager.CLICK_COOLDOWN_MS + 1, GuiManager.CLICK_COOLDOWN_MS));
    }

    @Test
    void anActionInFlightBlocksASecondOne() {
        PlayerGui gui = new PlayerGui(fakePlayer.player());
        assertTrue(gui.tryBeginAction());
        assertFalse(gui.tryBeginAction(), "the same action cannot start twice");
        gui.endAction();
        assertTrue(gui.tryBeginAction());
    }

    @Test
    void quitEndsTheSession() {
        PlayerGui gui = seeded("main");
        manager.quit(fakePlayer.player());
        assertTrue(gui.isDisposed());
        assertNull(manager.gui(fakePlayer.id()));
        assertEquals(0, manager.openSessions());
    }

    @Test
    void closingTheInventoryEndsTheSession() {
        PlayerGui gui = seeded("main");
        manager.closed(gui);
        assertTrue(gui.isDisposed());
        assertEquals(0, manager.openSessions());
    }

    @Test
    void shutdownEndsEverySessionAndIsIdempotent() {
        PlayerGui gui = seeded("main");
        manager.shutdown();
        assertTrue(gui.isDisposed());
        assertEquals(0, manager.openSessions());
        manager.shutdown();
        assertEquals(0, manager.openSessions());
    }

    @Test
    void theTickerEndsSessionsOfPlayersWhoLeft() throws Exception {
        PlayerGui gui = seeded("main");
        online.clear();
        manager.tickLiveGui();
        assertTrue(gui.isDisposed(), "a missing player's session is ended by the ticker");
    }

    @Test
    void theTickerSchedulesOneTaskPerOpenSessionOnly() {
        seeded("main");
        individual.playing("bad-apple", PlaybackState.PLAYING, 5, 100, List.of(), 0);
        int before = scheduler.entityTasks.get();
        manager.tickLiveGui();
        // One tick task plus the hop back with the live result: never one per online player.
        assertTrue(scheduler.entityTasks.get() - before <= 2, "tasks: " + (scheduler.entityTasks.get() - before));
        assertEquals(0, scheduler.repeating.get(), "the GUI never creates repeating tasks of its own");
    }
}
