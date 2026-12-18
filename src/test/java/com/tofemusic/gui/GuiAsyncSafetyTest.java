package com.tofemusic.gui;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.view.NowPlayingData;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.modules.group.GroupStatus;
import com.tofemusic.modules.group.PlayerMusicSourceState;
import com.tofemusic.modules.individual.IndividualProgress;
import com.tofemusic.modules.individual.IndividualResult;
import com.tofemusic.test.FakePlayer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Async safety (spec 13): results arrive through the entity scheduler, are
 * applied only to the session that asked, never block, and a pending action
 * cannot be started twice. Also covers the Now Playing controls and the
 * Group-mode (managed) player view.
 */
class GuiAsyncSafetyTest {

    private final FakePlayer fakePlayer = FakePlayer.of();
    private final GuiTestSupport.FakeMusicAPI musicAPI = new GuiTestSupport.FakeMusicAPI();
    private final Phase7Fakes.FakeIndividual individual = new Phase7Fakes.FakeIndividual();
    private final Phase7Fakes.CountingScheduler scheduler = new Phase7Fakes.CountingScheduler();
    private final PlayerGui gui = new PlayerGui(fakePlayer.player());

    private PlayerGuiController controller(Phase7Fakes.FakeIndividual service) {
        return Phase7Fakes.playerController(Phase7Fakes.services(service, null, null, null), musicAPI,
                new GuiTestSupport.FakeFavoritesAPI(), new GuiTestSupport.FakeStatsAPI(),
                new GuiTestSupport.FakeSettingsAPI(), scheduler);
    }

    private void seed(String viewId) {
        MenuPage page = GuiTestSupport.pageFor(viewId);
        gui.setView(viewId);
        gui.setPage(page.page());
        gui.stack().push(viewId);
        gui.setCurrentPage(page);
    }

    @Test
    void aSecondPlayWhileTheFirstIsPendingIsIgnored() {
        CompletableFuture<IndividualResult> pending = new CompletableFuture<>();
        individual.pendingPlay = pending;
        PlayerGuiController controller = controller(individual);
        seed("songs");

        controller.handle(fakePlayer.player(), gui, new MenuAction.PlaySong("a"));
        controller.handle(fakePlayer.player(), gui, new MenuAction.PlaySong("b"));

        assertEquals(List.of("play:a"), individual.calls, "no duplicate action while one is in flight");
        assertTrue(gui.actionInFlight());

        pending.complete(new IndividualResult.Playing("a"));
        assertFalse(gui.actionInFlight(), "the latch is released on the entity thread");
    }

    @Test
    void aResultArrivingAfterCloseChangesNothing() {
        CompletableFuture<IndividualResult> pending = new CompletableFuture<>();
        individual.pendingPlay = pending;
        PlayerGuiController controller = controller(individual);
        seed("songs");
        controller.handle(fakePlayer.player(), gui, new MenuAction.PlaySong("a"));
        MenuPage before = gui.currentPage();

        gui.dispose();
        pending.complete(new IndividualResult.Playing("a"));

        assertTrue(gui.isDisposed());
        assertNull(gui.currentPage(), "a disposed session is never re-rendered");
        assertNull(gui.view());
        assertTrue(before != null);
    }

    @Test
    void aResultWhoseEntityIsRetiredStillReleasesTheLatch() {
        scheduler.retireEverything = true;
        PlayerGuiController controller = controller(individual);
        seed("songs");

        controller.handle(fakePlayer.player(), gui, new MenuAction.PlaySong("a"));

        assertFalse(gui.actionInFlight(), "a player who left mid-action never leaves a stuck latch");
        assertFalse(scheduler.retired.isEmpty());
    }

    @Test
    void anOlderLiveReadNeverOverwritesANewerOne() {
        CompletableFuture<Optional<IndividualProgress>> slow = new CompletableFuture<>();
        individual.playing("old-song", PlaybackState.PLAYING, 5, 100, List.of(), 0);
        individual.pendingProgress = slow;
        PlayerGuiController controller = controller(individual);
        seed("main");

        controller.refreshLive(fakePlayer.player(), gui);           // slow read, sequence 1
        individual.pendingProgress = null;
        individual.playing("new-song", PlaybackState.PLAYING, 6, 100, List.of(), 0);
        controller.refreshLive(fakePlayer.player(), gui);           // fast read, sequence 2
        assertEquals("new-song", gui.transport().currentSongId());

        slow.complete(Optional.of(new IndividualProgress("old-song", "Zun", PlaybackState.PLAYING, 5, 100)));
        assertEquals("new-song", gui.transport().currentSongId(), "the stale read is dropped");
    }

    @Test
    void aLiveReadForAClosedSessionIsDropped() {
        CompletableFuture<Optional<IndividualProgress>> slow = new CompletableFuture<>();
        individual.playing("song", PlaybackState.PLAYING, 5, 100, List.of(), 0);
        individual.pendingProgress = slow;
        PlayerGuiController controller = controller(individual);
        seed("now-playing");
        controller.refreshLive(fakePlayer.player(), gui);

        gui.dispose();
        slow.complete(Optional.of(new IndividualProgress("song", "Zun", PlaybackState.PLAYING, 5, 100)));

        assertNull(gui.currentPage());
    }

    @Test
    void nowPlayingControlsGoThroughTheIndividualService() {
        individual.playing("song", PlaybackState.PLAYING, 5, 100, List.of("q1", "q2"), 0);
        PlayerGuiController controller = controller(individual);
        seed("now-playing");

        controller.handle(fakePlayer.player(), gui, new MenuAction.PauseResume());
        gui.endAction();
        controller.handle(fakePlayer.player(), gui, new MenuAction.RemoveFromQueue(1, "q1"));
        controller.handle(fakePlayer.player(), gui, new MenuAction.ClearQueue());
        controller.handle(fakePlayer.player(), gui, new MenuAction.Stop());

        assertEquals(List.of("pause", "remove:1", "clear", "stop"), individual.calls);
    }

