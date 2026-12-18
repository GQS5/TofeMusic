package com.tofemusic.gui;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.model.PlaybackState;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-10: every player GUI playback action re-checks, at click time, the same
 * permission node the matching command requires. A denied click never
 * reaches the Individual service and tells the player which node is missing.
 */
class PlayerGuiPermissionTest {

    /** Every node a default player holds (plugin.yml defaults). */
    private static final Set<String> DEFAULTS = Set.of("tofemusic.use", "tofemusic.gui", "tofemusic.play",
            "tofemusic.stop", "tofemusic.pause", "tofemusic.resume", "tofemusic.list", "tofemusic.info",
            "tofemusic.playlist", "tofemusic.individual", "tofemusic.individual.session",
            "tofemusic.individual.queue", "tofemusic.individual.control", "tofemusic.individual.settings");

    private final GuiTestSupport.FakeMusicAPI musicAPI = new GuiTestSupport.FakeMusicAPI();
    private final Phase7Fakes.FakeIndividual individual = new Phase7Fakes.FakeIndividual();
    private final PlayerGuiController controller = Phase7Fakes.playerController(
            Phase7Fakes.services(individual, null, null, null), musicAPI,
            new GuiTestSupport.FakeFavoritesAPI(), new GuiTestSupport.FakeStatsAPI(),
            new GuiTestSupport.FakeSettingsAPI(), GuiTestSupport.DIRECT);

    private Phase7Fakes.TestPlayer playerWithout(String... denied) {
        Set<String> granted = new HashSet<>(DEFAULTS);
        for (String node : denied) {
            granted.remove(node);
        }
        return new Phase7Fakes.TestPlayer(UUID.randomUUID(), granted);
    }

    private void click(Phase7Fakes.TestPlayer player, String viewId, MenuAction action) {
        PlayerGui gui = new PlayerGui(player.proxy);
        MenuPage page = GuiTestSupport.pageFor(viewId);
        gui.setView(viewId);
        gui.setPage(page.page());
        gui.stack().push(viewId);
        gui.setCurrentPage(page);
        controller.handle(player.proxy, gui, action);
    }

    private void assertDenied(Phase7Fakes.TestPlayer player, String node) {
        assertEquals(List.of(), individual.calls, "a denied click must not reach the service");
        assertTrue(player.messages.stream().anyMatch(message -> message.contains(node)),
                "the player is told the missing node " + node + ": " + player.messages);
    }

    @Test
    void playNeedsThePlayPermission() {
        Phase7Fakes.TestPlayer player = playerWithout("tofemusic.play");
        click(player, "songs", new MenuAction.PlaySong("song-0"));
        assertDenied(player, "tofemusic.play");
    }

    @Test
    void playNeedsTheIndividualSessionPermission() {
        Phase7Fakes.TestPlayer player = playerWithout("tofemusic.individual.session");
        click(player, "songs", new MenuAction.PlaySong("song-0"));
        assertDenied(player, "tofemusic.individual.session");
    }

    @Test
    void queueActionsNeedTheQueuePermission() {
        Phase7Fakes.TestPlayer player = playerWithout("tofemusic.individual.queue");
        individual.playing("song-0", PlaybackState.PLAYING, 1.0, 10.0, List.of("song-1"), 0);

        click(player, "songs", new MenuAction.EnqueueSong("song-1"));
        click(player, "now-playing", new MenuAction.RemoveFromQueue(1, "song-1"));
        click(player, "now-playing", new MenuAction.ClearQueue());

        assertDenied(player, "tofemusic.individual.queue");
    }

    @Test
    void skippingNeedsTheControlPermission() {
        Phase7Fakes.TestPlayer player = playerWithout("tofemusic.individual.control");
        click(player, "now-playing", new MenuAction.NextTrack());
        click(player, "now-playing", new MenuAction.PreviousTrack());
        assertDenied(player, "tofemusic.individual.control");
    }

    @Test
    void stopNeedsTheStopPermission() {
        Phase7Fakes.TestPlayer player = playerWithout("tofemusic.stop");
        click(player, "now-playing", new MenuAction.Stop());
        assertDenied(player, "tofemusic.stop");
    }

    @Test
    void pausingNeedsThePausePermission() {
        Phase7Fakes.TestPlayer player = playerWithout("tofemusic.pause");
        individual.playing("song-0", PlaybackState.PLAYING, 1.0, 10.0, List.of(), 0);
        click(player, "now-playing", new MenuAction.PauseResume());
        assertDenied(player, "tofemusic.pause");
    }

    @Test
    void repeatNeedsTheSettingsPermission() {
        Phase7Fakes.TestPlayer player = playerWithout("tofemusic.individual.settings");
        individual.playing("song-0", PlaybackState.PLAYING, 1.0, 10.0, List.of(), 0);
        click(player, "now-playing", new MenuAction.Repeat());
        assertDenied(player, "tofemusic.individual.settings");
    }

    @Test
    void aDefaultPlayerMayPlay() {
        Phase7Fakes.TestPlayer player = playerWithout();
        click(player, "songs", new MenuAction.PlaySong("song-0"));
        assertEquals(List.of("play:song-0"), individual.calls);
    }

    @Test
    void theAdminNodeImpliesEveryPlaybackNode() {
        Phase7Fakes.TestPlayer player = new Phase7Fakes.TestPlayer(UUID.randomUUID(),
                Set.of("tofemusic.gui", "tofemusic.admin"));
        click(player, "songs", new MenuAction.PlaySong("song-0"));
        assertEquals(List.of("play:song-0"), individual.calls);
    }
}
