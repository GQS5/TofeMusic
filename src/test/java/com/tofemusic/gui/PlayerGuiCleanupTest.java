package com.tofemusic.gui;

import com.tofemusic.gui.menu.BarLayout;
import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.view.StatsData;
import com.tofemusic.test.FakePlayer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Close-path memory hygiene: {@link PlayerGui#reset()} drops every piece of
 * per-player transient state so a closed session releases its references
 * (data snapshots, selections, pending confirmations) instead of pinning them.
 */
class PlayerGuiCleanupTest {

    @Test
    void resetDropsEveryPieceOfTransientState() {
        FakePlayer fake = FakePlayer.of();
        PlayerGui gui = new PlayerGui(fake.player());

        gui.stack().push("main");
        gui.stack().push("playlist");
        gui.setView("playlist-editor");
        gui.setPage(3);
        gui.setSearchQuery("road");
        gui.setFavoritesOnly(true);
        gui.setPlaylistName("Roadtrip");
        gui.setEditorCreateMode(true);
        gui.setPlaylistSelection(List.of("song-0", "song-1"));
        gui.setPlaylistSongs(List.of("song-0"));
        gui.setPendingConfirm(new PlayerGui.PendingConfirm(
                PlayerGui.ConfirmKind.DELETE_PLAYLIST, "Roadtrip", 1, false));
        gui.setStatsData(StatsData.empty());
        gui.setCurrentPage(new MenuPage.Builder("playlist", "main").bar(PlayerGuiCleanupTest.testBar()).build());

        gui.reset();

        assertTrue(gui.stack().isEmpty(), "navigation stack is cleared");
        assertNull(gui.view(), "view id is cleared");
        assertEquals(1, gui.page(), "page resets to one");
        assertNull(gui.inventory(), "inventory reference is released");
        assertNull(gui.currentPage(), "rendered page is released");
        assertNull(gui.searchQuery(), "search query is cleared");
        assertFalse(gui.favoritesOnly(), "favorites filter is cleared");
        assertNull(gui.playlistName(), "playlist context is cleared");
        assertFalse(gui.editorCreateMode(), "editor create mode is cleared");
        assertTrue(gui.playlistSelection().isEmpty(), "selection list is cleared");
        assertTrue(gui.playlistSongs().isEmpty(), "playlist songs copy is cleared");
        assertNull(gui.pendingConfirm(), "pending confirmation is dropped");
        assertNull(gui.statsData(), "cached statistics snapshot is dropped");
    }

    private static BarLayout testBar() {
        return new BarLayout(List.of(
                MenuSlot.of(Slots.BAR_CLOSE, MenuItem.of(Icon.of("close"), "Close"), new MenuAction.Close()),
                MenuSlot.of(Slots.BAR_REPEAT, MenuItem.of(Icon.of("repeat"), "Repeat"), new MenuAction.Repeat()),
                MenuSlot.of(Slots.BAR_PREV, MenuItem.of(Icon.of("prev"), "Prev"), null),
                MenuSlot.of(Slots.BAR_PLAY, MenuItem.of(Icon.of("play"), "Play"), new MenuAction.PlayPause()),
                MenuSlot.of(Slots.BAR_NEXT, MenuItem.of(Icon.of("next"), "Next"), null),
                MenuSlot.of(Slots.BAR_FAVORITE, MenuItem.of(Icon.of("favorite"), "Favorite"), null),
                MenuSlot.of(Slots.BAR_SHUFFLE, MenuItem.of(Icon.of("shuffle"), "Shuffle"), new MenuAction.Shuffle()),
                MenuSlot.of(Slots.BAR_NOW_PLAYING, MenuItem.of(Icon.of("now-playing"), "Now Playing"), new MenuAction.Open("now-playing")),                MenuSlot.of(Slots.BAR_STATUS, MenuItem.of(Icon.of("status"), "Status"), null)));
    }
}
