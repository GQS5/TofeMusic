package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.ViewStack;
import com.tofemusic.messages.Messages;
import com.tofemusic.test.TestText;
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
        MenuPage page = new MainMenuView().render(messages, requestFor("main"));
        assertNull(page.parentId());
        assertNull(page.slots().get(Slots.BACK).action());
    }

    @Test
    void noScreenCarriesACloseButton() {
        MenuPage page = new MainMenuView().render(messages, requestFor("main"));
        for (MenuSlot slot : page.slots()) {
            assertTrue(slot.action() == null || !(slot.action() instanceof MenuAction.Back),
                    "the root has nothing to go back to; Esc closes the menu");
        }
    }

    @Test
    void settingsHasBackToMain() {
        MenuPage page = new SettingsView().render(messages, requestFor("settings"));
        assertEquals("main", page.parentId());
        assertTrue(page.hasBack());
        assertInstanceOf(MenuAction.Back.class, page.slots().get(Slots.BACK).action());
    }

    @Test
    void mainMenuHeaderCarriesTheTitle() {
        MenuPage page = new MainMenuView().render(messages, requestFor("main"));
        MenuSlot headerSlot = page.slots().get(Slots.TITLE);
        assertTrue(TestText.plain(headerSlot.item().name()).contains("Main"), headerSlot.item().name());
        assertNull(headerSlot.action(), "the title is display-only");
        assertTrue(page.breadcrumb().contains("Main"));
    }

    @Test
    void settingsHeaderCarriesItsBreadcrumb() {
        MenuPage page = new SettingsView().render(messages, requestFor("settings"));
        MenuSlot headerSlot = page.slots().get(Slots.TITLE);
        assertNotNull(headerSlot.item());
        assertTrue(TestText.plain(headerSlot.item().name()).contains("Settings"), headerSlot.item().name());
    }

    @Test
    void mainMenuCardsCarryDashboardShortcuts() {
        MenuPage page = new MainMenuView().render(messages, requestFor("main"));
        MenuSlot songsSlot = findCard(page, "Songs");
        assertNotNull(songsSlot.item());
        assertInstanceOf(MenuAction.Open.class, songsSlot.action());
        assertEquals("songs", ((MenuAction.Open) songsSlot.action()).viewId());

        MenuSlot nowPlayingSlot = page.slots().get(Slots.BAR_NOW_PLAYING);
        assertInstanceOf(MenuAction.Open.class, nowPlayingSlot.action());
        assertEquals("now-playing", ((MenuAction.Open) nowPlayingSlot.action()).viewId());
    }

    @Test
    void navigationMainToSettingsAndBack() {
        ViewStack stack = new ViewStack();
        stack.push("main");

        MenuPage mainPage = new MainMenuView().render(messages, requestFor("main"));
        MenuSlot settingsSlot = findCard(mainPage, "Settings");
        assertNotNull(settingsSlot, "Main menu should have a Settings card");
        assertInstanceOf(MenuAction.Open.class, settingsSlot.action());

        stack.push("settings");
        assertEquals(2, stack.depth());
        assertEquals("settings", stack.peek());

        MenuPage settingsPage = new SettingsView().render(messages, requestFor("settings"));
        assertEquals("main", settingsPage.parentId());
        assertEquals("settings", settingsPage.id());

        stack.pop();
        assertEquals(1, stack.depth());
        assertEquals("main", stack.peek());
    }

    @Test
    void everyContentCardIsLive() {
        MenuPage page = new MainMenuView().render(messages, requestFor("main"));
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            MenuSlot slot = page.slots().get(i);
            if ("empty".equals(slot.item().icon().key())) {
                continue;
            }
            assertNotNull(slot.action(), "card [" + slot.item().name() + "] must be live");
            assertTrue(slot.action() instanceof MenuAction.Open
                            || slot.action() instanceof MenuAction.OpenFavorites,
                    "card action: " + slot.action());
        }
    }

    private static ViewRequest requestFor(String viewId) {
        return new ViewRequest(viewId, 1, 36, Set.of("tofemusic.play", "tofemusic.playlist"));
    }

    private static MenuSlot findCard(MenuPage page, String name) {
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            MenuSlot slot = page.slots().get(i);
            if (TestText.plain(slot.item().name()).contains(name)) {
                return slot;
            }
        }
        return null;
    }
}