    @Test
    void pauseResumeFollowsTheCurrentState() {
        individual.playing("song", PlaybackState.PAUSED, 5, 100, List.of(), 0);
        PlayerGuiController controller = controller(individual);
        seed("now-playing");
        controller.handle(fakePlayer.player(), gui, new MenuAction.PauseResume());
        assertEquals(List.of("resume"), individual.calls);
    }

    @Test
    void removingAQueueEntryThatMovedIsRefused() {
        individual.playing("song", PlaybackState.PLAYING, 5, 100, List.of("q2"), 0);
        PlayerGuiController controller = controller(individual);
        seed("now-playing");

        controller.handle(fakePlayer.player(), gui, new MenuAction.RemoveFromQueue(1, "q1"));

        assertTrue(individual.calls.isEmpty(), "position 1 now holds another song");
        assertTrue(fakePlayer.sentMessages().get(0).contains("queue changed"), fakePlayer.sentMessages().toString());
    }

    @Test
    void nowPlayingShowsTheQueueWithRemovalActions() {
        individual.playing("song", PlaybackState.PLAYING, 5, 100, List.of("q1", "q2"), 0);
        PlayerGuiController controller = controller(individual);
        seed("now-playing");

        controller.refreshLive(fakePlayer.player(), gui);

        MenuPage page = gui.currentPage();
        assertEquals(new MenuAction.RemoveFromQueue(1, "q1"), page.actionAt(Slots.cardSlot(9)));
        assertEquals(new MenuAction.RemoveFromQueue(2, "q2"), page.actionAt(Slots.cardSlot(10)));
    }

    @Test
    void groupModeShowsAManagedReadOnlyPlayerView() {
        Phase7Fakes.FakeGroup group = new Phase7Fakes.FakeGroup();
        Phase7Fakes.FakeDefaults defaults = new Phase7Fakes.FakeDefaults();
        group.add("arena", fakePlayer.worldId());
        defaults.sources.put(fakePlayer.id(), new PlayerMusicSourceState(fakePlayer.id(),
                PlayerMusicSourceState.Kind.REGION, "arena", null, "track", 1L, false));
        PlayerGuiController controller = Phase7Fakes.playerController(
                Phase7Fakes.services(null, group, defaults, null), musicAPI,
                new GuiTestSupport.FakeFavoritesAPI(), new GuiTestSupport.FakeStatsAPI(),
                new GuiTestSupport.FakeSettingsAPI(), scheduler);
        seed("now-playing");

        controller.refreshLive(fakePlayer.player(), gui);

        NowPlayingData data = gui.nowPlayingData();
        assertEquals(NowPlayingData.Source.REGION, data.source());
        assertEquals("arena", data.sourceName());
        assertFalse(data.controllable(), "players never get Group controls");
        assertFalse(gui.transport().controllable());
        for (int slot = 0; slot < 54; slot++) {
            MenuAction action = gui.currentPage().actionAt(slot);
            assertFalse(action instanceof MenuAction.PauseResume || action instanceof MenuAction.Stop
                    || action instanceof MenuAction.NextTrack || action instanceof MenuAction.PreviousTrack
                    || action instanceof MenuAction.Repeat || action instanceof MenuAction.ClearQueue
                    || action instanceof MenuAction.AdminRegionOp, "slot " + slot + ": " + action);
        }
        assertTrue(group.calls.isEmpty(), "reading the view never mutates the region");
    }

    @Test
    void groupModeSongClicksExplainInsteadOfPlaying() {
        PlayerGuiController controller = Phase7Fakes.playerController(
                Phase7Fakes.services(null, new Phase7Fakes.FakeGroup(), new Phase7Fakes.FakeDefaults(), null),
                musicAPI, new GuiTestSupport.FakeFavoritesAPI(), new GuiTestSupport.FakeStatsAPI(),
                new GuiTestSupport.FakeSettingsAPI(), scheduler);
        seed("songs");

        controller.handle(fakePlayer.player(), gui, new MenuAction.PlaySong("a"));

        assertNull(musicAPI.playedSong, "never falls back to the MusicAPI play path");
        assertTrue(fakePlayer.sentMessages().get(0).contains("managed by the server"),
                fakePlayer.sentMessages().toString());
    }

    @Test
    void repeatTogglesThroughTheServiceAndReportsTheNewMode() {
        PlayerGuiController controller = controller(individual);
        seed("main");
        controller.handle(fakePlayer.player(), gui, new MenuAction.Repeat());
        assertSame(RepeatMode.ONE, individual.repeat);
        assertFalse(fakePlayer.sentMessages().isEmpty());
    }

    @Test
    void managedStatusUsesTheRegionSession() {
        Phase7Fakes.FakeGroup group = new Phase7Fakes.FakeGroup();
        var region = group.add("hall", fakePlayer.worldId());
        group.statuses.put("hall", GroupStatus.idle(region));
        PlayerGuiController controller = Phase7Fakes.playerController(
                Phase7Fakes.services(null, group, new Phase7Fakes.FakeDefaults(), null), musicAPI,
                new GuiTestSupport.FakeFavoritesAPI(), new GuiTestSupport.FakeStatsAPI(),
                new GuiTestSupport.FakeSettingsAPI(), scheduler);
        seed("main");

        controller.refreshLive(fakePlayer.player(), gui);

        assertEquals(PlaybackState.STOPPED, gui.transport().state(), "not a participant: nothing playing");
        assertFalse(gui.transport().controllable());
    }
}
