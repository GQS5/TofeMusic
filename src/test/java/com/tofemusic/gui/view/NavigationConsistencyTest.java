package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.stats.PlayerStats;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cross-view navigation and slot-layout consistency: every menu, no matter its
 * data, must follow the same navigation rules - Back at slot 0 only when the
 * view has a parent, the breadcrumb in the header slot, the primary action in
 * the header band, and all 54 slots always populated. This locks the shared
 * "one navigation language" contract across every view.
 */
class NavigationConsistencyTest {

    private final Messages messages = Messages.defaults();

    @Test
    void everyChildViewHasBackAndHeaderBreadcrumb() {
        for (MenuPage page : allContentPages()) {
            String viewId = page.id();
            if (page.hasBack()) {
                assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK),
                        viewId + " has a parent, so Back is a navigation action");
            } else {
                assertNull(page.actionAt(Slots.BACK),
                        viewId + " is a root view and must not offer a Back action");
            }
            MenuSlot header = page.slots().get(Slots.TITLE);
            assertNotNull(header.item(), viewId + " header slot must be populated");
            assertEquals(page.breadcrumb(), header.item().name(),
                    viewId + " header title matches the page breadcrumb");
            assertNull(header.action(), viewId + " header is display-only");
            assertEquals(page.hasBack(), page.parentId() != null, viewId + " hasBack mirrors parentId");
        }
    }

    @Test
    void everyPageFillsAll54SlotsWithItems() {
        for (MenuPage page : allContentPages()) {
            List<MenuSlot> slots = page.slots();
            assertEquals(Slots.SIZE, slots.size(), page.id() + " must have one entry per slot");
            for (int i = 0; i < Slots.SIZE; i++) {
                assertNotNull(slots.get(i).item(), page.id() + " slot " + i + " must have an item");
            }
        }
    }

    @Test
    void playerBarLayoutIsIdenticalOnEveryScreen() {
        for (MenuPage page : allContentPages()) {
            String viewId = page.id();
            assertEquals("repeat", page.slots().get(Slots.BAR_REPEAT).item().icon().key(), viewId);
            assertEquals("prev", page.slots().get(Slots.BAR_PREV).item().icon().key(), viewId);
            assertEquals("now-playing", page.slots().get(Slots.BAR_NOW_PLAYING).item().icon().key(), viewId);
            assertEquals("next", page.slots().get(Slots.BAR_NEXT).item().icon().key(), viewId);

            assertInstanceOf(MenuAction.Repeat.class, page.actionAt(Slots.BAR_REPEAT), viewId);
            assertInstanceOf(MenuAction.Open.class, page.actionAt(Slots.BAR_NOW_PLAYING), viewId);
            for (int slot : new int[]{Slots.BAR_PREV, Slots.BAR_NEXT}) {
                MenuAction action = page.actionAt(slot);
                assertTrue(action == null || action instanceof MenuAction.PreviousTrack
                                || action instanceof MenuAction.NextTrack,
                        viewId + " bar slot " + slot + " must be a session action or inert, was "
                                + (action == null ? "null" : action.getClass().getSimpleName()));
            }
            for (int slot = Slots.BAR_FIRST; slot <= Slots.BAR_LAST; slot++) {
                if (slot >= Slots.BAR_REPEAT && slot <= Slots.BAR_NEXT) {
                    continue;
                }
                assertNull(page.actionAt(slot), viewId + " slot " + slot + " is not a control");
            }
        }
    }

    @Test
    void pagedViewsCarryTheSharedPagingBand() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < 80; i++) {
            names.add("song-" + i);
        }
        MenuPage page = new SongsView().render(messages,
                new ViewRequest("songs", 1, 36, Set.of(), SongsData.of(names, Map.of(), null)));

        assertEquals(3, page.pages(), "80 songs with the full 36-slot grid spans three pages");
        assertInstanceOf(MenuAction.PreviousPage.class, page.actionAt(Slots.PAGE_PREV));
        assertInstanceOf(MenuAction.NextPage.class, page.actionAt(Slots.PAGE_NEXT));
        assertNotNull(page.slots().get(Slots.PAGE_INDICATOR).item());
    }

    @Test
    void loadingEmptyAndErrorStatesKeepTheNavigationBand() {
        List<MenuPage> pages = new ArrayList<>();
        Set<String> perms = Set.of();

        pages.add(new SongsView().render(messages, new ViewRequest("songs", 1, 36, perms,
                SongsData.provisioning())));
        pages.add(new SongsView().render(messages, new ViewRequest("songs", 1, 36, perms,
                SongsData.of(List.of(), Map.of(), null))));
        pages.add(new SongsView().render(messages, new ViewRequest("songs", 1, 36, perms,
                SongsData.error("boom"))));
        pages.add(new StatsView().render(messages, new ViewRequest("stats", 1, 36, perms,
                StatsData.loadingState())));
        pages.add(new StatsView().render(messages, new ViewRequest("stats", 1, 36, perms,
                StatsData.error("boom"))));
        pages.add(new SettingsView().render(messages, new ViewRequest("settings", 1, 36, perms,
                SettingsData.loadingState())));
        pages.add(new SettingsView().render(messages, new ViewRequest("settings", 1, 36, perms,
                SettingsData.error("boom"))));

        for (MenuPage page : pages) {
            String viewId = page.id();
            assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK),
                    viewId + " non-content state keeps a back action");
            assertNotNull(page.slots().get(Slots.TITLE).item(), viewId + " keeps the header");
            assertFalse(page.slots().get(Slots.centerSlot()).item().name().isBlank(),
                    viewId + " explains itself in the centre card");
        }
    }

    /** Renders every remaining view in its CONTENT state. */
    private List<MenuPage> allContentPages() {
        Set<String> perms = Set.of("tofemusic.play", "tofemusic.playlist");
        List<String> names = List.of("song-a", "song-b", "song-c");
        List<MenuPage> pages = new ArrayList<>();
        pages.add(new MainMenuView().render(messages, new ViewRequest("main", 1, 36, perms)));
        pages.add(new SongsView().render(messages, new ViewRequest("songs", 1, 36, perms,
                SongsData.of(names, Map.of(), "song-b"))));
        pages.add(new SettingsView().render(messages, new ViewRequest("settings", 1, 36, perms,
                SettingsData.of(PlayerSettings.defaults()))));
        pages.add(new SettingsCategoryView().render(messages, new ViewRequest("settings-category", 1, 36,
                perms, SettingsData.of(PlayerSettings.defaults(), SettingsCategory.AUDIO))));
        pages.add(new StatsView().render(messages, new ViewRequest("stats", 1, 36, perms,
                StatsData.of(PlayerStats.empty(), null, null, PlaybackState.STOPPED, 0, 0))));
        pages.add(new NowPlayingView().render(messages, new ViewRequest("now-playing", 1, 36, perms,
                SongsData.empty(),
                new QueueData("Roadtrip", names, 1, true),
                StatsData.of(PlayerStats.empty(), "song-b", "Artist", PlaybackState.PLAYING, 42, 100),
                SettingsData.of(PlayerSettings.defaults()))));
        return pages;
    }
}
