package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.ViewStack;
import com.tofemusic.messages.Messages;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuiNavigationTest {

    private final Messages messages = Messages.defaults();

    @Test
    void mainMenuHasNoBackButton() {
        MainMenuView main = new MainMenuView();
        ViewRequest req = requestFor("main", Set.of("tofemusic.play", "tofemusic.playlist"));
        MenuPage page = main.render(messages, req);

        assertNull(page.parentId());
        MenuSlot backSlot = page.slots().get(Slots.BACK);
        assertNull(backSlot.action());
    }

    @Test
    void mainMenuCloseLivesInThePlayerBar() {
        MainMenuView main = new MainMenuView();
        ViewRequest req = requestFor("main", Set.of("tofemusic.play", "tofemusic.playlist"));
        MenuPage page = main.render(messages, req);

        MenuSlot closeSlot = page.slots().get(Slots.BAR_CLOSE);
        assertNotNull(closeSlot.action());
        assertInstanceOf(MenuAction.Close.class, closeSlot.action());
        assertNull(page.actionAt(Slots.PRIMARY), "the main menu header carries no duplicate Close");
    }

    @Test
    void settingsHasBackToMain() {
        SettingsView settings = new SettingsView();
        ViewRequest req = requestFor("settings", Set.of());
        MenuPage page = settings.render(messages, req);

        assertEquals("main", page.parentId());
        assertTrue(page.hasBack());

        MenuSlot backSlot = page.slots().get(Slots.BACK);
        assertNotNull(backSlot.action());
        assertInstanceOf(MenuAction.Back.class, backSlot.action());
    }

    @Test
    void settingsCloseLivesInThePlayerBar() {
        SettingsView settings = new SettingsView();
        ViewRequest req = requestFor("settings", Set.of());
        MenuPage page = settings.render(messages, req);

        MenuSlot closeSlot = page.slots().get(Slots.BAR_CLOSE);
        assertNotNull(closeSlot.action());
        assertInstanceOf(MenuAction.Close.class, closeSlot.action());
        assertNull(page.actionAt(Slots.PRIMARY), "the settings header carries no duplicate Close");
    }

    @Test
    void mainMenuHeaderCarriesTheTitle() {
        MainMenuView main = new MainMenuView();
        ViewRequest req = requestFor("main", Set.of("tofemusic.play", "tofemusic.playlist"));
        MenuPage page = main.render(messages, req);

        MenuSlot headerSlot = page.slots().get(Slots.TITLE);
        assertTrue(headerSlot.item().name().contains("Main"));
        assertNull(headerSlot.action(), "the title is display-only");
        assertTrue(page.breadcrumb().contains("Main"));
    }

    @Test
    void settingsHeaderIsAtSlot30WithBreadcrumb() {
        SettingsView settings = new SettingsView();
        ViewRequest req = requestFor("settings", Set.of());
        MenuPage page = settings.render(messages, req);

        MenuSlot headerSlot = page.slots().get(Slots.TITLE);
        assertNotNull(headerSlot.item());
        assertTrue(headerSlot.item().name().contains("Settings"));
    }

    @Test
    void mainMenuCardsCarryDashboardShortcuts() {
        MainMenuView main = new MainMenuView();
        ViewRequest req = requestFor("main", Set.of("tofemusic.play", "tofemusic.playlist"));
        MenuPage page = main.render(messages, req);

        MenuSlot songsSlot = findCard(page, "Songs");
        MenuSlot nowPlayingSlot = page.slots().get(Slots.BAR_NOW_PLAYING);

        assertNotNull(songsSlot.item());
        assertInstanceOf(MenuAction.Open.class, songsSlot.action());
        assertEquals("songs", ((MenuAction.Open) songsSlot.action()).viewId());
        assertTrue(songsSlot.item().name().contains("Songs"));

        assertNotNull(nowPlayingSlot.item());
        assertInstanceOf(MenuAction.Open.class, nowPlayingSlot.action());
        assertEquals("now-playing", ((MenuAction.Open) nowPlayingSlot.action()).viewId());
    }

    @Test
    void navigationMainToSettingsAndBack() {
        MainMenuView main = new MainMenuView();
        SettingsView settings = new SettingsView();

        ViewStack stack = new ViewStack();
        stack.push("main");

        ViewRequest mainReq = requestFor("main", Set.of("tofemusic.play", "tofemusic.playlist"));
        MenuPage mainPage = main.render(messages, mainReq);

        MenuSlot settingsSlot = findSettingsSlot(mainPage);
        assertNotNull(settingsSlot, "Main menu should have a Settings card");
        assertInstanceOf(MenuAction.Open.class, settingsSlot.action());

        MenuAction.Open openAction = (MenuAction.Open) settingsSlot.action();
        assertEquals("settings", openAction.viewId());

        stack.push("settings");
        assertEquals(2, stack.depth());
        assertEquals("settings", stack.peek());

        ViewRequest settingsReq = requestFor("settings", Set.of());
        MenuPage settingsPage = settings.render(messages, settingsReq);
        assertEquals("main", settingsPage.parentId());
        assertEquals("settings", settingsPage.id());

        stack.pop();
        assertEquals(1, stack.depth());
        assertEquals("main", stack.peek());
    }

    @Test
    void mainMenuOnlyLiveDestinationsAreEnabled() {
        MainMenuView main = new MainMenuView();
        ViewRequest req = requestFor("main", Set.of("tofemusic.play", "tofemusic.playlist"));
        MenuPage page = main.render(messages, req);

        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            MenuSlot slot = page.slots().get(i);
            if (slot.item().name().contains("Settings")) {
                assertNotNull(slot.action(), "Settings card should have an action");
                assertInstanceOf(MenuAction.Open.class, slot.action());
            } else if (slot.item().name().contains("Songs")) {
                assertNotNull(slot.action(), "Songs card should have an action");
                assertInstanceOf(MenuAction.Open.class, slot.action());
                assertEquals("songs", ((MenuAction.Open) slot.action()).viewId());
            } else if (slot.item().name().contains("Favorites")) {
                assertNotNull(slot.action(), "Favorites card should have an action");
                assertInstanceOf(MenuAction.OpenFavorites.class, slot.action());
            } else if (slot.item().name().contains("Playlists")) {
                assertNotNull(slot.action(), "Playlists card should have an action");
                assertInstanceOf(MenuAction.OpenPlaylists.class, slot.action());
            } else if (slot.item().name().contains("Statistics")) {
                assertNotNull(slot.action(), "Statistics card should have an action");
                assertInstanceOf(MenuAction.Open.class, slot.action());
                assertEquals("stats", ((MenuAction.Open) slot.action()).viewId());
            } else if (slot.item().name().contains("Search")) {
                assertNotNull(slot.action(), "Search card should have an action");
                assertInstanceOf(MenuAction.Search.class, slot.action());
            } else if (!"filler".equals(slot.item().icon().key())) {
                assertNull(slot.action(), "Coming-soon card [" + slot.item().name() + "] must be disabled");
            }
        }
    }

    @Test
    void mainMenuBreadcrumbMatchesRequestedAccent() {
        MainMenuView main = new MainMenuView();
        int expectedAccent = 0xFFFFAA00;
        ViewRequest req = new ViewRequest("main", 1, null, 0L, expectedAccent, 24,
                Set.of("tofemusic.play", "tofemusic.playlist"));
        MenuPage page = main.render(messages, req);

        assertEquals(expectedAccent, page.accent());
    }

    @Test
    void settingsPageUsesTheSharedRequestAccent() {
        SettingsView settings = new SettingsView();
        ViewRequest req = requestFor("settings", Set.of());
        MenuPage page = settings.render(messages, req);
        assertEquals(0xFF55FFFF, page.accent());
    }

    private static ViewRequest requestFor(String viewId, Set<String> perms) {
        return new ViewRequest(viewId, 1, null, 0L, 0xFF55FFFF, 24, perms);
    }

    private static MenuSlot findSettingsSlot(MenuPage page) {
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            MenuSlot slot = page.slots().get(i);
            if (slot.item().name().contains("Settings")) {
                return slot;
            }
        }
        return null;
    }

    private static MenuSlot findCard(MenuPage page, String name) {
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            MenuSlot slot = page.slots().get(i);
            if (slot.item().name().contains(name)) {
                return slot;
            }
        }
        return null;
    }
}
