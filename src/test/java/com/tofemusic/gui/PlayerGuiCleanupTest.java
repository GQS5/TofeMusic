package com.tofemusic.gui;

import com.tofemusic.gui.menu.BarLayout;
import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportContext;
import com.tofemusic.gui.view.SettingsCategory;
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
 * (data snapshots, mode flags) instead of pinning them.
 */
class PlayerGuiCleanupTest {

    @Test
    void resetDropsEveryPieceOfTransientState() {
        FakePlayer fake = FakePlayer.of();
        PlayerGui gui = new PlayerGui(fake.player());

        gui.stack().push("main");
        gui.stack().push("settings");
        gui.setView("settings");
        gui.setPage(3);
        gui.setFavoritesOnly(true);
        gui.setSettingsCategory(SettingsCategory.APPEARANCE);
        gui.setStatsData(StatsData.empty());
        gui.setTransport(new TransportContext(com.tofemusic.model.PlaybackState.PLAYING, "song", "artist",
                1, 2, true, false));
        gui.setCurrentPage(new MenuPage.Builder("settings", "main").bar(testBar()).build());

        gui.reset();

        assertTrue(gui.stack().isEmpty(), "navigation stack is cleared");
        assertNull(gui.view(), "view id is cleared");
        assertEquals(1, gui.page(), "page resets to one");
        assertNull(gui.inventory(), "inventory reference is released");
        assertNull(gui.renderedInventory(), "rendered inventory reference is released");
        assertNull(gui.currentPage(), "rendered page is released");
        assertFalse(gui.favoritesOnly(), "favorites filter is cleared");
        assertNull(gui.settingsCategory(), "settings category is cleared");
        assertNull(gui.statsData(), "cached statistics snapshot is dropped");
        assertEquals(TransportContext.idle(), gui.transport(), "transport snapshot is reset");
    }

    private static BarLayout testBar() {
        return new BarLayout(List.of(
                MenuSlot.of(Slots.BAR_REPEAT, MenuItem.of(Icon.of("repeat"), "Repeat"),
                        new MenuAction.Repeat()),
                MenuSlot.of(Slots.BAR_PREV, MenuItem.of(Icon.of("prev"), "Prev"), null),
                MenuSlot.of(Slots.BAR_NOW_PLAYING, MenuItem.of(Icon.of("now-playing"), "Now Playing"),
                        new MenuAction.Open("now-playing")),
                MenuSlot.of(Slots.BAR_NEXT, MenuItem.of(Icon.of("next"), "Next"), null)));
    }
}
